package com.rigbeat.panel

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import android.os.SystemClock
import kotlinx.coroutines.delay

/** What the control screen can do. Provided by the activity; the defaults do nothing. */
internal class PanelControls(
    val brightness: Float = -1f,
    /** Sets the phone's brightness (0.05 to 1, or -1 for the system setting). [final] is true when the finger lifts. */
    val onBrightness: (Float, Boolean) -> Unit = { _, _ -> },
    val onPower: (String) -> Unit = {},
    val onAction: (String) -> Unit = {},
    val onFeature: (String, Boolean) -> Unit = { _, _ -> },
    /** The latest answer from the PC, such as "Sent". Null when there is none. */
    val notice: String? = null,
    val noticeAt: Long = 0,
)

/** Opens the control screen. Provided by the dashboard. */
internal val LocalOpenControls = compositionLocalOf { {} }

/** Tapping the host name in the header opens the control screen when the host offers it. */
@Composable
internal fun Modifier.opensControls(enabled: Boolean): Modifier {
    val open = LocalOpenControls.current
    return if (enabled) clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open() } else this
}

/**
 * The control screen: brightness and sections, media and tools, PC power. Every action is an icon tile that grows
 * under the finger, and the header shows the PC's live state so there is something to read at a glance.
 * Restart and shut down need a press and hold, and the PC counts down so they can still be cancelled.
 */
@Composable
internal fun ControlScreen(layout: PanelLayout, controls: PanelControls, palette: Palette, values: Values?, onClose: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(120_000)
        onClose()
    }
    var level by remember { mutableStateOf(if (controls.brightness < 0f) 1f else controls.brightness) }
    var auto by remember { mutableStateOf(controls.brightness < 0f) }
    var tab by remember { mutableStateOf("DISPLAY") }
    val toggles = remember { mutableStateMapOf<String, Boolean>() }
    val title = layout.title.ifBlank { "PC" }.uppercase()

    Frame(Modifier.fillMaxSize(), palette, edge = palette.accent.copy(alpha = 0.5f)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8f.d())) {
            Row(Modifier.fillMaxWidth().height(40f.d()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                IconGlyph(layout.header.icon, palette.accent, Modifier.size(24f.d()))
                Txt(title, 21f, palette.text, weight = FontWeight.Bold, spacing = 1f)
                Spacer(Modifier.width(6f.d()))
                LiveDot(palette.accent)
                val n = values?.numbers
                Chip("cpu", "CPU", n?.get("cpu.load")?.let { "${it.toInt()}%" }, loadColor(n?.get("cpu.load"), palette), palette)
                Chip("ram", "RAM", n?.get("ram.load")?.let { "${it.toInt()}%" }, loadColor(n?.get("ram.load"), palette), palette)
                Chip("net", "PING", n?.get("net.ping")?.let { "${it.toInt()} ms" }, if ((n?.get("net.ping") ?: 0.0) > 120) palette.warn else palette.accent2, palette)
                Chip("clock", "UP", n?.get("sys.uptime")?.let { uptimeText(it) }, palette.muted, palette)
                Spacer(Modifier.weight(1f))
                Row(
                    Modifier.height(34f.d()).clip(RoundedCornerShape(17f.d())).background(palette.surface).border(1f.d(), palette.border, RoundedCornerShape(17f.d()))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() }.padding(horizontal = 14f.d()),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5f.d()),
                ) {
                    IconGlyph("back", palette.text, Modifier.size(14f.d()))
                    Txt("BACK", 12.5f, palette.text, weight = FontWeight.Bold, spacing = 0.8f)
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10f.d())) {
                Column(Modifier.width(104f.d()).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8f.d())) {
                    RailTab("sun", "DISPLAY", tab == "DISPLAY", palette.accent, palette, Modifier.weight(1f)) { tab = "DISPLAY" }
                    if (layout.media) RailTab("play", "MEDIA", tab == "MEDIA", palette.accent2, palette, Modifier.weight(1f)) { tab = "MEDIA" }
                    RailTab("power", "POWER", tab == "POWER", palette.critical, palette, Modifier.weight(1f)) { tab = "POWER" }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (tab) {
                        "DISPLAY" -> DisplayTab(layout, controls, palette, level, auto, toggles, { level = it }, { auto = it })
                        "MEDIA" -> MediaTab(layout, controls, palette)
                        else -> PowerTab(layout, controls, palette)
                    }
                    var shown by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(controls.noticeAt) {
                        // Only an answer that just arrived; an old one is not shown when the screen is opened again.
                        if (controls.notice != null && SystemClock.elapsedRealtime() - controls.noticeAt < 2500) {
                            shown = controls.notice
                            delay(2200)
                            shown = null
                        }
                    }
                    shown?.let { Toast(it, palette, Modifier.align(Alignment.BottomCenter)) }
                }
            }
        }
    }
}

