package com.rigbeat.panel

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** How far past the content area a background may reach to bleed to each screen edge: the camera cutout plus the page padding. */
internal data class Bleed(val left: Dp = 0.dp, val top: Dp = 0.dp, val right: Dp = 0.dp, val bottom: Dp = 0.dp)

internal val LocalBleed = compositionLocalOf { Bleed() }

/**
 * Paints [color] behind this element and carries it to the chosen screen edges, under the camera cutout. Only content is
 * kept clear of the safe area; backgrounds run all the way to the edge and may be cut off by it.
 */
internal fun Modifier.bleed(color: Color, left: Boolean = false, top: Boolean = false, right: Boolean = false, bottom: Boolean = false): Modifier = composed {
    val reach = LocalBleed.current
    drawBehind {
        val l = if (left) reach.left.toPx() else 0f
        val t = if (top) reach.top.toPx() else 0f
        val r = if (right) reach.right.toPx() else 0f
        val b = if (bottom) reach.bottom.toPx() else 0f
        drawRect(color, Offset(-l, -t), Size(size.width + l + r, size.height + t + b))
    }
}

/**
 * The compact panel: CPU, RAM and GPU as large gauges with two readings under each, and an FPS banner while a game
 * runs. The PC chooses it and the colours, so there is nothing to tap here.
 */
