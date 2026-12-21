package com.rigbeat.panel

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.math.roundToInt

/** The PC is about to [action] ("restart" or "shutdown"); [endsAt] is on the [android.os.SystemClock.elapsedRealtime] clock. */
data class PowerCountdown(val action: String, val endsAt: Long, val seconds: Int)

/** What the panel currently knows about its host. */
data class PanelState(
    val connected: Boolean = false,
    val host: HostHello? = null,
    val layout: PanelLayout? = null,
    val values: Values? = null,
    val history: Map<String, List<Float>> = emptyMap(),
    val disks: DiskActivity = DiskActivity(),
    val log: List<LogLine> = emptyList(),
    val apps: List<AppItem> = emptyList(),
    val game: GameMessage? = null,
    /** A restart or shut down the PC is counting down to; null when none. */
    val power: PowerCountdown? = null,
    /** The latest answer to a control action, shown on the control screen. */
    val notice: String? = null,
    val noticeAt: Long = 0,
    /** [android.os.SystemClock.elapsedRealtime] of the last values message, to spot a stalled host. */
    val receivedAt: Long = 0,
)

/** Stores one bar per disk sample and leaves gaps when a screen stopped receiving samples. */
data class DiskActivity(
    val sample: DiskSample? = null,
    val points: Map<String, List<Float>> = emptyMap(),
) {
    fun append(next: DiskSample?): DiskActivity {
        if (next == null || next.time == sample?.time) return this
        val elapsed = sample?.let { next.time - it.time }
        val gaps = elapsed?.let { (it / 1000.0).roundToInt() - 1 }?.coerceIn(0, PanelLink.HISTORY_SIZE - 1) ?: 0
        val skipped = List(gaps) { Float.NaN }
        return DiskActivity(next, next.items.associate { disk ->
            val previous = points[disk.id].orEmpty().takeIf { elapsed != null && elapsed > 0 }.orEmpty()
            disk.id to (previous + skipped + (disk.active?.toFloat() ?: Float.NaN)).takeLast(PanelLink.HISTORY_SIZE)
        })
    }
}

/**
 * Keeps one TCP connection to the host on 127.0.0.1 (forwarded by adb reverse) and reconnects
 * forever. The host may be absent for hours; the panel just keeps trying quietly.
 */