private fun loadColor(value: Double?, palette: Palette) = when {
    value == null -> palette.muted
    value >= 90 -> palette.critical
    value >= 70 -> palette.warn
    else -> palette.accent
}

private fun uptimeText(seconds: Double): String {
    val total = seconds.toLong()
    val days = total / 86400
    val hours = total % 86400 / 3600
    val minutes = total % 3600 / 60
    return if (days > 0) "${days}d ${hours}h" else if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

/** A small pulsing dot: the screen is live. */
@Composable
private fun LiveDot(color: Color) {
    val pulse by rememberInfiniteTransition(label = "live").animateFloat(
        0.25f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha",
    )
    Box(Modifier.size(9f.d()).graphicsLayer { alpha = pulse }.clip(RoundedCornerShape(50)).background(color))
}

@Composable
private fun Chip(icon: String, label: String, value: String?, color: Color, palette: Palette) {
    Row(
        Modifier.height(30f.d()).clip(RoundedCornerShape(15f.d())).background(color.copy(alpha = 0.12f)).padding(horizontal = 10f.d()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5f.d()),
    ) {
        IconGlyph(icon, color, Modifier.size(14f.d()))
        Txt(label, 10f, palette.muted, spacing = 0.6f)
        Txt(value ?: "\u2014", 12.5f, color, weight = FontWeight.Bold, mono = true)
    }
}

@Composable
private fun RailTab(icon: String, label: String, selected: Boolean, color: Color, palette: Palette, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12f.d())
    val tint = if (selected) color else palette.muted
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(if (selected) Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0.08f))) else Brush.verticalGradient(listOf(palette.surface, palette.surface)))
            .border(if (selected) 1.5f.d() else 1f.d(), if (selected) color else palette.border, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        IconGlyph(icon, tint, Modifier.size(30f.d()))
        Spacer(Modifier.height(5f.d()))
        Txt(label, 11.5f, tint, weight = FontWeight.Bold, spacing = 0.8f)
    }
}

@Composable
private fun Toast(text: String, palette: Palette, modifier: Modifier) {
    Row(
        modifier.padding(bottom = 6f.d()).clip(RoundedCornerShape(18f.d())).background(palette.accent.copy(alpha = 0.92f)).padding(horizontal = 16f.d(), vertical = 7f.d()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6f.d()),
    ) {
        IconGlyph("check", palette.background, Modifier.size(15f.d()))
        Txt(text, 13f, palette.background, weight = FontWeight.Bold)
    }
}

@Composable
private fun Panel(title: String, icon: String, palette: Palette, modifier: Modifier, spread: Boolean = false, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14f.d())).background(Brush.verticalGradient(listOf(palette.surface.copy(alpha = 0.9f), palette.background.copy(alpha = 0.6f))))
            .border(1f.d(), palette.border, RoundedCornerShape(14f.d())).padding(horizontal = 12f.d(), vertical = 9f.d()),
        verticalArrangement = if (spread) Arrangement.SpaceEvenly else Arrangement.spacedBy(8f.d()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6f.d())) {
            IconGlyph(icon, palette.muted, Modifier.size(14f.d()))
            Txt(title, 10.5f, palette.muted, spacing = 1f)
        }
        content()
    }
}

