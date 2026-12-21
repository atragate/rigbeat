package com.rigbeat.panel

import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.min

/** Layout units are designed for an 800 x 360 dp panel and scale up with the display. */
internal val LocalScale = compositionLocalOf { 1f }

@Composable internal fun Float.d(): Dp = (this * LocalScale.current).dp
@Composable internal fun Float.s(): TextUnit = (this * LocalScale.current).sp

@Composable
internal fun Txt(
    text: String,
    size: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Medium,
    mono: Boolean = false,
    spacing: Float = 0f,
    align: TextAlign? = null,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color, fontSize = size.s(), fontWeight = weight, textAlign = align ?: TextAlign.Unspecified,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default, letterSpacing = spacing.s(),
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The colour a reading takes: red or amber past its limits, otherwise [base]. */
internal fun toneFor(value: Double?, warn: Double?, critical: Double?, base: Color, palette: Palette): Color = when {
    value == null -> palette.muted
    critical != null && value >= critical -> palette.critical
    warn != null && value >= warn -> palette.warn
    else -> base
}

@Composable
internal fun Frame(modifier: Modifier, palette: Palette, edge: Color? = null, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(9f.d())
    Box(
        modifier
            .clip(shape)
            .background(palette.surface)
            .border(1f.d(), edge ?: palette.border, shape)
            .padding(horizontal = 10f.d(), vertical = 7f.d()),
        content = content,
    )
}

@Composable
private fun Divider(palette: Palette, modifier: Modifier) = Box(modifier.background(palette.border))

@Composable
internal fun TitleRow(tile: Tile, caption: String?, palette: Palette, accent: Color, trailing: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6f.d())) {
        IconGlyph(tile.icon, accent, Modifier.size(17f.d()))
        Txt(tile.label, 15f, palette.text, weight = FontWeight.Bold, spacing = 0.5f)
        if (!caption.isNullOrBlank()) {
            Divider(palette, Modifier.width(1f.d()).height(13f.d()))
            Txt(caption, 12f, palette.muted, Modifier.weight(1f))
        } else {
            Box(Modifier.weight(1f))
        }
        if (trailing != null) Txt(trailing, 12f, palette.text)
    }
}

// ---- Header ------------------------------------------------------------------------------------

@Composable
internal fun HeaderBar(layout: PanelLayout, state: PanelState, palette: Palette) {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000)
        }
    }
    val quiet = state.receivedAt != 0L && SystemClock.elapsedRealtime() - state.receivedAt > 6_000 && now > 0
    Row(Modifier.fillMaxWidth().height(24f.d()), verticalAlignment = Alignment.CenterVertically) {
        IconGlyph(layout.header.icon, palette.accent, Modifier.size(20f.d()))
        Spacer(Modifier.width(8f.d()))
        Divider(palette, Modifier.width(1f.d()).height(16f.d()))
        Spacer(Modifier.width(8f.d()))
        Txt(layout.title.ifBlank { state.host?.host.orEmpty() }.uppercase(), 17f, palette.text, Modifier.weight(1f).opensControls(layout.controls), FontWeight.Bold, spacing = 1f)
        if (layout.header.status) {
            val color = if (quiet) palette.warn else palette.accent
            Box(Modifier.size(8f.d()).clip(CircleShape).background(color))
            Spacer(Modifier.width(6f.d()))
            Txt(if (quiet) "NO DATA" else "ONLINE", 15f, color, weight = FontWeight.SemiBold, spacing = 0.5f)
        }
        if (layout.header.clock) {
            if (layout.header.status) {
                Spacer(Modifier.width(10f.d()))
                Divider(palette, Modifier.width(1f.d()).height(16f.d()))
                Spacer(Modifier.width(10f.d()))
            }
            Txt(clockText(now), 17f, palette.text, weight = FontWeight.Bold, mono = true)
        }
    }
}

// ---- Card: ring gauge, stats and a 60 second chart -------------------------------------------

