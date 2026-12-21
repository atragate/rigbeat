package com.rigbeat.panel

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay

@Composable
internal fun DiskDetailScreen(tile: Tile, activity: DiskActivity, palette: Palette, onClose: () -> Unit) {
    LaunchedEffect(tile) {
        delay(90_000)
        onClose()
    }
    val tone = parseColor(tile.accent) ?: palette.accent
    val disks = activity.sample?.items.orEmpty()
    var page by remember { mutableIntStateOf(0) }
    Frame(Modifier.fillMaxSize(), palette) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val columns = (maxWidth / 220f.d()).toInt().coerceIn(1, 4).coerceAtMost(disks.size.coerceAtLeast(1))
            val rows = ((maxHeight - 34f.d()) / 114f.d()).toInt().coerceAtLeast(1)
            val pages = disks.chunked(columns * rows)
            val visiblePage = page.coerceAtMost((pages.size - 1).coerceAtLeast(0))
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7f.d())) {
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2f.d()),
                    horizontalArrangement = Arrangement.spacedBy(7f.d()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconGlyph(tile.icon ?: "disk", tone, Modifier.size(22f.d()))
                    Txt(tile.label, 21f, palette.text, Modifier.weight(1f), weight = FontWeight.Bold)
                    if (pages.size > 1) {
                        DiskPageArrow(previous = true, enabled = visiblePage > 0, palette) { page = visiblePage - 1 }
                        Txt("${visiblePage + 1} / ${pages.size}", 12f, palette.muted)
                        DiskPageArrow(previous = false, enabled = visiblePage < pages.lastIndex, palette) { page = visiblePage + 1 }
                    } else {
                        Txt("Active time · 60s", 12f, palette.muted)
                    }
                }
                val body = Modifier.weight(1f).fillMaxWidth().detailDismissGestures(onClose)
                if (pages.isEmpty()) {
                    Box(body, contentAlignment = Alignment.Center) {
                        val message = if (activity.sample == null) "Waiting for disk readings" else "No physical disks reporting data"
                        Txt(message, 15f, palette.muted)
                    }
                } else {
                    Column(body, verticalArrangement = Arrangement.spacedBy(7f.d())) {
                        for (group in pages[visiblePage].chunked(columns)) {
                            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7f.d())) {
                                for (disk in group) {
                                    PhysicalDiskCard(disk, activity.points[disk.id].orEmpty(), tone, palette, Modifier.weight(1f).fillMaxHeight())
                                }
                                repeat(columns - group.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiskPageArrow(previous: Boolean, enabled: Boolean, palette: Palette, onClick: () -> Unit) {
    val label = if (previous) "Previous disks" else "Next disks"
    Box(
        Modifier.size(30f.d()).clip(RoundedCornerShape(5f.d())).background(palette.background)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val color = if (enabled) palette.text else palette.muted.copy(alpha = 0.45f)
        IconGlyph("back", color, Modifier.size(14f.d()).rotate(if (previous) 0f else 180f))
    }
}

@Composable
private fun PhysicalDiskCard(disk: DiskReading, points: List<Float>, tone: Color, palette: Palette, modifier: Modifier) {
    val shape = RoundedCornerShape(8f.d())
    Box(modifier.clip(shape).background(palette.background)) {
        DiskActivityBars(points, tone, Modifier.matchParentSize())
        Column(
            Modifier.fillMaxSize().padding(horizontal = 11f.d(), vertical = 7f.d()),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Txt(disk.name, 16f, palette.text, weight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(6f.d()), verticalAlignment = Alignment.Bottom) {
                Txt(disk.active?.let { "${format(it, 0)}%" } ?: "—", 32f, tone, weight = FontWeight.Bold)
                Txt("Active time", 12f, palette.muted, Modifier.padding(bottom = 4f.d()))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6f.d())) {
                DiskRate("Read", "down", disk.read, palette, Modifier.weight(1f))
                DiskRate("Write", "up", disk.write, palette, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DiskRate(label: String, icon: String, reading: Double?, palette: Palette, modifier: Modifier) {
    val value = reading?.let(::formatBytesRate)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2f.d())) {
        Row(horizontalArrangement = Arrangement.spacedBy(4f.d()), verticalAlignment = Alignment.CenterVertically) {
            IconGlyph(icon, palette.muted, Modifier.size(12f.d()))
            Txt(label, 11f, palette.muted)
        }
        Txt(value?.let { "${it.text} ${it.unit}" } ?: "—", 14f, palette.text, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun DiskActivityBars(points: List<Float>, tone: Color, modifier: Modifier) {
    Canvas(modifier) {
        val historySize = PanelLink.HISTORY_SIZE
        val pitch = size.width / historySize
        val brush = Brush.horizontalGradient(listOf(tone.copy(alpha = 0.05f), tone.copy(alpha = 0.28f)))
        for (tick in 1..3) {
            val top = size.height * tick / 4f
            drawLine(tone.copy(alpha = 0.07f), Offset(0f, top), Offset(size.width, top))
        }
        points.forEachIndexed { index, activity ->
            if (activity.isFinite() && activity > 0f) {
                val height = size.height * activity.coerceAtMost(100f) / 100f
                val left = (historySize - points.size + index) * pitch
                drawRoundRect(
                    brush, Offset(left, size.height - height), Size(pitch * 0.78f, height),
                    CornerRadius(pitch * 0.19f),
                )
            }
        }
    }
}