/** An icon tile that grows under the finger and flashes when it fires. */
@Composable
private fun ActionTile(
    icon: String, label: String, color: Color, palette: Palette, modifier: Modifier,
    big: Boolean = false, content: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    LaunchedEffect(flash) { if (flash) { delay(220); flash = false } }
    val scale by animateFloatAsState(if (pressed) 0.93f else 1f, spring(dampingRatio = 0.55f, stiffness = 500f), label = "press")
    val shape = RoundedCornerShape(13f.d())
    Column(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape)
            .background(Brush.verticalGradient(listOf(color.copy(alpha = if (flash) 0.55f else 0.24f), color.copy(alpha = if (flash) 0.3f else 0.06f))))
            .border(1.2f.d(), color.copy(alpha = 0.55f), shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    pressed = true
                    val up = waitForUpOrCancellation()
                    pressed = false
                    if (up != null) { flash = true; onClick() }
                }
            },
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (content != null) content() else IconGlyph(icon, color, Modifier.size((if (big) 40f else 28f).d()))
        Spacer(Modifier.height(5f.d()))
        Txt(label, if (big) 12.5f else if (label.length > 10) 9.5f else 10.5f, palette.text, weight = FontWeight.Bold, spacing = 0.5f)
    }
}

private fun sectionIcon(key: String) = when (key) {
    "cpu" -> "cpu"; "gpu" -> "gpu"; "memory" -> "ram"; "disk" -> "disk"; "network" -> "net"; "uptime" -> "clock"; "apps" -> "app"; else -> "log"
}

private fun shortcutIcon(label: String): String {
    val l = label.lowercase()
    return when {
        "task" in l || "monitor" in l -> "pulse"
        "explorer" in l || "file" in l || "folder" in l -> "folder"
        "calc" in l -> "calc"
        "setting" in l -> "gear"
        "term" in l || "shell" in l || "console" in l -> "terminal"
        "game" in l || "steam" in l -> "gamepad"
        else -> "app"
    }
}

@Composable
private fun DisplayTab(
    layout: PanelLayout, controls: PanelControls, palette: Palette, level: Float, auto: Boolean,
    toggles: MutableMap<String, Boolean>, setLevel: (Float) -> Unit, setAuto: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10f.d())) {
        Panel("BRIGHTNESS", "sun", palette, Modifier.weight(1f).fillMaxHeight(), spread = true) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10f.d())) {
                IconGlyph("sun", palette.warn.copy(alpha = if (auto) 0.7f else 0.4f + 0.6f * level), Modifier.size(46f.d()))
                BasicText(
                    if (auto) "AUTO" else "${(level * 100).toInt()}%",
                    style = TextStyle(color = palette.text, fontSize = 40f.s(), fontWeight = FontWeight.Bold), maxLines = 1, modifier = Modifier.weight(1f),
                )
                ToggleChip("AUTO", auto, palette.accent, palette) {
                    setAuto(true)
                    controls.onBrightness(-1f, true)
                }
            }
            LevelSlider(if (auto) 1f else level, auto, palette) { value, final ->
                setAuto(false)
                setLevel(value)
                controls.onBrightness(value, final)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6f.d())) {
                for (preset in listOf(0.1f, 0.25f, 0.5f, 0.75f, 1f)) {
                    ToggleChip("${(preset * 100).toInt()}", !auto && kotlin.math.abs(level - preset) < 0.02f, palette.warn, palette, Modifier.weight(1f)) {
                        setAuto(false)
                        setLevel(preset)
                        controls.onBrightness(preset, true)
                    }
                }
            }
        }
        Panel("SHOW ON THIS PANEL", "desktop", palette, Modifier.weight(1.25f).fillMaxHeight()) {
            layout.sections.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                    row.forEach { item ->
                        val on = toggles[item.key] ?: item.on
                        val color = if (on) palette.accent else palette.muted
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            ActionTile(sectionIcon(item.key), item.label.uppercase(), color, palette, Modifier.fillMaxSize()) {
                                toggles[item.key] = !on
                                controls.onFeature(item.key, !on)
                            }
                            if (on) Box(Modifier.align(Alignment.TopEnd).padding(5f.d()).size(8f.d()).clip(RoundedCornerShape(50)).background(palette.accent))
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun ToggleChip(label: String, selected: Boolean, color: Color, palette: Palette, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16f.d())
    Box(
        modifier.height(32f.d()).clip(shape).background(if (selected) color.copy(alpha = 0.25f) else palette.surface)
            .border(1f.d(), if (selected) color else palette.border, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick).padding(horizontal = 14f.d()),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 12.5f, if (selected) color else palette.text, weight = FontWeight.Bold, spacing = 0.5f) }
}

