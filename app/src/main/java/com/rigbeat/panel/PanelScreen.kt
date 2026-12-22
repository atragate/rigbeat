package com.rigbeat.panel

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private val Defaults = PanelTheme()

/** Resolved theme colours. */
internal data class Palette(
    val background: Color, val surface: Color, val border: Color, val text: Color, val muted: Color,
    val accent: Color, val accent2: Color, val warn: Color, val critical: Color,
) {
    companion object {
        fun of(theme: PanelTheme) = Palette(
            background = color(theme.background, Defaults.background),
            surface = color(theme.surface, Defaults.surface),
            border = color(theme.border, Defaults.border),
            text = color(theme.text, Defaults.text),
            muted = color(theme.muted, Defaults.muted),
            accent = color(theme.accent, Defaults.accent),
            accent2 = color(theme.accent2, Defaults.accent2),
            warn = color(theme.warn, Defaults.warn),
            critical = color(theme.critical, Defaults.critical),
        )
    }
}

internal fun color(hex: String?, fallback: String): Color =
    parseColor(hex) ?: parseColor(fallback) ?: Color.Black

internal fun parseColor(hex: String?): Color? {
    val digits = hex?.trim()?.removePrefix("#") ?: return null
    val value = digits.toLongOrNull(16) ?: return null
    return when (digits.length) {
        6 -> Color(0xFF000000 or value)
        8 -> Color(value)
        else -> null
    }
}

internal fun format(value: Double?, decimals: Int): String =
    if (value == null || value.isNaN()) "—" else String.format(Locale.getDefault(), "%.${decimals.coerceIn(0, 3)}f", value)

/** Columns for the current shape: the host's count in landscape, about half in portrait. */
internal fun columnsFor(layoutColumns: Int, landscape: Boolean): Int {
    val wide = layoutColumns.coerceIn(1, 8)
    return if (landscape) wide else max(1, ceil(wide / 2.0).toInt())
}

/** Packs tiles into rows of [columns] cells, honouring each tile's span. */
internal fun rows(tiles: List<Tile>, columns: Int): List<List<Tile>> {
    val result = mutableListOf<MutableList<Tile>>()
    var used = columns
    for (tile in tiles) {
        val span = tile.span.toInt().coerceIn(1, columns)
        if (used + span > columns) {
            result += mutableListOf<Tile>()
            used = 0
        }
        result.last() += tile
        used += span
    }
    return result
}

@Composable
internal fun PanelScreen(state: PanelState, identify: String?, kiosk: String, onView: (String?) -> Unit = {}, controls: PanelControls = PanelControls()) {
    val layout = state.layout
    val palette = remember(layout?.theme) { Palette.of(layout?.theme ?: Defaults) }
    val shift by burnInShift()

    // The bold design paints its soft surface colour over the whole screen, so it runs into the camera and edges.
    val page = if (layout?.compact == true && layout.design == "bold") palette.surface else palette.background
    // Only content keeps clear of the camera cutout; backgrounds that touch an edge reach under it (see Modifier.bleed).
    val cutout = WindowInsets.displayCutout.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val reach = 14.dp // the 10 dp page padding plus room for the burn-in shift
    val bleed = Bleed(cutout.calculateLeftPadding(direction) + reach, cutout.calculateTopPadding() + reach, cutout.calculateRightPadding(direction) + reach, cutout.calculateBottomPadding() + reach)
    Box(Modifier.fillMaxSize().background(page)) {
        CompositionLocalProvider(LocalBleed provides bleed) {
            // Nothing else (status or navigation bars) is shown while running.
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).offset(shift.first.dp, shift.second.dp).padding(10.dp)) {
                if (state.connected && layout != null) Dashboard(state, layout, palette, onView, controls)
                else Waiting(palette, state.host?.host)
            }
        }
        if (identify != null) Identify(identify, kiosk, palette)
    }
}

/** Moves everything a few pixels every two minutes so static parts don't burn into OLED screens. */
@Composable
private fun burnInShift() = produceState(0 to 0) {
    val steps = listOf(0 to 0, 2 to 1, 3 to -1, 1 to -3, -2 to -2, -3 to 1, -1 to 3, 2 to 2)
    var index = 0
    while (true) {
        delay(120_000)
        index = (index + 1) % steps.size
        value = steps[index]
    }
}