class PanelLink(
    private val port: Int,
    private val hello: () -> PanelHello,
    private val status: () -> PanelStatus,
) {
    private val _state = MutableStateFlow(PanelState())
    val state: StateFlow<PanelState> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<Command>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val commands: SharedFlow<Command> = _commands.asSharedFlow()

    private var job: Job? = null

    /** What the panel is showing: "home" or "detail:<tile key>". The host only sends what that screen needs. */
    private val view = MutableStateFlow("home")
    private val outbox = MutableSharedFlow<String>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    fun sendBrightness(value: Float) { outbox.tryEmit(Protocol.encodeBrightness(value)) }

    fun sendAction(id: String) { outbox.tryEmit(Protocol.encodeAction(id)) }

    fun sendFeature(key: String, on: Boolean) { outbox.tryEmit(Protocol.encodeFeature(key, on)) }

    fun sendPower(action: String) { outbox.tryEmit(Protocol.encodeAction("power.$action")) }

    fun setView(tile: String?) {
        view.value = if (tile == null) "home" else "detail:$tile"
    }

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.IO) {
            var backoff = RETRY_MIN_MS
            while (isActive) {
                val heard = runCatching { session() }.getOrDefault(false)
                _state.update { it.copy(connected = false) }
                // Reconnect fast after a working session; back off while nobody is listening.
                backoff = if (heard) RETRY_MIN_MS else (backoff * 2).coerceAtMost(RETRY_MAX_MS)
                delay(backoff)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.update { it.copy(connected = false) }
    }

    /** Runs one connection. Returns true if the host sent at least one message. */
    private suspend fun session(): Boolean = withContext(Dispatchers.IO) {
        var heard = false
        Socket().use { socket ->
            socket.tcpNoDelay = true
            socket.soTimeout = SILENCE_TIMEOUT_MS
            socket.connect(InetSocketAddress("127.0.0.1", port), CONNECT_TIMEOUT_MS)
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
            val sendLock = Any()
            fun send(line: String) = synchronized(sendLock) {
                writer.write(line)
                writer.write("\n")
                writer.flush()
            }

            send(Protocol.encode(hello()))
            val viewer = launch {
                view.collect { current ->
                    runCatching { send(Protocol.encodeView(current)) }
                }
            }
            val sender = launch { outbox.collect { line -> runCatching { send(line) } } }
            val reporter = launch {
                while (isActive) {
                    delay(STATUS_INTERVAL_MS)
                    runCatching { send(Protocol.encode(status())) }
                }
            }
            try {
                while (isActive) {
                    val line = try {
                        reader.readLine()
                    } catch (_: SocketTimeoutException) {
                        null // The host went quiet; treat it as gone.
                    } ?: break
                    val message = Protocol.parse(line) ?: continue
                    heard = true
                    apply(message)
                }
            } catch (_: IOException) {
            } finally {
                reporter.cancel()
                viewer.cancel()
                sender.cancel()
            }
        }
        heard
    }

    private fun apply(message: HostMessage) {
        when (message) {
            is HostHello -> _state.update {
                it.copy(connected = true, host = message, disks = if (it.host?.host == message.host) it.disks else DiskActivity())
            }
            is PanelLayout -> _state.update { current ->
                val kept = message.trackedIds()
                current.copy(connected = true, layout = message, history = current.history.filterKeys { it in kept })
            }
            is Values -> _state.update { current ->
                current.copy(
                    connected = true, values = message, history = appendHistory(current, message),
                    disks = current.disks.append(message.disks), receivedAt = SystemClock.elapsedRealtime(),
                )
            }
            is LogLine -> _state.update { current ->
                // The host replays its recent events when returning from a detail screen.
                if (message in current.log) current else current.copy(log = (current.log + message).takeLast(LOG_SIZE))
            }
            is GameMessage -> _state.update { current -> current.copy(game = message.takeIf { it.name != null }) }
            is AppsMessage -> _state.update { current -> current.copy(apps = message.items) }
            is Command -> {
                if (message.name == "notice") _state.update { it.copy(notice = message.text, noticeAt = SystemClock.elapsedRealtime()) }
                if (message.name == "power") _state.update { current ->
                    current.copy(
                        power = if (message.action == "restart" || message.action == "shutdown") {
                            val seconds = (message.value ?: 10.0).toInt().coerceAtLeast(1)
                            PowerCountdown(message.action, SystemClock.elapsedRealtime() + seconds * 1000L, seconds)
                        } else null,
                    )
                }
                _commands.tryEmit(message)
            }
        }
    }

    private fun appendHistory(current: PanelState, values: Values): Map<String, List<Float>> {
        val tracked = current.layout?.trackedIds() ?: return current.history
        if (tracked.isEmpty()) return current.history
        val next = current.history.toMutableMap()
        for (id in tracked) {
            // Ids the host left out (it only sends what the current screen needs) leave the history as it was.
            if (!values.numbers.containsKey(id)) continue
            val reading = values.numbers[id]?.toFloat() ?: Float.NaN
            next[id] = ((next[id] ?: emptyList()) + reading).takeLast(HISTORY_SIZE)
        }
        return next
    }

    companion object {
        const val HISTORY_SIZE = 60
        const val LOG_SIZE = 40
        private const val CONNECT_TIMEOUT_MS = 2_000
        private const val SILENCE_TIMEOUT_MS = 5_000
        private const val STATUS_INTERVAL_MS = 15_000L
        private const val RETRY_MIN_MS = 500L
        private const val RETRY_MAX_MS = 4_000L
    }
}
