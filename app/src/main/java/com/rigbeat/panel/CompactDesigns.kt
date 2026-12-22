package com.rigbeat.panel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

private fun Modifier.divider(color: Color) = this.width(1.dp).fillMaxHeight().background(color)

/**
 * Rows design: one wide row each for CPU, GPU and RAM on a black page. Icon and label, a huge percentage, a live bar
 * chart of the last readings, the temperature (or memory used) and two small readings on the right.
 */
@Composable
internal fun RowsDesign(panels: List<Tile>, banner: Tile?, state: PanelState, palette: Palette, landscape: Boolean) {
    Column(Modifier.fillMaxSize()) {
        if (banner != null) RowsBanner(state, palette)
        for (tile in panels) {
            Box(Modifier.fillMaxWidth().height(1.dp).bleed(palette.border, left = true, right = true))
            RowsRow(tile, state, palette, landscape, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun RowsBanner(state: PanelState, palette: Palette) {
    val fps = state.values?.numbers?.get("fps")
    val icon = rememberGameIcon(state.game)
    BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp)) {
        val size = maxHeight.value * 0.62f
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (icon != null) Image(icon, null, Modifier.size((size * 0.9f).dp).clip(RoundedCornerShape(6.dp)), contentScale = ContentScale.Fit)
            BasicText(state.game?.name.orEmpty(), Modifier.weight(1f), style = TextStyle(color = palette.muted, fontSize = (size * 0.4f).sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText("${format(fps, 0)} FPS", style = TextStyle(color = palette.text, fontSize = size.sp, fontWeight = FontWeight.Black), maxLines = 1)
        }
    }
}

@Composable
private fun RowsRow(tile: Tile, state: PanelState, palette: Palette, landscape: Boolean, modifier: Modifier) {
    val values = state.values
    val value = values?.numbers?.get(tile.id)
    val base = parseColor(tile.accent) ?: palette.accent
    val tone = toneFor(value, tile.warn, tile.critical, base, palette)
    BoxWithConstraints(modifier) {
        val h = maxHeight.value
        val w = maxWidth.value
        val big = min(h * 0.5f, w * if (landscape) 0.1f else 0.2f)
        val reading = formatReading(value, null, 1.0, tile.decimals, tile.unit)
        Row(Modifier.fillMaxSize().padding(horizontal = (w * 0.025f).dp, vertical = (h * 0.1f).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((w * 0.02f).dp)) {
            Column(Modifier.width((big * 1.25f).dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                IconGlyph(tile.icon, tone, Modifier.size((big * 0.55f).dp))
                BasicText(tile.label, style = TextStyle(color = tone, fontSize = (big * 0.3f).sp, fontWeight = FontWeight.Black), maxLines = 1)
            }
            Box(Modifier.height((big * 0.8f).dp).divider(palette.border))
            BasicText(reading.text + reading.unit, style = TextStyle(color = tone, fontSize = big.sp, fontWeight = FontWeight.Black), maxLines = 1)
            if (landscape) BarChart(state.history[tile.id].orEmpty(), tone, Modifier.weight(1f).fillMaxHeight(0.7f))
            Column(if (landscape) Modifier else Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                val first = tile.rows.firstOrNull()
                if (first != null) BasicText(joinUnit(first.text(values)), style = TextStyle(color = toneFor(first.read(values).takeIf { first.of == null }, first.warn, first.critical, palette.text, palette), fontSize = (big * 0.62f).sp, fontWeight = FontWeight.Black), maxLines = 1)
                tile.rows.getOrNull(1)?.let {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((big * 0.08f).dp)) {
                        if (it.icon != null) IconGlyph(it.icon, palette.muted, Modifier.size((big * 0.24f).dp))
                        BasicText(joinUnit(it.text(values)), style = TextStyle(color = palette.muted, fontSize = (big * 0.26f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    }
                }
            }
            if (landscape) {
                Box(Modifier.height((big * 0.8f).dp).divider(palette.border))
                Column(verticalArrangement = Arrangement.spacedBy((big * 0.12f).dp), horizontalAlignment = Alignment.Start) {
                    for (stat in tile.stats) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((big * 0.12f).dp)) {
                        if (tile.icon == "ram") BasicText(stat.label, style = TextStyle(color = palette.muted, fontSize = (big * 0.24f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        else IconGlyph(stat.icon, palette.muted, Modifier.size((big * 0.3f).dp))
                        BasicText(joinUnit(stat.text(values)), style = TextStyle(color = palette.text, fontSize = (big * 0.4f).sp, fontWeight = FontWeight.Black), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** The recent readings as thin upright bars, the latest at the right. */
@Composable
private fun BarChart(points: List<Float>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val slots = 70
        val pitch = size.width / slots
        val shown = points.takeLast(slots)
        val max = 100f
        shown.forEachIndexed { index, point ->
            val x = (slots - shown.size + index) * pitch
            val bar = (point.coerceIn(0f, max) / max * size.height).coerceAtLeast(size.height * 0.04f)
            drawRect(color, Offset(x, size.height - bar), Size(pitch * 0.62f, bar))
        }
    }
}

/**
 * Bold design: a light page with enormous black numbers, chunky segment bars in the accent, and a big FPS block on the
 * left while a game runs.
 */
@Composable
internal fun BoldDesign(panels: List<Tile>, banner: Tile?, state: PanelState, palette: Palette, landscape: Boolean) {
    val metrics = panels.filter { it.icon != "ram" }
    val memory = panels.firstOrNull { it.icon == "ram" }
    val content: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (landscape) Row(Modifier.weight(2.1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                metrics.forEachIndexed { index, tile ->
                    if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().bleed(palette.border, top = true))
                    BoldMetric(tile, state, palette, Modifier.weight(1f).fillMaxHeight())
                }
            } else for (tile in metrics) BoldMetric(tile, state, palette, Modifier.weight(1f).fillMaxWidth())
            if (memory != null) {
                Box(Modifier.fillMaxWidth().height(1.dp).bleed(palette.border, left = banner == null || !landscape, right = true))
                BoldMemory(memory, state, palette, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
    if (landscape) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (banner != null) BoldFps(state, palette, Modifier.fillMaxHeight().weight(0.32f), landscape = true)
            content(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (banner != null) BoldFps(state, palette, Modifier.fillMaxWidth().height(96.dp), landscape = false)
            content(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun BoldFps(state: PanelState, palette: Palette, modifier: Modifier, landscape: Boolean) {
    val fps = state.values?.numbers?.get("fps")
    val icon = rememberGameIcon(state.game)
    BoxWithConstraints(modifier.bleed(palette.accent, left = true, top = true, right = !landscape, bottom = landscape), contentAlignment = Alignment.Center) {
        val tall = maxHeight > maxWidth
        val size = if (tall) min(maxWidth.value * 0.5f, maxHeight.value * 0.3f) else min(maxHeight.value * 0.55f, maxWidth.value * 0.2f)
        val on = if (palette.accent.luminance() > 0.5f) Color.Black else Color.White
        val stack: @Composable () -> Unit = {
            if (icon != null) Image(icon, null, Modifier.size((size * 0.7f).dp).clip(RectangleShape), contentScale = ContentScale.Fit)
            BasicText(format(fps, 0), style = TextStyle(color = on, fontSize = size.sp, fontWeight = FontWeight.Black), maxLines = 1)
            BasicText("FPS", style = TextStyle(color = on, fontSize = (size * 0.38f).sp, fontWeight = FontWeight.Black), maxLines = 1)
        }
        if (tall) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy((size * 0.12f).dp)) { stack() }
        else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((size * 0.2f).dp)) { stack() }
    }
}

/** A card with the part's illustration and name, its temperature at the right, one big percentage, a segment bar and a single small footer line. */
@Composable
private fun BoldMetric(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val values = state.values
    val value = values?.numbers?.get(tile.id)
    val base = parseColor(tile.accent) ?: palette.accent
    val tone = toneFor(value, tile.warn, tile.critical, base, palette)
    val reading = formatReading(value, null, 1.0, tile.decimals, tile.unit)
    BoxWithConstraints(modifier) {
        val unit = min(maxWidth.value * 0.36f, maxHeight.value * 0.5f)
        Column(Modifier.fillMaxSize().padding((unit * 0.14f).dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((unit * 0.1f).dp)) {
                IconGlyph(tile.icon, tone, Modifier.size((unit * 0.34f).dp))
                BasicText(tile.label, Modifier.weight(1f), style = TextStyle(color = tone, fontSize = (unit * 0.26f).sp, fontWeight = FontWeight.Black), maxLines = 1)
                tile.rows.firstOrNull()?.let {
                    val heat = toneFor(it.read(values).takeIf { _ -> it.of == null }, it.warn, it.critical, palette.text, palette)
                    IconGlyph("temp", heat, Modifier.size((unit * 0.2f).dp))
                    BasicText(joinUnit(it.text(values)), style = TextStyle(color = heat, fontSize = (unit * 0.22f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
            }
            // The percentage at the left and, for the GPU, memory used / total at the right end, just above the bar.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                BasicText(reading.text + reading.unit, style = TextStyle(color = tone, fontSize = (unit * 0.56f).sp, fontWeight = FontWeight.Black), maxLines = 1)
                Box(Modifier.weight(1f))
                tile.rows.getOrNull(1)?.let { BasicText(joinUnit(it.text(values)), Modifier.padding(bottom = (unit * 0.04f).dp), style = TextStyle(color = palette.text, fontSize = (unit * 0.24f).sp, fontWeight = FontWeight.Bold), maxLines = 1) }
            }
            SegmentBar(fraction(tile, value), tone, palette, Modifier.fillMaxWidth().height((unit * 0.1f).dp))
            Row(horizontalArrangement = Arrangement.spacedBy((unit * 0.22f).dp), verticalAlignment = Alignment.CenterVertically) {
                for (stat in tile.stats) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((unit * 0.06f).dp)) {
                    IconGlyph(stat.icon, palette.muted, Modifier.size((unit * 0.2f).dp))
                    BasicText(joinUnit(stat.text(values)), style = TextStyle(color = palette.muted, fontSize = (unit * 0.19f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
            }
        }
    }
}

/** RAM as one slim card: name and percentage, a small module showing the load, and used of total. */
@Composable
private fun BoldMemory(tile: Tile, state: PanelState, palette: Palette, modifier: Modifier) {
    val values = state.values
    val value = values?.numbers?.get(tile.id)
    val base = parseColor(tile.accent) ?: palette.accent
    val tone = toneFor(value, tile.warn, tile.critical, base, palette)
    val reading = formatReading(value, null, 1.0, tile.decimals, tile.unit)
    BoxWithConstraints(modifier) {
        val unit = min(maxHeight.value * 0.5f, maxWidth.value * 0.16f)
        Row(Modifier.fillMaxSize().padding(horizontal = (unit * 0.3f).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy((unit * 0.4f).dp)) {
            IconGlyph(tile.icon, tone, Modifier.size((unit * 0.7f).dp))
            Column {
                BasicText(tile.label, style = TextStyle(color = tone, fontSize = (unit * 0.4f).sp, fontWeight = FontWeight.Black), maxLines = 1)
                BasicText(reading.text + reading.unit, style = TextStyle(color = tone, fontSize = (unit * 0.9f).sp, fontWeight = FontWeight.Black), maxLines = 1)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                MemoryStick(fraction(tile, value), tone, palette, Modifier.fillMaxWidth(0.8f).height((unit * 1.1f).dp))
            }
            Column(verticalArrangement = Arrangement.spacedBy((unit * 0.05f).dp)) {
                tile.rows.firstOrNull()?.let { BasicText(joinUnit(it.text(values)), style = TextStyle(color = palette.text, fontSize = (unit * 0.34f).sp, fontWeight = FontWeight.Black), maxLines = 1) }
                for (stat in tile.stats) Row(horizontalArrangement = Arrangement.spacedBy((unit * 0.1f).dp), verticalAlignment = Alignment.Bottom) {
                    BasicText(stat.label, style = TextStyle(color = palette.muted, fontSize = (unit * 0.2f).sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    BasicText(joinUnit(stat.text(values)), style = TextStyle(color = palette.muted, fontSize = (unit * 0.24f).sp, fontWeight = FontWeight.Black), maxLines = 1)
                }
            }
        }
    }
}

/** Ten chunky blocks, the lit ones in the tone colour and the rest in grey; the block in progress fills from the left. */
@Composable
private fun SegmentBar(fraction: Float, tone: Color, palette: Palette, modifier: Modifier) {
    Canvas(modifier) {
        val blocks = 10
        val gap = size.width * 0.012f
        val blockWidth = (size.width - gap * (blocks - 1)) / blocks
        val off = palette.muted.copy(alpha = 0.3f)
        for (index in 0 until blocks) {
            val x = index * (blockWidth + gap)
            val share = (fraction * blocks - index).coerceIn(0f, 1f)
            drawRoundRect(off, Offset(x, 0f), Size(blockWidth, size.height), CornerRadius.Zero)
            if (share > 0f) drawRoundRect(tone, Offset(x, 0f), Size(blockWidth * share, size.height), CornerRadius.Zero)
        }
    }
}