@Composable
private fun Waiting(palette: Palette, host: String?) {
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(0.25f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "glow")
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(14.dp).alpha(glow).clip(RoundedCornerShape(7.dp)).background(palette.accent))
        Spacer(Modifier.height(18.dp))
        BasicText("Waiting for PC", style = TextStyle(color = palette.text, fontSize = 26.sp, fontWeight = FontWeight.Medium))
        Spacer(Modifier.height(6.dp))
        BasicText(
            if (host.isNullOrBlank()) "Connect this phone to the PC with USB or Wi-Fi debugging"
            else "Lost connection to $host",
            style = TextStyle(color = palette.muted, fontSize = 15.sp),
        )
    }
}

@Composable
private fun Identify(text: String, kiosk: String, palette: Palette) {
    Box(Modifier.fillMaxSize().background(palette.background.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BasicText(text, style = TextStyle(color = palette.text, fontSize = 34.sp, fontWeight = FontWeight.SemiBold))
            Spacer(Modifier.height(8.dp))
            BasicText("Kiosk: $kiosk", style = TextStyle(color = palette.muted, fontSize = 18.sp))
        }
    }
}

@Composable
private fun Dashboard(state: PanelState, layout: PanelLayout, palette: Palette, onView: (String?) -> Unit, controls: PanelControls) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        // The design is drawn for 800 x 360 dp and scales to any display.
        val scale = (if (landscape) min(maxWidth.value / 800f, maxHeight.value / 360f) else min(maxWidth.value / 360f, maxHeight.value / 720f))
            .coerceIn(0.6f, 3f)
        var open by remember { mutableStateOf<Tile?>(null) }
        var controlsOpen by remember { mutableStateOf(false) }
        var appsOpen by remember { mutableStateOf(false) }
        LaunchedEffect(layout.apps) { if (layout.apps <= 0) appsOpen = false }
        LaunchedEffect(open, controlsOpen, appsOpen) {
            onView(when {
                controlsOpen -> "@control"
                appsOpen -> "@apps"
                else -> open?.let { it.id.ifEmpty { it.label } }
            })
        }
        CompositionLocalProvider(LocalScale provides scale, LocalOpen provides { open = it }, LocalOpenControls provides { controlsOpen = true }) {
            Box(Modifier.fillMaxSize()) {
                val tile = open
                when {
                    controlsOpen -> ControlScreen(layout, controls, palette, state.values) { controlsOpen = false }
                    appsOpen -> AppsDetailScreen(state.apps, palette) { appsOpen = false }
                    tile?.diskDetails == true -> DiskDetailScreen(tile, state.disks, palette) { open = null }
                    tile != null -> DetailScreen(tile, state, palette) { open = null }
                    layout.compact -> CompactDashboard(state, layout, palette, landscape)
                    layout.rows.isEmpty() -> LegacyDashboard(state, layout, palette, landscape) { appsOpen = true }
                    else -> RowsDashboard(state, layout, palette, landscape) { appsOpen = true }
                }
                state.power?.let { PowerCountdownOverlay(it, palette) { controls.onPower("cancel") } }
            }
        }
    }
}

@Composable
private fun RowsDashboard(state: PanelState, layout: PanelLayout, palette: Palette, landscape: Boolean, onApps: () -> Unit) {
    val gap = 6f.d()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
        HeaderBar(layout, state, palette)
        if (landscape) {
            for (row in layout.rows) {
                Row(Modifier.fillMaxWidth().weight(row.weight.toFloat().coerceAtLeast(0.1f)), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (tile in row.tiles)
                        RichTile(tile, state, palette, Modifier.weight(tile.span.toFloat().coerceAtLeast(0.1f)).fillMaxHeight())
                }
            }
        } else {
            // Held upright, every tile gets the full width in turn.
            for (tile in layout.rows.flatMap { it.tiles })
                RichTile(tile, state, palette, Modifier.fillMaxWidth().weight(if (tile.kind == "card") 1.7f else 1f))
        }
        DashboardFooter(state, layout, palette, compactLog = !landscape, onApps = onApps)
    }
}

@Composable
private fun RichTile(tile: Tile, state: PanelState, palette: Palette, base: Modifier) {
    val modifier = base.tappable(tile)
    when (tile.kind) {
        "card" -> CardTile(tile, state, palette, modifier)
        "meter" -> MeterTile(tile, state, palette, modifier)
        "io" -> IoTile(tile, state, palette, modifier)
        "text" -> TextTile(tile, state, palette, modifier)
        else -> TileCard(tile, state, palette, modifier)
    }
}

