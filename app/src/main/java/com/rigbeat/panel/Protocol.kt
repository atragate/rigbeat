package com.rigbeat.panel

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** Wire format shared with the PC host. See docs/PROTOCOL.md. */
object Protocol {
    const val VERSION = 1
    const val DEFAULT_PORT = 47280

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
        coerceInputValues = true
    }

    /** Parses one line from the host. Returns null for blank, malformed or unknown messages. */
    fun parse(line: String): HostMessage? {
        if (line.isBlank()) return null
        val element = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull() ?: return null
        return runCatching {
            when (element["type"]?.jsonPrimitive?.contentOrNull) {
                "hello" -> json.decodeFromJsonElement<HostHello>(element)
                "layout" -> json.decodeFromJsonElement<PanelLayout>(element)
                "values" -> parseValues(element)
                "log" -> parseLog(element)
                "apps" -> parseApps(element)
                "game" -> GameMessage(element["name"]?.jsonPrimitive?.contentOrNull, element["icon"]?.jsonPrimitive?.contentOrNull)
                "command" -> json.decodeFromJsonElement<Command>(element)
                else -> null
            }
        }.getOrNull()
    }

    private fun parseValues(element: JsonObject): Values {
        val numbers = element["v"]?.jsonObject?.mapValues { (_, value) ->
            runCatching { value.jsonPrimitive.doubleOrNull }.getOrNull()
        } ?: emptyMap()
        val strings = element["s"]?.jsonObject?.mapValues { (_, value) ->
            runCatching { value.jsonPrimitive.contentOrNull }.getOrNull()
        } ?: emptyMap()
        val time = element["t"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: System.currentTimeMillis()
        return Values(time, numbers, strings, parseDisks(element["disks"] as? JsonObject))
    }

    private fun parseDisks(element: JsonObject?): DiskSample? {
        val time = (element?.get("t") as? JsonPrimitive)?.longOrNull ?: return null
        val items = element["items"] as? JsonArray ?: return null
        return DiskSample(time, items.mapNotNull { node ->
            val disk = node as? JsonObject ?: return@mapNotNull null
            val id = (disk["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            DiskReading(
                id = id,
                name = (disk["name"] as? JsonPrimitive)?.contentOrNull ?: id,
                active = (disk["active"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0),
                read = (disk["read"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 },
                write = (disk["write"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0 },
            )
        }.distinctBy { it.id })
    }

    private fun parseApps(element: JsonObject): AppsMessage {
        var hasIndividualProcesses = false
        val items = element["items"]?.jsonArray?.mapNotNull { item ->
            val entry = item as? JsonObject ?: return@mapNotNull null
            val name = entry["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            if (entry["pid"]?.jsonPrimitive?.intOrNull != null) hasIndividualProcesses = true
            AppItem(
                name = name,
                cpu = entry["cpu"]?.jsonPrimitive?.doubleOrNull,
                icon = entry["icon"]?.jsonPrimitive?.contentOrNull,
                memoryBytes = entry["memoryBytes"]?.jsonPrimitive?.longOrNull,
                processCount = entry["processCount"]?.jsonPrimitive?.intOrNull,
            )
        }.orEmpty()
        if (!hasIndividualProcesses) return AppsMessage(items)

        // CPUSTATS 1.2.8 sent individual processes. Combine the processes it supplies.
        val grouped = items.groupBy { it.name.lowercase() }.values.map { group ->
            group.first().copy(
                cpu = group.mapNotNull { it.cpu }.takeIf { it.isNotEmpty() }?.sum(),
                icon = group.firstNotNullOfOrNull { it.icon },
                memoryBytes = group.mapNotNull { it.memoryBytes }.takeIf { it.isNotEmpty() }?.sum(),
                processCount = group.sumOf { it.processCount ?: 1 },
            )
        }
        return AppsMessage(grouped.sortedWith(compareByDescending<AppItem> { it.cpu }.thenByDescending { it.memoryBytes }))
    }

    private fun parseLog(element: JsonObject): LogLine? {
        val message = element["msg"]?.jsonPrimitive?.contentOrNull ?: return null
        return LogLine(
            time = element["t"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: System.currentTimeMillis(),
            level = element["level"]?.jsonPrimitive?.contentOrNull ?: "INFO",
            source = element["src"]?.jsonPrimitive?.contentOrNull ?: "",
            message = message,
        )
    }

    fun encode(message: PanelHello): String = json.encodeToString(PanelHello.serializer(), message)
    /** Tells the host which screen is showing: `home`, or `detail:<tile key>`. */
    fun encodeView(view: String): String =
        if (view.startsWith("detail:")) """{"type":"view","screen":"detail","tile":${kotlinx.serialization.json.JsonPrimitive(view.removePrefix("detail:"))}}"""
        else """{"type":"view","screen":"home"}"""

    fun encodeBrightness(value: Float): String = """{"type":"brightness","value":$value}"""

    fun encodeAction(id: String): String = """{"type":"action","id":${kotlinx.serialization.json.JsonPrimitive(id)}}"""

    fun encodeFeature(key: String, on: Boolean): String = """{"type":"feature","key":${kotlinx.serialization.json.JsonPrimitive(key)},"on":$on}"""

    fun encodePower(action: String): String = """{"type":"power","action":${kotlinx.serialization.json.JsonPrimitive(action)}}"""

    fun encode(message: PanelStatus): String = json.encodeToString(PanelStatus.serializer(), message)
}

sealed interface HostMessage

@Serializable
data class HostHello(val protocol: Int = 0, val host: String = "", val app: String = "") : HostMessage

@Serializable
data class PanelLayout(
    val title: String = "",
    /** `landscape` (default), `portrait` or `auto` (follow the sensor). */
    val orientation: String = "landscape",
    val columns: Int = 3,
    val header: Header = Header(),
    val theme: PanelTheme = PanelTheme(),
    /** Rows of tiles. When empty, [tiles] are packed into [columns] instead. */
    val rows: List<LayoutRow> = emptyList(),
    val tiles: List<Tile> = emptyList(),
    val log: LogSpec? = null,
    /** How many of the busiest apps to show beside the log; 0 hides them. */
    val apps: Int = 0,
    /** Tapping the host name opens the control screen (brightness, power). */
    val controls: Boolean = false,
    /** The PC lets phones lock, restart and shut it down. */
    val power: Boolean = false,
    /** The PC accepts media keys, capture keys and shortcuts from phones. */
    val media: Boolean = false,
    val shortcuts: List<ShortcutItem> = emptyList(),
    /** Draw only the `compact` tiles (CPU, RAM, GPU) as large gauges, with an `fps` banner while a game runs. Set on the PC. */
    val compact: Boolean = false,
    /** Which compact design to draw: `rings`, `rows` or `bold`. Unknown names draw rings. */
    val design: String = "rings",
    val sections: List<SectionItem> = emptyList(),
) : HostMessage {
    val allTiles: List<Tile> get() = tiles + rows.flatMap { it.tiles }

    /** Ids that need a 60-sample history: charts, meters, sparklines and I/O rows. */
    fun trackedIds(): Set<String> = buildSet {
        for (tile in allTiles) {
            if (tile.history || tile.chart || tile.kind == "chart" || tile.kind == "meter") add(tile.id)
            tile.rows.forEach { add(it.id) }
        }
    }
}

@Serializable
data class Header(val icon: String? = "terminal", val clock: Boolean = true, val status: Boolean = true)

@Serializable
data class LayoutRow(val weight: Double = 1.0, val tiles: List<Tile> = emptyList())

@Serializable
data class LogSpec(val lines: Int = 4)

@Serializable
data class PanelTheme(
    val background: String = "#05070A",
    val surface: String = "#0B0F14",
    val border: String = "#242B34",
    val text: String = "#F2F5F8",
    val muted: String = "#8A96A3",
    val accent: String = "#5CF06C",
    val accent2: String = "#4DD6FF",
    val warn: String = "#FFB547",
    val critical: String = "#FF5C5C",
)

/**
 * One cell of the layout. [kind] picks how it is drawn: `card` (gauge, stats and chart), `compact` and `fps` (the compact panel), `meter`
 * (number and segmented bar), `io` (rows with sparklines), `text`, and the older `gauge`, `bar`,
 * `value` and `chart`. Unknown kinds draw as `value`.
 */
@Serializable
data class Tile(
    val id: String = "",
    val label: String = "",
    val caption: String? = null,
    val subLabel: String? = null,
    val kind: String = "value",
    val icon: String? = null,
    val unit: String = "",
    val format: String? = null,
    val scale: Double = 1.0,
    val min: Double = 0.0,
    val max: Double = 100.0,
    val warn: Double? = null,
    val critical: Double? = null,
    val history: Boolean = false,
    val chart: Boolean = false,
    val span: Double = 1.0,
    val decimals: Int = 0,
    val accent: String? = null,
    val stats: List<Stat> = emptyList(),
    val rows: List<Stat> = emptyList(),
    val detail: Stat? = null,
    /** Extra stats shown only in the full-screen detail view. */
    val more: List<Stat> = emptyList(),
    /** Extra panels of the detail view: per-core bars, meters, text facts and the busiest apps. */
    val parts: List<Part> = emptyList(),
    /** The disk detail shows physical-device readings from the values message. */
    val diskDetails: Boolean = false,
)

/**
 * One panel of a detail view. [type] is `bars` (one bar per `prefix` + index, [count] of them, with an optional
 * `clockPrefix`), `meters` (a bar per item), `info` (text facts, each item's `id` a key in `values.s`) or `apps`.
 */
@Serializable
data class Part(
    val type: String = "info",
    val label: String = "",
    val prefix: String = "",
    val clockPrefix: String? = null,
    val count: Int = 0,
    val unit: String = "",
    val items: List<Stat> = emptyList(),
)

/** A labelled reading inside a tile. [of] makes it a "value / total" pair. */
@Serializable
data class Stat(
    val label: String = "",
    val id: String,
    val unit: String = "",
    val icon: String? = null,
    val of: String? = null,
    val scale: Double = 1.0,
    val decimals: Int = 0,
    val format: String? = null,
    val warn: Double? = null,
    val critical: Double? = null,
)

data class Values(
    val time: Long,
    val numbers: Map<String, Double?>,
    val strings: Map<String, String?>,
    val disks: DiskSample? = null,
) : HostMessage

data class DiskReading(val id: String, val name: String, val active: Double?, val read: Double?, val write: Double?)

data class DiskSample(val time: Long, val items: List<DiskReading>)

data class LogLine(val time: Long, val level: String, val source: String, val message: String) : HostMessage

@Serializable
data class ShortcutItem(val id: String, val label: String)

@Serializable
data class SectionItem(val key: String, val label: String, val on: Boolean = true)

@Serializable
data class Command(val name: String, val value: Double? = null, val action: String? = null, val text: String? = null) : HostMessage

@Serializable
data class PanelHello(
    val type: String = "hello",
    val protocol: Int = Protocol.VERSION,
    val serial: String,
    val model: String,
    val manufacturer: String,
    val sdk: Int,
    val app: String,
    val width: Int,
    val height: Int,
    val kiosk: String,
)

@Serializable
data class PanelStatus(
    val type: String = "status",
    val battery: Int?,
    val charging: Boolean,
    @SerialName("batteryTemp") val batteryTemperature: Double?,
    val kiosk: String,
)

/** A ranked application with combined process readings. [icon] is a base64 PNG when available. */
data class AppItem(
    val name: String,
    val cpu: Double?,
    val icon: String?,
    val memoryBytes: Long? = null,
    val processCount: Int? = null,
)

data class AppsMessage(val items: List<AppItem>) : HostMessage

/** The game now running, with its icon as base64 PNG; [name] is null when no game is running. */
data class GameMessage(val name: String?, val icon: String?) : HostMessage