@Composable
internal fun CompactDashboard(state: PanelState, layout: PanelLayout, palette: Palette, landscape: Boolean) {
    val tiles = layout.allTiles
    val panels = tiles.filter { it.kind == "compact" }
    val banner = tiles.firstOrNull { it.kind == "fps" }?.takeIf { state.game != null }
    val gap = 8.dp
    when (layout.design) {
        "rows" -> { RowsDesign(panels, banner, state, palette, landscape); return }
        "bold" -> { BoldDesign(panels, banner, state, palette, landscape); return }
    }
    if (landscape) {
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (tile in panels) CompactPanel(tile, state, palette, Modifier.weight(1f).fillMaxHeight())
            }
            if (banner != null) FpsBanner(banner, state, palette, Modifier.align(Alignment.TopCenter).fillMaxWidth(0.4f).fillMaxHeight(0.2f), fullWidth = false)
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (banner != null) FpsBanner(banner, state, palette, Modifier.fillMaxWidth().height(52.dp), fullWidth = true)
            for (tile in panels) CompactPanel(tile, state, palette, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun CompactPanel(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val values = state.values
    val value = values?.numbers?.get(tile.id)
    val base = parseColor(tile.accent) ?: palette.accent
    val tone = toneFor(value, tile.warn, tile.critical, base, palette)
    val ring = tile.icon != "ram"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            val unit = min(maxWidth.value, maxHeight.value * if (ring) 1f else 1.25f)
            val fraction by animateFloatAsState(fraction(tile, value), tween(600), label = "compact")
            if (ring) TickRing(fraction, value != null, tone, palette, Modifier.size((min(maxWidth.value, maxHeight.value) * 0.9f).dp))
            // Titles, numbers, lines and graphics sit at the same height in every panel.
            Column(
                Modifier.fillMaxSize().padding(top = (unit * 0.16f).dp, bottom = (unit * 0.05f).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(tile.label, style = TextStyle(color = base, fontSize = (unit * 0.1f).sp, fontWeight = FontWeight.Bold, letterSpacing = (unit * 0.005f).sp), maxLines = 1)
                val reading = formatReading(value, null, 1.0, tile.decimals, tile.unit)
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(reading.text, style = TextStyle(color = tone, fontSize = (unit * 0.32f).sp, fontWeight = FontWeight.ExtraBold), maxLines = 1)
                    if (value != null) BasicText(
                        reading.unit, style = TextStyle(color = palette.text, fontSize = (unit * 0.12f).sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(start = (unit * 0.015f).dp, bottom = (unit * 0.04f).dp),
                    )
                }
                Column(
                    Modifier.height((unit * 0.2f).dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy((unit * 0.015f).dp),
                ) { for (line in tile.rows) CompactLine(line, values, palette, unit) }
                Spacer(Modifier.weight(1f))
                if (ring) IconGlyph(tile.icon, base, Modifier.size((unit * 0.13f).dp))
                else MemoryStick(fraction, tone, palette, Modifier.fillMaxWidth(0.92f).aspectRatio(4.4f))
            }
        }
        StatPill(tile.stats, values, palette, Modifier.fillMaxWidth(), words = !ring)
    }
}

/** One line under the big number: a temperature, `14.4 / 32 GB`, or `VRAM 8.4 / 12 GB`. */
@Composable
private fun CompactLine(stat: Stat, values: Values?, palette: Palette, unit: Float) {
    val text = stat.text(values)
    val size = (unit * 0.075f).sp
    val tone = toneFor(stat.read(values).takeIf { stat.of == null }, stat.warn, stat.critical, palette.text, palette)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((unit * 0.02f).dp)) {
        if (stat.label.isNotBlank()) BasicText(stat.label, style = TextStyle(color = palette.muted, fontSize = size), maxLines = 1)
        else IconGlyph(stat.icon, palette.muted, Modifier.size((unit * 0.08f).dp))
        BasicText(joinUnit(text), style = TextStyle(color = tone, fontSize = size, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

internal fun joinUnit(text: Formatted): String =
    if (text.unit.isEmpty()) text.text else if (text.unit.startsWith("°") || text.unit.startsWith("%")) text.text + text.unit else "${text.text} ${text.unit}"

/** Two labelled readings in a rounded strip, such as `Clock 5.2 GHz | Power 68 W`. */
@Composable
private fun StatPill(stats: List<Stat>, values: Values?, palette: Palette, modifier: Modifier, words: Boolean = false) {
    BoxWithConstraints(modifier) {
        val size = (maxWidth.value * 0.048f).coerceIn(10f, 17f)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.surface).padding(horizontal = 8.dp, vertical = (size * 0.7f).dp),
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
        ) {
            stats.forEachIndexed { index, stat ->
                if (index > 0) Box(Modifier.width(1.dp).height((size * 1.4f).dp).background(palette.border))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((size * 0.35f).dp)) {
                    IconGlyph(stat.icon, palette.accent, Modifier.size((size * 1.2f).dp))
                    // Memory readings (Avail., Cache) keep their words; the icons alone do not say which is which.
                    if (words) BasicText(stat.label, style = TextStyle(color = palette.muted, fontSize = (size * 0.85f).sp), maxLines = 1)
                    BasicText(joinUnit(stat.text(values)), style = TextStyle(color = palette.text, fontSize = size.sp, fontWeight = FontWeight.ExtraBold), maxLines = 1)
                }
            }
        }
    }
}

/** A ring of short ticks open at the bottom, lit clockwise from the lower left. */
@Composable
private fun TickRing(fraction: Float, hasValue: Boolean, tone: Color, palette: Palette, modifier: Modifier) {
    Canvas(modifier) {
        val ticks = 60
        val start = 120.0
        val sweep = 300.0
        val outer = size.minDimension / 2f - 2f
        val lit = if (hasValue) fraction * ticks else 0f
        for (index in 0 until ticks) {
            val angle = (start + sweep * index / (ticks - 1)) * PI / 180.0
            val length = outer * if (index % 5 == 0) 0.085f else 0.055f
            val from = Offset(center.x + (outer * cos(angle)).toFloat(), center.y + (outer * sin(angle)).toFloat())
            val to = Offset(center.x + ((outer - length) * cos(angle)).toFloat(), center.y + ((outer - length) * sin(angle)).toFloat())
            val on = index < lit
            drawLine(if (on) tone else palette.muted.copy(alpha = 0.22f), from, to, outer * 0.022f, StrokeCap.Round)
        }
    }
}

/**
 * A memory module drawn like the real thing: an outlined board with side notches, ten rounded chips that light up with
 * usage (the one in progress fills from the left), and a row of contacts below with the key notch.
 */
@Composable
internal fun MemoryStick(fraction: Float, tone: Color, palette: Palette, modifier: Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val line = h * 0.035f
        val outline = palette.text
        val half = line / 2
        val top = h * 0.12f
        val bottom = h * 0.80f
        val corner = h * 0.05f
        val notchY = h * 0.32f
        val notchHalf = h * 0.07f
        val notchDepth = h * 0.06f
        val keyX = w * 0.505f
        val keyWidth = w * 0.035f
        val keyDepth = h * 0.06f

        val board = Path().apply {
            moveTo(half + corner, top)
            lineTo(w - half - corner, top)
            quadraticTo(w - half, top, w - half, top + corner)
            lineTo(w - half, notchY - notchHalf)
            lineTo(w - half - notchDepth, notchY - notchHalf * 0.4f)
            lineTo(w - half - notchDepth, notchY + notchHalf * 0.4f)
            lineTo(w - half, notchY + notchHalf)
            lineTo(w - half, bottom - corner)
            quadraticTo(w - half, bottom, w - half - corner, bottom)
            lineTo(keyX + keyWidth, bottom)
            lineTo(keyX + keyWidth, bottom - keyDepth)
            lineTo(keyX, bottom - keyDepth)
            lineTo(keyX, bottom)
            lineTo(half + corner, bottom)
            quadraticTo(half, bottom, half, bottom - corner)
            lineTo(half, notchY + notchHalf)
            lineTo(half + notchDepth, notchY + notchHalf * 0.4f)
            lineTo(half + notchDepth, notchY - notchHalf * 0.4f)
            lineTo(half, notchY - notchHalf)
            lineTo(half, top + corner)
            quadraticTo(half, top, half + corner, top)
            close()
        }
        drawPath(board, outline, style = Stroke(line, cap = StrokeCap.Round, join = StrokeJoin.Round))

        // Ten chips between the notches.
        val chips = 10
        val areaStart = w * 0.095f
        val areaWidth = w * 0.81f
        val gap = w * 0.0125f
        val chipWidth = (areaWidth - gap * (chips - 1)) / chips
        val chipTop = top + (bottom - top) * 0.2f
        val chipHeight = (bottom - top) * 0.6f
        val radius = CornerRadius(chipWidth * 0.12f)
        val off = palette.muted.copy(alpha = 0.3f)
        val lit = fraction * chips
        for (index in 0 until chips) {
            val x = areaStart + index * (chipWidth + gap)
            val share = (lit - index).coerceIn(0f, 1f)
            drawRoundRect(off, Offset(x, chipTop), Size(chipWidth, chipHeight), radius)
            if (share >= 1f) drawRoundRect(tone, Offset(x, chipTop), Size(chipWidth, chipHeight), radius)
            else if (share > 0f) clipRect(x, chipTop, x + chipWidth * share, chipTop + chipHeight) {
                drawRoundRect(tone, Offset(x, chipTop), Size(chipWidth, chipHeight), radius)
            }
        }

        // Contacts, with a gap at the key.
        val pins = 48
        val pinStart = w * 0.05f
        val pinSpan = w * 0.9f
        val pinTop = bottom + h * 0.05f
        val pinBottom = h * 0.97f
        for (index in 0 until pins) {
            val x = pinStart + pinSpan * index / (pins - 1)
            if (x > keyX - w * 0.004f && x < keyX + keyWidth + w * 0.004f) continue
            drawLine(outline, Offset(x, pinTop), Offset(x, pinBottom), h * 0.03f, StrokeCap.Butt)
        }
    }
}

/** The game's icon and name, then its frame rate, on a plate hanging from the top edge. */
@Composable
private fun FpsBanner(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier, fullWidth: Boolean) {
    val fps = state.values?.numbers?.get("fps")
    val icon = rememberGameIcon(state.game)
    val base = parseColor(tile.accent) ?: palette.accent
    BoxWithConstraints(modifier.bleed(palette.surface, top = true, left = fullWidth, right = fullWidth).clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)).background(palette.surface), contentAlignment = Alignment.Center) {
        val size = min(maxHeight.value * 0.52f, maxWidth.value * 0.12f).coerceAtLeast(12f)
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((size * 0.4f).dp)) {
            if (icon != null) Image(icon, null, Modifier.size((size * 1.1f).dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Fit)
            BasicText(
                state.game?.name.orEmpty(), modifier = Modifier.weight(1f, fill = false),
                style = TextStyle(color = palette.muted, fontSize = (size * 0.5f).sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.width(1.dp).height((size * 1.1f).dp).background(palette.border))
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(format(fps, 0), style = TextStyle(color = palette.text, fontSize = size.sp, fontWeight = FontWeight.Black), maxLines = 1)
                Spacer(Modifier.width((size * 0.2f).dp))
                BasicText("FPS", style = TextStyle(color = base, fontSize = (size * 0.5f).sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = Modifier.padding(bottom = (size * 0.1f).dp))
            }
        }
    }
}
