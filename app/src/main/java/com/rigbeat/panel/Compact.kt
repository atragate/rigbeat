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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
    if (landscape) {
        Box(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (tile in panels) CompactPanel(tile, state, palette, Modifier.weight(1f).fillMaxHeight())
            }
            if (banner != null) FpsBanner(banner, state, palette, Modifier.align(Alignment.TopCenter).fillMaxWidth(0.4f).fillMaxHeight(0.2f))
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            if (banner != null) FpsBanner(banner, state, palette, Modifier.fillMaxWidth().height(52.dp))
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
            if (ring) TickRing(fraction, value != null, tone, palette, Modifier.size(min(maxWidth.value, maxHeight.value).dp))
            Column(
                Modifier.fillMaxSize().padding(top = (unit * 0.04f).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy((unit * 0.02f).dp, Alignment.CenterVertically),
            ) {
                BasicText(tile.label, style = TextStyle(color = palette.text, fontSize = (unit * 0.1f).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (unit * 0.005f).sp), maxLines = 1)
                val reading = formatReading(value, null, 1.0, tile.decimals, tile.unit)
                Row(verticalAlignment = Alignment.Bottom) {
                    BasicText(reading.text, style = TextStyle(color = tone.takeIf { it != base } ?: palette.text, fontSize = (unit * 0.3f).sp, fontWeight = FontWeight.Light), maxLines = 1)
                    if (value != null) BasicText(
                        reading.unit, style = TextStyle(color = palette.text.copy(alpha = 0.8f), fontSize = (unit * 0.11f).sp),
                        modifier = Modifier.padding(start = (unit * 0.015f).dp, bottom = (unit * 0.04f).dp),
                    )
                }
                for (line in tile.rows) CompactLine(line, values, palette, unit)
                if (ring) IconGlyph(tile.icon, palette.text, Modifier.padding(top = (unit * 0.02f).dp).size((unit * 0.13f).dp))
                else MemoryStick(fraction, tone, palette, Modifier.fillMaxWidth(0.9f).height((unit * 0.2f).dp))
            }
        }
        StatPill(tile.stats, values, palette, Modifier.fillMaxWidth())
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
        BasicText(joinUnit(text), style = TextStyle(color = tone, fontSize = size, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

private fun joinUnit(text: Formatted): String =
    if (text.unit.isEmpty()) text.text else if (text.unit.startsWith("°") || text.unit.startsWith("%")) text.text + text.unit else "${text.text} ${text.unit}"

/** Two labelled readings in a rounded strip, such as `Clock 5.2 GHz | Power 68 W`. */
@Composable
private fun StatPill(stats: List<Stat>, values: Values?, palette: Palette, modifier: Modifier) {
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
                    BasicText(stat.label, style = TextStyle(color = palette.muted, fontSize = size.sp), maxLines = 1)
                    BasicText(joinUnit(stat.text(values)), style = TextStyle(color = palette.text, fontSize = size.sp, fontWeight = FontWeight.Bold), maxLines = 1)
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
            drawLine(if (on) tone else palette.muted.copy(alpha = 0.35f), from, to, outer * 0.022f, StrokeCap.Round)
        }
    }
}

/** A memory module: ten blocks lit by usage over a row of contacts. */
@Composable
private fun MemoryStick(fraction: Float, tone: Color, palette: Palette, modifier: Modifier) {
    Canvas(modifier) {
        val line = size.height * 0.04f
        val body = size.height * 0.82f
        drawRoundRect(palette.text, Offset(line / 2, line / 2), Size(size.width - line, body), CornerRadius(body * 0.08f), Stroke(line))
        val blocks = 10
        val pad = body * 0.14f
        val gap = size.width * 0.012f
        val width = (size.width - pad * 2 - gap * (blocks - 1)) / blocks
        val lit = fraction * blocks
        for (index in 0 until blocks) {
            val share = (lit - index).coerceIn(0f, 1f)
            val color = if (share >= 1f) tone else if (share > 0f) tone.copy(alpha = 0.35f + 0.65f * share) else palette.muted.copy(alpha = 0.3f)
            drawRoundRect(color, Offset(pad + index * (width + gap), pad), Size(width, body - pad * 2), CornerRadius(width * 0.08f))
        }
        val pins = 38
        val pinGap = (size.width - pad) / pins
        for (index in 0 until pins) {
            val x = pad / 2 + index * pinGap
            drawLine(palette.text.copy(alpha = 0.8f), Offset(x, body + line * 2), Offset(x, size.height), line * 0.7f)
        }
    }
}

/** The game's icon and name, then its frame rate, on a plate hanging from the top edge. */
@Composable
private fun FpsBanner(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val fps = state.values?.numbers?.get("fps")
    val icon = rememberGameIcon(state.game)
    val base = parseColor(tile.accent) ?: palette.accent
    BoxWithConstraints(modifier.clip(RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)).background(palette.surface), contentAlignment = Alignment.Center) {
        val size = min(maxHeight.value * 0.52f, maxWidth.value * 0.12f).coerceAtLeast(12f)
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((size * 0.4f).dp)) {
            if (icon != null) Image(icon, null, Modifier.size((size * 1.1f).dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Fit)
            BasicText(
                state.game?.name.orEmpty(), modifier = Modifier.weight(1f, fill = false),
                style = TextStyle(color = palette.muted, fontSize = (size * 0.5f).sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.width(1.dp).height((size * 1.1f).dp).background(palette.border))
            Row(verticalAlignment = Alignment.Bottom) {
                BasicText(format(fps, 0), style = TextStyle(color = palette.text, fontSize = size.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Spacer(Modifier.width((size * 0.2f).dp))
                BasicText("FPS", style = TextStyle(color = base, fontSize = (size * 0.5f).sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = Modifier.padding(bottom = (size * 0.1f).dp))
            }
        }
    }
}