@Composable
internal fun CardTile(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val values = state.values
    val load = values?.numbers?.get(tile.id)
    val base = parseColor(tile.accent) ?: palette.accent
    val tone = toneFor(load, tile.warn, tile.critical, base, palette)
    val alarming = tone == palette.critical
    Frame(modifier, palette, edge = if (alarming) palette.critical.copy(alpha = 0.7f) else null) {
        // The 60 second chart is a soft backdrop across the whole card, so it never takes room from the readings.
        if (tile.chart) BackdropChart(state.history[tile.id].orEmpty(), tile, tone, palette, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3f.d())) {
            TitleRow(tile, tile.caption?.let { values?.strings?.get(it) }, palette, base)
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10f.d())) {
                Ring(load, tile, tone, palette, Modifier.fillMaxHeight().aspectRatio(1f))
                Divider(palette, Modifier.align(Alignment.CenterVertically).width(1f.d()).fillMaxHeight(0.78f))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                    for (stat in tile.stats) StatRow(stat, values, palette)
                }
            }
        }
    }
}

@Composable
internal fun Ring(value: Double?, tile: Tile, tone: Color, palette: Palette, modifier: Modifier) {
    val fraction by animateFloatAsState(fraction(tile, value), tween(500), label = "ring")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val diameter = min(maxWidth.value, maxHeight.value)
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.09f
            val inset = stroke * 0.8f
            val topLeft = Offset(inset, inset)
            val arc = Size(size.width - inset * 2, size.height - inset * 2)
            drawArc(palette.border, 135f, 270f, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            if (value != null) {
                drawArc(tone.copy(alpha = 0.16f), 135f, 270f * fraction, false, topLeft, arc, style = Stroke(stroke * 1.45f, cap = StrokeCap.Round))
                drawArc(tone, 135f, 270f * fraction, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        val reading = formatReading(value, tile.format, tile.scale, tile.decimals, "")
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = (diameter * 0.16f).dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(reading.text, style = TextStyle(color = palette.text, fontSize = (diameter * 0.30f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
                if (value != null && tile.unit.isNotEmpty())
                    BasicText(tile.unit, style = TextStyle(color = palette.text, fontSize = (diameter * 0.16f).sp, fontWeight = FontWeight.Medium), maxLines = 1,
                        modifier = Modifier.padding(bottom = (diameter * 0.03f).dp))
            }
            tile.subLabel?.let {
                BasicText(it, style = TextStyle(color = palette.muted, fontSize = (diameter * 0.07f).sp, letterSpacing = (diameter * 0.006f).sp), maxLines = 1)
            }
        }
    }
}

@Composable
internal fun StatRow(stat: Stat, values: Values?, palette: Palette) {
    val value = stat.read(values)
    val tone = if (stat.of != null) palette.text else toneFor(value, stat.warn, stat.critical, palette.accent2, palette)
    val text = stat.text(values)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconGlyph(stat.icon, palette.muted, Modifier.size(14f.d()))
        Spacer(Modifier.width(6f.d()))
        Txt(stat.label, 11.5f, palette.muted, Modifier.weight(1f), spacing = 0.4f)
        Row(verticalAlignment = Alignment.Bottom) {
            Txt(text.text, 15f, tone, weight = FontWeight.Bold)
            if (text.unit.isNotEmpty()) {
                Spacer(Modifier.width(3f.d()))
                Txt(text.unit, 11f, tone.copy(alpha = 0.8f), Modifier.padding(bottom = 1f.d()))
            }
        }
    }
}

// ---- Meter: a big number and a segmented bar -------------------------------------------------

@Composable
internal fun MeterTile(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val values = state.values
    val value = values?.numbers?.get(tile.id)
    val base = parseColor(tile.accent) ?: palette.accent
    val tone = toneFor(value, tile.warn, tile.critical, base, palette)
    val detail = tile.detail?.text(values)
    Frame(modifier, palette) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2f.d())) {
            TitleRow(tile, null, palette, base, trailing = detail?.let { "${it.text} ${it.unit}".trim() })
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val size = min(maxHeight.value * 0.66f, 38f * LocalScale.current)
                Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10f.d())) {
                    val reading = formatReading(value, tile.format, tile.scale, tile.decimals, tile.unit)
                    Row(verticalAlignment = Alignment.Bottom) {
                        BasicText(reading.text, style = TextStyle(color = tone, fontSize = size.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        if (value != null) BasicText(reading.unit, style = TextStyle(color = tone, fontSize = (size * 0.5f).sp), maxLines = 1)
                    }
                    SegmentedBar(fraction(tile, value), tone, palette, Modifier.weight(1f).height((size * 0.5f).dp))
                }
            }
        }
    }
}