/** Hosts that send a flat tile list instead of rows. */
@Composable
private fun LegacyDashboard(state: PanelState, layout: PanelLayout, palette: Palette, landscape: Boolean, onApps: () -> Unit) {
    val columns = columnsFor(layout.columns, landscape)
    val rows = remember(layout.tiles, columns) { rows(layout.tiles, columns) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6f.d())) {
        if (layout.title.isNotBlank() || layout.header.clock) HeaderBar(layout, state, palette)
        for (row in rows) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6f.d())) {
                var used = 0
                for (tile in row) {
                    val span = tile.span.toInt().coerceIn(1, columns)
                    used += span
                    RichTile(tile, state, palette, Modifier.weight(span.toFloat()).fillMaxHeight())
                }
                if (used < columns) Spacer(Modifier.weight((columns - used).toFloat()))
            }
        }
        DashboardFooter(state, layout, palette, compactLog = !landscape, onApps = onApps)
    }
}

@Composable
private fun DashboardFooter(state: PanelState, layout: PanelLayout, palette: Palette, compactLog: Boolean, onApps: () -> Unit) {
    if (layout.log == null && layout.apps <= 0) return
    val lines = (layout.log?.lines ?: 4).coerceIn(1, 8)
    Row(Modifier.fillMaxWidth().height((lines * 14.5f + 2f).d())) {
        if (layout.log != null) LogStrip(state.log, lines, palette, Modifier.weight(1f).fillMaxHeight(), compactLog)
        else Spacer(Modifier.weight(1f))
        if (layout.apps > 0) {
            AppsStrip(state.apps.take(layout.apps.coerceAtMost(3)), palette, Modifier.width(124f.d()).fillMaxHeight(), onApps)
        }
    }
}

@Composable
internal fun TileCard(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val value = state.values?.numbers?.get(tile.id)
    val caption = tile.caption?.let { state.values?.strings?.get(it) }
    val tone = when {
        value == null -> palette.muted
        tile.critical != null && value >= tile.critical -> palette.critical
        tile.warn != null && value >= tile.warn -> palette.warn
        else -> parseColor(tile.accent) ?: palette.accent
    }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(18.dp)).background(palette.surface).padding(16.dp)) {
        // Short, wide tiles (landscape) put the reading beside the label instead of under it.
        val wide = maxWidth > maxHeight * 1.8f
        val unitSize = min(maxWidth.value, maxHeight.value * 1.6f)
        val sparkHeight = (maxHeight * 0.16f).coerceIn(14.dp, 48.dp)
        Column(Modifier.fillMaxSize()) {
            if (wide) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Label(tile.label, caption, palette, unitSize)
                        if (tile.kind == "gauge") FitReading(tile, value, tone, Modifier.fillMaxWidth().weight(1f), Alignment.BottomStart)
                    }
                    when (tile.kind) {
                        "gauge" -> Gauge(tile, value, tone, palette, showReading = false, modifier = Modifier.fillMaxHeight().aspectRatio(1f))
                        "text" -> FitText(state.values?.strings?.get(tile.id) ?: "—", palette.text, Modifier.weight(1f).fillMaxHeight())
                        else -> FitReading(tile, value, tone, Modifier.weight(1f).fillMaxHeight(), Alignment.CenterEnd)
                    }
                }
            } else {
                Label(tile.label, caption, palette, unitSize)
                val body = Modifier.fillMaxWidth().weight(1f)
                when (tile.kind) {
                    "gauge" -> Gauge(tile, value, tone, palette, showReading = true, modifier = body)
                    "text" -> FitText(state.values?.strings?.get(tile.id) ?: "—", palette.text, body)
                    else -> FitReading(tile, value, tone, body, Alignment.Center)
                }
            }
            if (tile.history) {
                Spacer(Modifier.height(6.dp))
                Sparkline(state.history[tile.id].orEmpty(), tile, tone, Modifier.fillMaxWidth().height(sparkHeight))
            }
            if (tile.kind == "bar") {
                Spacer(Modifier.height(6.dp))
                Bar(tile, value, tone, palette)
            }
        }
    }
}

