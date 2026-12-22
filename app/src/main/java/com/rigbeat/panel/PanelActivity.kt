package com.rigbeat.panel

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * The only screen. It fills the display, keeps it on, shows over the lock screen and ignores
 * every touch and key: the phone behaves like a sensor panel, not a phone.
 */
class PanelActivity : ComponentActivity() {
    private var link: PanelLink? = null
    private var port = Protocol.DEFAULT_PORT
    private var serial = ""
    private var identifyUntil by mutableStateOf(0L)
    private var kioskMode by mutableStateOf("none")
    private var hostBrightness by mutableStateOf(-1f)
    private var dimmed = false
    private var dimJob: Job? = null

    /** True while the host has paused the panel because the PC is idle: the screen may stay off. */
    private var paused = false

    /** True while the panel has given up waiting for the host: the screen is allowed to sleep. */
    private var standby = false
    private var barsWatched = false

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = rewakeIfPowered()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        readIntent(intent)
        showOverLockScreen()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)

        enterKiosk()
        val panel = PanelLink(port, ::hello, ::status).also { link = it }
        lifecycleScope.launch { panel.commands.collect(::onCommand) }
        lifecycleScope.launch {
            panel.state.distinctUntilChangedBy { it.layout?.orientation }.collect { applyOrientation(it.layout?.orientation) }
        }
        lifecycleScope.launch {
            panel.state.distinctUntilChangedBy { it.connected }.collect { onConnectionChanged(it.connected) }
        }

        // Close the app when the PC has been unreachable for 30 seconds; a reconnect inside that time cancels it.
        lifecycleScope.launch {
            panel.state.distinctUntilChangedBy { it.connected }.collectLatest { state ->
                if (!state.connected) {
                    delay(NO_CONNECTION_QUIT_MS)
                    finishAndRemoveTask()
                }
            }
        }

        setContent {
            val state by panel.state.collectAsState()
            PanelScreen(
                state = state,
                identify = if (System.currentTimeMillis() < identifyUntil) identity() else null,
                kiosk = kioskMode,
                onView = panel::setView,
                controls = PanelControls(
                    brightness = hostBrightness,
                    onBrightness = { value, final ->
                        hostBrightness = if (value < 0f) -1f else value.coerceIn(0.05f, 1f)
                        applyBrightness()
                        if (final) panel.sendBrightness(value)
                    },
                    onPower = panel::sendPower,
                    onAction = panel::sendAction,
                    onFeature = panel::sendFeature,
                    notice = state.notice,
                    noticeAt = state.noticeAt,
                ),
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val previousPort = port
        setIntent(intent)
        readIntent(intent)
        // The connection and the screen are bound to the port; rebuild both if the host moved it.
        // The host brings the panel back to the front only to resume it.
        resume()
        if (port != previousPort) recreate() else wakeScreen()
    }

    override fun onStart() {
        super.onStart()
        link?.start(lifecycleScope)
    }

    /**
     * Drops the connection while the panel is hidden. The host treats a panel without a connection
     * as closed and brings it back to the front.
     */
    override fun onStop() {
        link?.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        kioskMode = Kiosk.mode(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        link?.stop()
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    /** Swallows every hardware key (volume, media, back, menu). Power and Home are handled by kiosk mode. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = true

    fun enterKiosk() {
        Kiosk.enter(this)
        kioskMode = Kiosk.mode(this)
        // lockTaskModeState updates a moment after startLockTask().
        Handler(Looper.getMainLooper()).postDelayed({ kioskMode = Kiosk.mode(this) }, 500)
    }

    fun releaseKiosk() {
        Kiosk.release(this, this)
        kioskMode = Kiosk.mode(this)
        Handler(Looper.getMainLooper()).postDelayed({ kioskMode = Kiosk.mode(this) }, 500)
    }

    /** The PC is idle: stop holding the screen on and stop turning it back on. The host then puts it to sleep. */
    private fun pause() {
        paused = true
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun resume() {
        paused = false
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun onCommand(command: Command) {
        when (command.name) {
            "identify" -> lifecycleScope.launch {
                identifyUntil = System.currentTimeMillis() + IDENTIFY_MS
                delay(IDENTIFY_MS)
                identifyUntil = 0
            }
            "brightness" -> {
                hostBrightness = command.value?.toFloat()?.let { if (it < 0) -1f else it.coerceIn(0.01f, 1f) } ?: -1f
                applyBrightness()
            }
            "pause" -> pause()
            "resume" -> {
                resume()
                wakeScreen()
            }
            "kiosk" -> enterKiosk()
            "release" -> releaseKiosk()
        }
    }

    /** Dims the panel when the host has been gone for a while; restores it when the host returns. */
    private fun onConnectionChanged(connected: Boolean) {
        dimJob?.cancel()
        if (connected) {
            dimmed = false
            applyBrightness()
            if (standby) {
                standby = false
                resume()
            }
            if (!paused) wakeScreen()
        } else {
            dimJob = lifecycleScope.launch {
                delay(DIM_AFTER_MS)
                dimmed = true
                applyBrightness()
                // Nobody is coming: stop holding the screen on. The host wakes it again when it returns.
                delay(STANDBY_AFTER_MS - DIM_AFTER_MS)
                standby = true
                pause()
            }
        }
    }

    private fun applyBrightness() {
        window.attributes = window.attributes.apply {
            screenBrightness = if (dimmed) DIM_LEVEL else hostBrightness
        }
    }

    private fun applyOrientation(orientation: String?) {
        requestedOrientation = when (orientation) {
            "portrait" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            "auto" -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            // Landscape is the panel's home orientation, also before a host has sent a layout.
            else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun readIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_SERIAL)?.let { serial = it }
        port = intent.getIntExtra(EXTRA_PORT, port).takeIf { it in 1..65535 } ?: Protocol.DEFAULT_PORT
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
            )
        }
        // Dismisses a swipe-only lock screen. A PIN lock stays; kiosk mode disables the lock screen.
        getSystemService(KeyguardManager::class.java).requestDismissKeyguard(this, null)
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (!barsWatched) {
            barsWatched = true
            // A swipe from the screen edge reveals the bars for a moment; put them away again at once.
            ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { view, insets ->
                if (insets.isVisible(WindowInsetsCompat.Type.systemBars())) view.postDelayed(::hideSystemBars, 200)
                ViewCompat.onApplyWindowInsets(view, insets)
            }
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /** A panel never sleeps: if the power key turns the screen off while powered, turn it back on. */
    private fun rewakeIfPowered() {
        if (paused || !isPowered()) return
        Handler(Looper.getMainLooper()).postDelayed(::wakeScreen, REWAKE_DELAY_MS)
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        val power = getSystemService(PowerManager::class.java)
        if (power.isInteractive) return
        power.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
            "rigbeat:wake",
        ).acquire(WAKE_HOLD_MS)
    }

    private fun battery(): Intent? = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    private fun isPowered(): Boolean = (battery()?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

    private fun hello(): PanelHello {
        val metrics = resources.displayMetrics
        return PanelHello(
            serial = serial,
            model = Build.MODEL,
            manufacturer = Build.MANUFACTURER,
            sdk = Build.VERSION.SDK_INT,
            app = packageManager.getPackageInfo(packageName, 0).versionName ?: "",
            width = maxOf(metrics.widthPixels, metrics.heightPixels),
            height = minOf(metrics.widthPixels, metrics.heightPixels),
            kiosk = Kiosk.mode(this),
        )
    }

    private fun status(): PanelStatus {
        val battery = battery()
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val temperature = battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        return PanelStatus(
            battery = if (level >= 0 && scale > 0) level * 100 / scale else null,
            charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            batteryTemperature = if (temperature == Int.MIN_VALUE) null else temperature / 10.0,
            kiosk = Kiosk.mode(this),
        )
    }

    private fun identity(): String = listOf(Build.MANUFACTURER, Build.MODEL, serial).filter { it.isNotBlank() }.joinToString(" · ")

    companion object {
        private const val NO_CONNECTION_QUIT_MS = 30_000L
        const val EXTRA_SERIAL = "rigbeat.serial"
        const val EXTRA_PORT = "rigbeat.port"
        private const val IDENTIFY_MS = 5_000L
        private const val DIM_AFTER_MS = 30_000L
        private const val STANDBY_AFTER_MS = 120_000L
        private const val DIM_LEVEL = 0.02f
        private const val REWAKE_DELAY_MS = 400L
        private const val WAKE_HOLD_MS = 1_000L

        @Volatile
        private var current: WeakReference<PanelActivity>? = null

        val active: PanelActivity? get() = current?.get()
    }
}