@Composable
internal fun SegmentedBar(fraction: Float, tone: Color, palette: Palette, modifier: Modifier) {
    val animated by animateFloatAsState(fraction, tween(500), label = "segments")
    Canvas(modifier) {
        val segments = 12
        val gap = size.width * 0.012f
        val width = (size.width - gap * (segments - 1)) / segments
        val lit = animated * segments
        for (index in 0 until segments) {
            val share = (lit - index).coerceIn(0f, 1f)
            val color = if (share >= 1f) tone else if (share > 0f) tone.copy(alpha = 0.35f + 0.65f * share) else palette.border
            drawRoundRect(color, Offset(index * (width + gap), 0f), Size(width, size.height), CornerRadius(size.height * 0.12f))
        }
    }
}

// ---- I/O: labelled rows, each with its own sparkline ----------------------------------------

@Composable
internal fun IoTile(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val values = state.values
    val base = parseColor(tile.accent) ?: palette.accent
    Frame(modifier, palette) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(1f.d())) {
            TitleRow(tile, null, palette, base)
            for (row in tile.rows) {
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconGlyph(row.icon, palette.muted, Modifier.size(13f.d()))
                    Spacer(Modifier.width(4f.d()))
                    Txt(row.label, 10f, palette.muted, Modifier.width(44f.d()))
                    val text = row.text(values)
                    Row(Modifier.width(78f.d()), verticalAlignment = Alignment.Bottom) {
                        Txt(text.text, 14f, base, weight = FontWeight.Bold)
                        if (text.unit.isNotEmpty()) {
                            Spacer(Modifier.width(3f.d()))
                            Txt(text.unit, 10f, palette.muted, Modifier.padding(bottom = 1f.d()))
                        }
                    }
                    AreaChart(state.history[row.id].orEmpty(), 0.0, 0.0, base, palette, Modifier.weight(1f).fillMaxHeight(0.8f), autoscale = true, grid = false)
                }
            }
        }
    }
}

// ---- Text: a single large string, such as uptime -----------------------------------------------