@Composable
private fun MediaTab(layout: PanelLayout, controls: PanelControls, palette: Palette) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10f.d())) {
        Panel("NOW PLAYING", "play", palette, Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.fillMaxWidth().weight(1.25f), horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                ActionTile("prev", "PREV", palette.text, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onAction("media.prev") }
                ActionTile("", "PLAY / PAUSE", palette.accent2, palette, Modifier.weight(1.5f).fillMaxHeight(), big = true, content = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4f.d())) {
                        IconGlyph("play", palette.accent2, Modifier.size(38f.d()))
                        IconGlyph("pause", palette.accent2, Modifier.size(38f.d()))
                    }
                }) { controls.onAction("media.playpause") }
                ActionTile("next", "NEXT", palette.text, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onAction("media.next") }
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                ActionTile("voldown", "VOL \u2212", palette.accent, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onAction("media.voldown") }
                ActionTile("mute", "MUTE", palette.warn, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onAction("media.mute") }
                ActionTile("volup", "VOL +", palette.accent, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onAction("media.volup") }
            }
        }
        Panel("CAPTURE & TOOLS", "camera", palette, Modifier.weight(1.25f).fillMaxHeight()) {
            val tools = listOf(
                Triple("key.snip", "snip", "SNIP") to palette.accent2,
                Triple("key.screenshot", "camera", "SCREENSHOT") to palette.accent2,
                Triple("key.record", "record", "RECORD") to palette.critical,
                Triple("key.replay", "clip", "SAVE CLIP") to palette.warn,
                Triple("key.gamebar", "gamepad", "GAME BAR") to palette.accent,
                Triple("key.desktop", "desktop", "DESKTOP") to palette.accent,
                Triple("key.taskview", "taskview", "TASK VIEW") to palette.accent,
            ) + layout.shortcuts.map { Triple(it.id, shortcutIcon(it.label), it.label.uppercase()) to palette.text }
            tools.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                    row.forEach { (item, color) ->
                        ActionTile(item.second, item.third, color, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onAction(item.first) }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun PowerTab(layout: PanelLayout, controls: PanelControls, palette: Palette) {
    Panel("PC POWER", "power", palette, Modifier.fillMaxSize()) {
        if (!layout.power) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                IconGlyph("lock", palette.muted, Modifier.size(44f.d()))
                Spacer(Modifier.height(8f.d()))
                Txt("Power buttons are off", 17f, palette.text, weight = FontWeight.Bold)
                Spacer(Modifier.height(4f.d()))
                Txt("Turn on \"Let phones lock, sleep, restart or shut down this PC\" in CPUSTATS settings.", 12f, palette.muted)
            }
        } else {
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10f.d())) {
                HoldButton("lock", "LOCK", "Tap", 0, palette.accent2, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onPower("lock") }
                HoldButton("moon", "SLEEP", "Tap", 0, palette.accent, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onPower("sleep") }
                HoldButton("restart", "RESTART", "Hold to confirm", 1400, palette.warn, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onPower("restart") }
                HoldButton("power", "SHUT DOWN", "Hold to confirm", 1400, palette.critical, palette, Modifier.weight(1f).fillMaxHeight()) { controls.onPower("shutdown") }
            }
            Txt("Restart and shut down count down for 10 seconds, and any phone can cancel.", 11f, palette.muted)
        }
    }
}