/** A reading sized to fill the space it is given. */
@Composable
private fun FitReading(tile: Tile, value: Double?, tone: Color, modifier: Modifier, alignment: Alignment) {
    BoxWithConstraints(modifier, contentAlignment = alignment) {
        Reading(tile, value, tone, maxWidth, maxHeight)
    }
}

@Composable
private fun FitText(text: String, color: Color, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        BigText(text, color, maxWidth, maxHeight, 0.4f)
    }
}

@Composable
private fun Label(label: String, caption: String?, palette: Palette, unitSize: Float) {
    val size = (unitSize / 16f).coerceIn(13f, 22f)
    BasicText(label.uppercase(), style = TextStyle(color = palette.text, fontSize = size.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp), maxLines = 1)
    if (!caption.isNullOrBlank()) {
        BasicText(caption, style = TextStyle(color = palette.muted, fontSize = (size * 0.72f).sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Reading(tile: Tile, value: Double?, tone: Color, width: Dp, height: Dp) {
    val density = LocalDensity.current
    // Fit roughly four digits plus the unit inside the tile.
    val numberPx = with(density) { min(height.toPx() * 0.8f, width.toPx() / 2.9f) }
    val numberSize = with(density) { numberPx.toSp() }
    Row(verticalAlignment = Alignment.Bottom) {
        BasicText(
            format(value, tile.decimals),
            style = TextStyle(color = tone, fontSize = numberSize, fontWeight = FontWeight.Light, fontFamily = FontFamily.SansSerif),
            maxLines = 1,
        )
        if (tile.unit.isNotEmpty() && value != null) {
            BasicText(
                tile.unit,
                style = TextStyle(color = tone.copy(alpha = 0.75f), fontSize = numberSize * 0.36f),
                modifier = Modifier.padding(start = 4.dp, bottom = with(density) { (numberPx * 0.14f).toDp() }),
            )
        }
    }
}

@Composable
private fun BigText(text: String, color: Color, width: Dp, height: Dp, factor: Float) {
    val size = with(LocalDensity.current) { min(height.toPx() * factor, width.toPx() / 10f).toSp() }
    BasicText(text, style = TextStyle(color = color, fontSize = size), maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Gauge(tile: Tile, value: Double?, tone: Color, palette: Palette, showReading: Boolean, modifier: Modifier) {
    val fraction = fraction(tile, value)
    val animated by animateFloatAsState(fraction, tween(600), label = "gauge")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = min(maxWidth.value, maxHeight.value * 1.15f).dp
        Canvas(Modifier.size(side)) {
            val stroke = size.minDimension * 0.085f
            val inset = stroke / 2 + 2f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            drawArc(palette.muted.copy(alpha = 0.22f), 150f, 240f, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            if (value != null) {
                drawArc(tone, 150f, 240f * animated, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        if (showReading) Reading(tile, value, tone, side * 0.7f, side * 0.4f)
    }
}

@Composable
private fun Bar(tile: Tile, value: Double?, tone: Color, palette: Palette) {
    val animated by animateFloatAsState(fraction(tile, value), tween(600), label = "bar")
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val radius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
        drawRoundRect(palette.muted.copy(alpha = 0.22f), cornerRadius = radius)
        if (value != null) drawRoundRect(tone, size = Size(size.width * animated, size.height), cornerRadius = radius)
    }
}

@Composable
private fun Sparkline(points: List<Float>, tile: Tile, tone: Color, modifier: Modifier) {
    Canvas(modifier.alpha(0.6f)) {
        if (points.size < 2) return@Canvas
        val span = (tile.max - tile.min).takeIf { it > 0 } ?: 1.0
        val step = size.width / (PanelLink.HISTORY_SIZE - 1)
        val start = size.width - step * (points.size - 1)
        val path = Path()
        var drawing = false
        points.forEachIndexed { index, point ->
            if (point.isNaN()) {
                drawing = false
                return@forEachIndexed
            }
            val share = ((point - tile.min) / span).toFloat().coerceIn(0f, 1f)
            val x = start + step * index
            val y = size.height * (1f - share)
            if (drawing) path.lineTo(x, y) else path.moveTo(x, y)
            drawing = true
        }
        drawPath(path, tone, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

internal fun fraction(tile: Tile, value: Double?): Float {
    if (value == null || value.isNaN()) return 0f
    val span = tile.max - tile.min
    if (span <= 0) return 0f
    return ((value - tile.min) / span).toFloat().coerceIn(0f, 1f)
}