@Composable
internal fun TextTile(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val values = state.values
    val base = parseColor(tile.accent) ?: palette.accent
    val text = if (tile.format != null || tile.id in (values?.numbers ?: emptyMap()))
        formatReading(values?.numbers?.get(tile.id), tile.format, tile.scale, tile.decimals, tile.unit).let { "${it.text} ${it.unit}".trim() }
    else values?.strings?.get(tile.id) ?: "—"
    Frame(modifier, palette) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2f.d())) {
            TitleRow(tile, null, palette, base)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                val size = min(maxHeight.value * 0.62f, maxWidth.value / (max(text.length, 6) * 0.55f))
                BasicText(text, style = TextStyle(color = base, fontSize = size.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
    }
}

// ---- Log ---------------------------------------------------------------------------------------

@Composable
internal fun LogStrip(lines: List<LogLine>, count: Int, palette: Palette, modifier: Modifier, compact: Boolean) {
    val blink = rememberInfiniteTransition(label = "cursor")
    val cursor by blink.animateFloat(0f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "cursor")
    Row(modifier) {
        Box(Modifier.width(3f.d()).fillMaxHeight().background(palette.accent))
        Spacer(Modifier.width(8f.d()))
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom) {
            val shown = lines.takeLast(count)
            if (shown.isEmpty()) {
                BasicText(
                    "[--:--:--]  INFO  panel    > waiting for events",
                    style = TextStyle(color = palette.muted, fontSize = 11.5f.s(), fontFamily = FontFamily.Monospace), maxLines = 1,
                )
            }
            shown.forEachIndexed { index, line ->
                val levelColor = when (line.level.uppercase()) {
                    "WARN", "WARNING" -> palette.warn
                    "ERROR", "CRIT", "CRITICAL" -> palette.critical
                    else -> palette.accent
                }
                val last = index == shown.lastIndex
                BasicText(
                    buildAnnotatedString {
                        if (!compact || (line.source != "apps" && line.source != "proc")) {
                            withStyle(SpanStyle(color = palette.muted)) { append("[${clockText(line.time)}]  ") }
                            withStyle(SpanStyle(color = levelColor, fontWeight = FontWeight.Bold)) { append(line.level.uppercase().padEnd(5)) }
                            withStyle(SpanStyle(color = palette.accent2)) { append(line.source.take(8).padEnd(9)) }
                            withStyle(SpanStyle(color = palette.muted)) { append("> ") }
                        }
                        withStyle(SpanStyle(color = if (levelColor == palette.accent) palette.text else levelColor)) { append(line.message) }
                        if (last) withStyle(SpanStyle(color = palette.text.copy(alpha = cursor))) { append(" _") }
                    },
                    style = TextStyle(fontSize = 11.5f.s(), fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ---- Charts ----------------------------------------------------------------------------------

/**
 * A filled line chart of the last samples, newest at the right. Gaps (unavailable readings) break
 * the line. [autoscale] fits the vertical range to the data, for rates with no natural maximum.
 */
@Composable
internal fun AreaChart(
    points: List<Float>, min: Double, max: Double, tone: Color, palette: Palette, modifier: Modifier,
    autoscale: Boolean = false, grid: Boolean = true,
) {
    val stroke = 1.6f.d()
    Canvas(modifier) {
        val lineWidth = stroke.toPx()
        if (grid) {
            for (index in 1..3) {
                val y = size.height * index / 4
                drawLine(palette.border.copy(alpha = 0.8f), Offset(0f, y), Offset(size.width, y), 1f)
            }
        }
        val finite = points.filter { !it.isNaN() }
        if (finite.size < 2) return@Canvas
        val low = if (autoscale) 0.0 else min
        val high = if (autoscale) maxOf(finite.max().toDouble() * 1.15, 1.0) else max
        val span = (high - low).takeIf { it > 0 } ?: 1.0
        val step = size.width / (PanelLink.HISTORY_SIZE - 1)
        val start = size.width - step * (points.size - 1)
        fun y(value: Float) = size.height * (1f - ((value - low) / span).toFloat().coerceIn(0f, 1f)) * 0.94f + size.height * 0.03f

        var segment = mutableListOf<Offset>()
        fun flush() {
            if (segment.size >= 2) {
                val line = Path().apply { moveTo(segment.first().x, segment.first().y); segment.drop(1).forEach { lineTo(it.x, it.y) } }
                val fill = Path().apply {
                    moveTo(segment.first().x, size.height)
                    segment.forEach { lineTo(it.x, it.y) }
                    lineTo(segment.last().x, size.height)
                    close()
                }
                drawPath(fill, Brush.verticalGradient(listOf(tone.copy(alpha = 0.38f), tone.copy(alpha = 0f)), 0f, size.height))
                drawPath(line, tone, style = Stroke(lineWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            segment = mutableListOf()
        }
        points.forEachIndexed { index, point ->
            if (point.isNaN()) flush() else segment += Offset(start + step * index, y(point))
        }
        val tail = segment.lastOrNull()
        flush()
        if (tail != null) drawCircle(tone, lineWidth * 1.4f, tail)
    }
}