/** A horizontal slider with a thumb: touch or drag anywhere on the track. */
@Composable
private fun LevelSlider(value: Float, auto: Boolean, palette: Palette, onChange: (Float, Boolean) -> Unit) {
    val fraction = ((value - 0.05f) / 0.95f).coerceIn(0f, 1f)
    Canvas(
        Modifier.fillMaxWidth().height(52f.d()).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                fun level(x: Float) = (0.05f + 0.95f * (x / size.width)).coerceIn(0.05f, 1f)
                onChange(level(down.position.x), false)
                down.consume()
                var last = down.position.x
                drag(down.id) { change ->
                    last = change.position.x
                    onChange(level(last), false)
                    change.consume()
                }
                onChange(level(last), true)
            }
        },
    ) {
        val thick = size.height * 0.42f
        val top = (size.height - thick) / 2
        val radius = CornerRadius(thick / 2)
        drawRoundRect(palette.border.copy(alpha = 0.8f), Offset(0f, top), GeoSize(size.width, thick), radius)
        val filled = (size.width * fraction).coerceAtLeast(thick)
        drawRoundRect(
            Brush.horizontalGradient(listOf(palette.warn.copy(alpha = if (auto) 0.5f else 0.55f), palette.warn)),
            Offset(0f, top), GeoSize(filled, thick), radius,
        )
        drawCircle(Color.White, size.height * 0.4f, Offset(filled.coerceAtMost(size.width - size.height * 0.4f).coerceAtLeast(size.height * 0.4f), size.height / 2))
    }
}

/** A big icon button. With [holdMs] above zero the press must be held that long, filling as it goes; otherwise a tap is enough. */
@Composable
private fun HoldButton(icon: String, label: String, hint: String, holdMs: Int, color: Color, palette: Palette, modifier: Modifier, onConfirm: () -> Unit) {
    var holding by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(if (holding) 1f else 0f, tween(if (holding) holdMs else 160), label = "hold")
    LaunchedEffect(progress >= 0.999f, holding) {
        if (holdMs > 0 && holding && progress >= 0.999f) {
            holding = false
            onConfirm()
        }
    }
    val shape = RoundedCornerShape(16f.d())
    Box(
        modifier.clip(shape).background(Brush.verticalGradient(listOf(color.copy(alpha = 0.2f), color.copy(alpha = 0.05f))))
            .border(1.5f.d(), color.copy(alpha = 0.8f), shape)
            .pointerInput(holdMs) {
                awaitEachGesture {
                    awaitFirstDown()
                    if (holdMs > 0) {
                        holding = true
                        waitForUpOrCancellation()
                        holding = false
                    } else if (waitForUpOrCancellation() != null) onConfirm()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (holdMs > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxHeight(progress).fillMaxWidth().background(color.copy(alpha = 0.4f)))
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8f.d())) {
            IconGlyph(icon, color, Modifier.size(54f.d()))
            Txt(label, 16f, color, weight = FontWeight.Bold, spacing = 0.8f)
            Txt(if (holding) "Keep holding\u2026" else hint, 11f, palette.muted)
        }
    }
}

@Composable
private fun ControlButton(label: String, color: Color, palette: Palette, modifier: Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(7f.d())
    Box(
        modifier.clip(shape).background(if (selected) color.copy(alpha = 0.16f) else palette.surface).border(1f.d(), if (selected) color else palette.border, shape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Txt(label, 12.5f, color, weight = FontWeight.SemiBold, spacing = 0.5f) }
}


/** Full-screen warning while the PC counts down to a restart or shut down. Any phone can cancel it. */
@Composable
internal fun PowerCountdownOverlay(power: PowerCountdown, palette: Palette, onCancel: () -> Unit) {
    val left by produceState(0L, power) {
        while (true) {
            value = ((power.endsAt - SystemClock.elapsedRealtime()) / 1000f).toLong().coerceAtLeast(0L) + 1
            delay(200)
        }
    }
    val color = if (power.action == "shutdown") palette.critical else palette.warn
    Column(
        Modifier.fillMaxSize().background(palette.background.copy(alpha = 0.96f)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown() } },
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Txt(if (power.action == "shutdown") "SHUTTING DOWN" else "RESTARTING", 22f, color, weight = FontWeight.Bold, spacing = 2f)
        BasicText("${left.coerceAtMost(power.seconds.toLong())}", style = TextStyle(color = palette.text, fontSize = 84f.s(), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        Txt("seconds", 14f, palette.muted)
        Spacer(Modifier.height(14f.d()))
        ControlButton("CANCEL", palette.text, palette, Modifier.width(220f.d()).height(52f.d())) { onCancel() }
    }
}
