package com.rigbeat.panel

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** Opens the full-screen detail of a tile. Provided by the dashboard. */
internal val LocalOpen = compositionLocalOf<(Tile) -> Unit> { {} }

/** A double tap opens the tile's detail view, so a stray touch does nothing. */
@Composable
internal fun Modifier.tappable(tile: Tile): Modifier {
    val open = LocalOpen.current
    return onDoubleTap("Open ${tile.label} details") { open(tile) }
}

/**
 * Runs [action] on a double tap and ignores single taps. Accessibility services get a plain click action, so
 * TalkBack users are not asked to double tap twice.
 */
internal fun Modifier.onDoubleTap(label: String, action: () -> Unit): Modifier = composed {
    val current by rememberUpdatedState(action)
    this
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { current() }) }
        .semantics(mergeDescendants = false) {
            role = Role.Button
            onClick(label) { current(); true }
        }
}

// ---- Faded chart behind a card -----------------------------------------------------------------

/**
 * The 60 second chart as a soft backdrop that fills the whole card and fades out to the left. The scale
 * zooms in on low readings so a quiet CPU still shows movement.
 */
@Composable
internal fun BackdropChart(points: List<Float>, tile: Tile, tone: Color, palette: Palette, modifier: Modifier) {
    val peak = points.filter { !it.isNaN() }.maxOrNull()?.toDouble() ?: 0.0
    val high = max(tile.max * 0.25, peak * 1.35).coerceAtMost(tile.max).coerceAtLeast(tile.min + 1.0)
    AreaChart(
        points, tile.min, high, tone, palette,
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; alpha = 0.26f }
            .drawWithContent {
                drawContent()
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, size.width * 0.8f), blendMode = BlendMode.DstIn)
            },
        grid = false,
    )
}

// ---- Top applications ----------------------------------------------------------------------------

/** The busiest apps as small icons, the busiest in the middle and a little larger. */
@Composable
internal fun AppsStrip(apps: List<AppItem>, palette: Palette, modifier: Modifier, onOpen: () -> Unit) {
    val slots = when (apps.size) {
        0 -> emptyList()
        1 -> listOf(apps[0])
        2 -> listOf(apps[1], apps[0])
        else -> listOf(apps[1], apps[0], apps[2])
    }
    Row(
        modifier.onDoubleTap("Open app details", onOpen),
        horizontalArrangement = Arrangement.spacedBy(7f.d(), Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (app in slots) AppIcon(app, if (app === apps[0]) 40f else 27f, palette, app === apps[0])
    }
}

@Composable
internal fun AppsDetailScreen(apps: List<AppItem>, palette: Palette, onClose: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(90_000)
        onClose()
    }
    Frame(Modifier.fillMaxSize().detailDismissGestures(onClose), palette) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8f.d())) {
            Txt("Top apps", 22f, palette.text, weight = FontWeight.Bold)
            if (apps.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Txt("No apps reported", 15f, palette.muted)
                }
            } else {
                AppRanking(apps, palette, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun AppRanking(apps: List<AppItem>, palette: Palette, modifier: Modifier) {
    BoxWithConstraints(modifier) {
        val gap = minOf(5f.d(), 6.dp)
        val columns = ((maxWidth + gap) / (260.dp + gap)).toInt().coerceAtLeast(1)
        val wide = columns > 1
        val leaderWidth = maxWidth * (if (wide) 0.38f else 0.43f)
        val beside = apps.drop(1).take(2)
        val pending = apps.size - beside.size - 1
        val spacious = pending <= columns * 2
        val preferredHeight = if (wide) 104f else 153f
        val leaderHeight = minOf((preferredHeight * if (spacious) 1.5f else 1f).d(), maxHeight * if (spacious) 0.58f else 0.42f)
        val listHeight = (maxHeight - leaderHeight - gap).coerceAtLeast(0.dp)
        val minRowHeight = maxOf(33.dp, 30f.d())
        val rowsThatFit = ((listHeight + gap) / (minRowHeight + gap)).toInt()
        val below = apps.drop(1 + beside.size).take(rowsThatFit * columns).withIndex().toList()
        val rowCount = ((below.size + columns - 1) / columns).coerceAtLeast(1)
        val rowHeight = minOf(72f.d(), ((listHeight + gap) / rowCount - gap - 0.5.dp).coerceAtLeast(0.dp))
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth().height(leaderHeight), horizontalArrangement = Arrangement.spacedBy(gap)) {
                LeadingAppCard(apps.first(), palette, stackedMetrics = !wide, Modifier.width(leaderWidth).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gap)) {
                    for ((index, app) in beside.withIndex()) {
                        AppRankRow(index + 2, app, palette, Modifier.weight(1f), compact = !wide)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (group in below.chunked(rowCount)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                        for ((index, app) in group) AppRankRow(index + beside.size + 2, app, palette, Modifier.height(rowHeight))
                    }
                }
            }
        }
    }
}

@Composable
private fun LeadingAppCard(app: AppItem, palette: Palette, stackedMetrics: Boolean, modifier: Modifier) {
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(9f.d()))
            .background(lerp(palette.surface, palette.accent, 0.08f))
            .padding(horizontal = 9f.d(), vertical = 6f.d()),
    ) {
        val cardHeight = maxHeight.value / LocalScale.current
        val iconSize = (cardHeight * 0.31f).coerceIn(24f, 48f)
        val metricSize = (cardHeight * if (stackedMetrics) 0.14f else 0.24f).coerceIn(14f, 31f)
        val nameSize = (cardHeight * if (stackedMetrics) 0.16f else 0.25f).coerceIn(17f, 28f)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3f.d())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, iconSize, palette, top = false)
                Spacer(Modifier.weight(1f))
                Txt("#1", 13f, palette.accent, weight = FontWeight.Bold, mono = true)
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                AppName(app.name, nameSize, palette)
            }
            AppMetrics(app, palette, size = metricSize, stacked = stackedMetrics, featured = true)
        }
    }
}

@Composable
private fun AppRankRow(rank: Int, app: AppItem, palette: Palette, modifier: Modifier, compact: Boolean = false) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(5f.d())).background(palette.background)
            .padding(horizontal = 7f.d(), vertical = 2f.d()),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            Modifier.weight(1f, fill = false).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5f.d()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Txt(rank.toString(), 12f, palette.muted, Modifier.width(16f.d()), mono = true)
            AppIcon(app, if (compact) 20f else 23f, palette, top = false)
            AppName(app.name, if (compact) 14f else 15f, palette, Modifier.weight(1f))
        }
        val inset = if (compact) 0f else 49f
        Box(Modifier.padding(start = inset.d())) {
            AppMetrics(app, palette, size = if (compact) 11f else 12f)
        }
    }
}

@Composable
private fun AppName(name: String, size: Float, palette: Palette, modifier: Modifier = Modifier) {
    BasicText(
        name, modifier,
        style = TextStyle(color = palette.text, fontWeight = FontWeight.SemiBold),
        maxLines = 2,
        autoSize = TextAutoSize.StepBased(8f.s(), size.s(), 0.5f.s()),
    )
}

@Composable
private fun AppMetrics(app: AppItem, palette: Palette, size: Float, stacked: Boolean = false, featured: Boolean = false) {
    val cpu = app.cpu?.let { "${format(it, 1)}%" } ?: "—"
    val ram = app.memoryBytes?.let { formatBytes(it.toDouble()) }?.let { "${it.text} ${it.unit}" } ?: "—"
    val processes = app.processCount?.toString() ?: "—"
    val metrics: @Composable (Modifier) -> Unit = { metricModifier ->
        AppMetric("cpu", "CPU", cpu, palette.accent, palette, size, featured, metricModifier)
        AppMetric("ram", "RAM", ram, palette.text, palette, size, featured, metricModifier)
        AppMetric("taskview", "Processes", processes, palette.text, palette, size, featured, metricModifier)
    }
    if (stacked) {
        Column { metrics(Modifier) }
    } else {
        Row(Modifier.fillMaxWidth().height((size + 5f).d()), horizontalArrangement = Arrangement.spacedBy(3f.d())) {
            metrics(Modifier.weight(1f))
        }
    }
}

@Composable
private fun AppMetric(icon: String, label: String, value: String, color: Color, palette: Palette, size: Float, featured: Boolean, modifier: Modifier) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4f.d()),
    ) {
        val iconSize = if (featured) size * 0.72f else size
        IconGlyph(icon, palette.muted, Modifier.size(iconSize.d()).semantics { contentDescription = label })
        BasicText(
            value,
            style = TextStyle(color = color, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(8f.s(), size.s(), 0.5f.s()),
        )
    }
}

@Composable
internal fun AppIcon(app: AppItem, size: Float, palette: Palette, top: Boolean) {
    val bitmap = remember(app.icon) {
        app.icon?.let { data ->
            runCatching {
                val bytes = Base64.decode(data, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val shape = RoundedCornerShape((size * 0.26f).d())
    Box(
        Modifier.size(size.d()).clip(shape).background(palette.surface).border(1f.d(), if (top) palette.accent.copy(alpha = 0.7f) else palette.border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(bitmap, null, Modifier.fillMaxSize().padding((size * 0.12f).d()), contentScale = ContentScale.Fit)
        } else {
            Txt(app.name.take(1).uppercase().ifEmpty { "?" }, size * 0.5f, if (top) palette.accent else palette.muted, weight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun rememberGameIcon(game: GameMessage?) = remember(game?.icon) {
    game?.icon?.let { data ->
        runCatching {
            val bytes = Base64.decode(data, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
    }
}

internal fun Modifier.detailDismissGestures(onClose: () -> Unit): Modifier = pointerInput(Unit) {
    var lastTap = 0L
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false)
        val began = System.currentTimeMillis()
        var start = 0f
        var closed = false
        var pointers = 1
        var moved = 0f
        while (true) {
            val event = awaitPointerEvent()
            val down = event.changes.filter { it.pressed }
            if (down.isEmpty()) break
            pointers = maxOf(pointers, down.size)
            moved = maxOf(moved, (down[0].position - first.position).getDistance())
            if (down.size >= 2) {
                val distance = (down[0].position - down[1].position).getDistance()
                if (start == 0f) start = distance
                else if (!closed && distance < start * 0.72f) {
                    closed = true
                    onClose()
                }
            }
            event.changes.forEach { it.consume() }
        }
        val now = System.currentTimeMillis()
        if (!closed && pointers == 1 && moved < 48f && now - began < 300) {
            if (now - lastTap < 450) onClose()
            lastTap = now
        }
    }
}

// ---- Full-screen detail --------------------------------------------------------------------------

private data class Series(val label: String, val id: String, val unit: String, val format: String?, val scale: Double, val decimals: Int, val percent: Boolean)

/** Every stat of a tile that has a reading to show, in order. */
private fun Tile.allStats(): List<Stat> = stats + rows + more

private fun Tile.series(): List<Series> = when {
    id == "fps" -> listOf(
        Series("FPS", "fps", "", null, 1.0, 0, false),
        Series("FRAME TIME", "frametime", "ms", null, 1.0, 1, false),
    )
    kind == "io" -> rows.map { Series(it.label, it.id, it.unit, it.format, it.scale, it.decimals, false) }
    id.isNotEmpty() && (chart || history || kind == "meter" || kind == "chart") ->
        listOf(Series(label, id, unit, format, scale, decimals, unit == "%"))
    else -> emptyList()
}

/**
 * The tile at full size: the big reading, its stats, per-part panels (cores, drives, adapter, top apps) and a chart per
 * series with now, average, peak and low for the last minute. A two-finger pinch or a double tap closes it; a single
 * stray touch on a panel never does. It also closes by itself after a while.
 */
@Composable
internal fun DetailScreen(tile: Tile, state: PanelState, palette: Palette, onClose: () -> Unit) {
    LaunchedEffect(tile) {
        delay(90_000)
        onClose()
    }
    val values = state.values
    val base = parseColor(tile.accent) ?: palette.accent
    val load = values?.numbers?.get(tile.id)
    val tone = toneFor(load, tile.warn, tile.critical, base, palette)
    val series = remember(tile) { tile.series() }
    val stats = remember(tile) { tile.allStats() }
    val primary = remember(tile) { tile.parts.firstOrNull { it.type == "bars" || it.type == "meters" } }
    val secondary = remember(tile) { tile.parts.filter { it !== primary } }

    val gameScreen = state.game != null && (tile.id == "fps" || tile.label.equals("FRAME PACING", ignoreCase = true))
    val gameIcon = if (gameScreen) rememberGameIcon(state.game) else null

    Frame(
        Modifier.fillMaxSize().detailDismissGestures(onClose),
        palette, edge = base.copy(alpha = 0.55f),
    ) {
        if (gameScreen) GameBackdrop(gameIcon, base, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6f.d())) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                if (gameIcon != null) {
                    Image(gameIcon, null, Modifier.size(28f.d()).clip(RoundedCornerShape(7f.d())), contentScale = ContentScale.Fit)
                } else IconGlyph(tile.icon, base, Modifier.size(24f.d()))
                Txt(tile.label, 21f, palette.text, weight = FontWeight.Bold, spacing = 0.6f)
                val caption = tile.caption?.let { values?.strings?.get(it) } ?: state.game?.name.takeIf { gameScreen }
                if (!caption.isNullOrBlank()) Txt(caption, 14f, palette.muted, Modifier.weight(1f)) else Box(Modifier.weight(1f))
                Txt("PINCH OR DOUBLE TAP TO GO BACK", 10.5f, palette.muted, spacing = 0.8f)
            }
            val cpuGrid = primary?.type == "bars"
            val shownSeries = if (cpuGrid) emptyList() else series
            val lower = shownSeries.isNotEmpty() || secondary.isNotEmpty()
            Row(Modifier.weight(if (!lower) 1f else if (cpuGrid) 1.9f else 1.15f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                when (tile.kind) {
                    "card" -> Ring(load, tile, tone, palette, Modifier.fillMaxHeight().aspectRatio(1f))
                    "meter", "text" -> {
                        val reading = if (tile.kind == "meter") formatReading(load, tile.format, tile.scale, tile.decimals, tile.unit)
                        else Formatted(
                            values?.numbers?.get(tile.id)?.let { formatReading(it, tile.format, tile.scale, tile.decimals, tile.unit).text } ?: values?.strings?.get(tile.id) ?: "—",
                            "",
                        )
                        Column(Modifier.fillMaxHeight().width(190f.d()), verticalArrangement = Arrangement.Center) {
                            BasicText(
                                "${reading.text}${if (load != null || tile.kind == "text") reading.unit else ""}",
                                style = TextStyle(color = tone, fontSize = 46f.s(), fontWeight = FontWeight.Bold), maxLines = 1,
                            )
                        }
                    }
                }
                if (stats.isNotEmpty()) {
                    val columns = if (primary == null && stats.size > 5) 2 else 1
                    val perColumn = ceil(stats.size / columns.toDouble()).toInt().coerceAtLeast(1)
                    for (group in stats.chunked(perColumn)) {
                        Column(if (columns == 1 && primary == null) Modifier.width(330f.d()).fillMaxHeight() else Modifier.weight(if (primary == null) 1f else 0.9f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                            for (stat in group) StatRow(stat, values, palette)
                        }
                    }
                }
                primary?.let { PartPanel(it, tile, state, base, palette, Modifier.weight(if (it.type == "bars") 2.4f else 1.7f).fillMaxHeight()) }
            }
            if (lower) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                    for (item in shownSeries) ChartPanel(item, tile, state, base, tone, palette, Modifier.weight(1.5f).fillMaxHeight())
                    for (part in secondary.take(3)) PartPanel(part, tile, state, base, palette, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

/** A framed panel with a small title, shared by every part and chart of the detail view. */
@Composable
private fun Panel(title: String, palette: Palette, modifier: Modifier, trailing: String? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(7f.d())).background(palette.background.copy(alpha = 0.55f)).padding(horizontal = 8f.d(), vertical = 5f.d()),
        verticalArrangement = Arrangement.spacedBy(4f.d()),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt(title.uppercase(), 10.5f, palette.muted, Modifier.weight(1f), spacing = 0.6f)
            if (trailing != null) Txt(trailing, 10.5f, palette.muted)
        }
        content()
    }
}

@Composable
private fun PartPanel(part: Part, tile: Tile, state: PanelState, base: Color, palette: Palette, modifier: Modifier) {
    val values = state.values
    when (part.type) {
        "bars" -> {
            val loads = List(part.count.coerceIn(0, 64)) { values?.numbers?.get("${part.prefix}$it") }
            val average = loads.filterNotNull().takeIf { it.isNotEmpty() }?.average()
            val load = values?.numbers?.get(tile.id)
            Panel("CPU " + part.label.ifBlank { "CORES" } + " · ${loads.size}", palette, modifier, trailing = average?.let { "AVG ${"%.0f".format(it)}%" }) {
                CoreEqualizer(loads, tile, state, toneFor(load, tile.warn, tile.critical, base, palette), base, palette, Modifier.weight(1f).fillMaxWidth())
            }
        }
        "meters" -> Panel(part.label, palette, modifier) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.SpaceEvenly) {
                for (item in part.items) {
                    val used = item.read(values)
                    val total = item.of?.let { values?.numbers?.get(it) }
                    val fraction = if (used != null && total != null && total > 0) (used / total).toFloat().coerceIn(0f, 1f) else 0f
                    val color = if (fraction > 0.92f) palette.critical else if (fraction > 0.8f) palette.warn else base
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                        Txt(item.label, 11.5f, palette.muted, Modifier.width(44f.d()))
                        SegmentedBar(fraction, color, palette, Modifier.weight(1f).height(11f.d()))
                        val text = item.text(values)
                        Txt("${text.text} ${text.unit}".trim(), 11.5f, palette.text, Modifier.width(104f.d()), weight = FontWeight.Bold, align = androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
            }
        }
        "apps" -> Panel(part.label, palette, modifier) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.SpaceEvenly) {
                if (state.apps.isEmpty()) Txt("Nothing busy right now", 12f, palette.muted)
                for (app in state.apps.take(5)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7f.d())) {
                        AppIcon(app, 20f, palette, false)
                        Txt(app.name, 12.5f, palette.text, Modifier.weight(1f))
                        Txt(app.cpu?.let { "${format(it, 1)}%" } ?: "—", 12.5f, base, weight = FontWeight.Bold)
                    }
                }
            }
        }
        else -> Panel(part.label, palette, modifier) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.SpaceEvenly) {
                var shown = 0
                for (item in part.items) {
                    val text = values?.strings?.get(item.id)?.takeIf { it.isNotBlank() } ?: continue
                    shown++
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8f.d())) {
                        Txt(item.label, 10.5f, palette.muted, Modifier.width(62f.d()), spacing = 0.3f)
                        Txt(text, 12f, palette.text, Modifier.weight(1f))
                    }
                }
                if (shown == 0) Txt("Not available", 12f, palette.muted)
            }
        }
    }
}

/**
 * Every CPU as an equaliser bar: taller and warmer the busier it is, its load in percent above and its number below.
 * A strip of facts (busiest, idle) sits on top, and the overall 60 second CPU graph fills the panel behind, faded.
 */
@Composable
private fun CoreEqualizer(loads: List<Double?>, tile: Tile, state: PanelState, tone: Color, base: Color, palette: Palette, modifier: Modifier) {
    if (loads.isEmpty()) {
        Txt("Per-core load is not available", 12f, palette.muted, modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    val numberSize = (if (loads.size > 32) 6.5f else if (loads.size > 24) 7.5f else 9.5f).s()
    val indexSize = numberSize * 0.85f
    val known = loads.withIndex().filter { it.value != null }
    val busiest = known.maxByOrNull { it.value!! }
    val idle = known.count { it.value!! < 3.0 }
    Box(modifier) {
        BackdropChart(state.history[tile.id].orEmpty(), tile, tone, palette, Modifier.matchParentSize())
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(5f.d())) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16f.d()), verticalAlignment = Alignment.CenterVertically) {
                if (busiest != null) Fact("BUSIEST", "CPU ${busiest.index} · ${"%.0f".format(busiest.value)}%", loadColor(busiest.value!!, base, palette), palette)
                Fact("IDLE", "$idle of ${loads.size}", palette.text, palette)
            }
            Canvas(Modifier.weight(1f).fillMaxWidth()) {
                val count = loads.size
                val gap = size.width * 0.014f
                val width = (size.width - gap * (count - 1)) / count
                val numberPx = numberSize.toPx()
                val indexPx = indexSize.toPx()
                val top = numberPx * 1.7f
                val bottom = indexPx * 1.8f
                val height = size.height - top - bottom
                for (index in 0 until count) {
                    val x = index * (width + gap)
                    val radius = CornerRadius(width / 2f)
                    drawRoundRect(palette.border.copy(alpha = 0.5f), Offset(x, top), Size(width, height), radius)
                    val load = loads[index]
                    val color = if (load == null) palette.muted else loadColor(load, base, palette)
                    if (load != null && load > 0.5) {
                        val barHeight = (height * (load / 100.0).toFloat().coerceIn(0f, 1f)).coerceAtLeast(width)
                        val barTop = top + height - barHeight
                        drawRoundRect(
                            Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f)), barTop, top + height),
                            Offset(x, barTop), Size(width, barHeight), radius,
                        )
                    }
                    val number = measurer.measure(load?.let { "%.0f".format(it) } ?: "—", TextStyle(fontSize = numberSize, fontWeight = FontWeight.SemiBold, color = if (load != null && load >= 65) color else palette.text))
                    drawText(number, topLeft = Offset(x + (width - number.size.width) / 2f, 0f))
                    val label = measurer.measure(index.toString(), TextStyle(fontSize = indexSize, color = palette.muted))
                    drawText(label, topLeft = Offset(x + (width - label.size.width) / 2f, top + height + indexPx * 0.4f))
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String, color: Color, palette: Palette) {
    Row(horizontalArrangement = Arrangement.spacedBy(5f.d()), verticalAlignment = Alignment.Bottom) {
        Txt(label, 9.5f, palette.muted, spacing = 0.6f)
        Txt(value, 12.5f, color, weight = FontWeight.Bold)
    }
}

/** Green when quiet, shading to amber and red as a core gets busy. */
private fun loadColor(load: Double, base: Color, palette: Palette): Color = when {
    load < 65 -> base
    load < 90 -> androidx.compose.ui.graphics.lerp(base, palette.warn, ((load - 65) / 25).toFloat())
    else -> androidx.compose.ui.graphics.lerp(palette.warn, palette.critical, ((load - 90) / 10).toFloat().coerceIn(0f, 1f))
}

@Composable
private fun ChartPanel(series: Series, tile: Tile, state: PanelState, base: Color, tone: Color, palette: Palette, modifier: Modifier) {
    val points = state.history[series.id].orEmpty()
    val finite = points.filter { !it.isNaN() }.map { it.toDouble() }
    fun text(value: Double?) = formatReading(value, series.format, series.scale, series.decimals, series.unit).let { "${it.text} ${it.unit}".trim() }
    Panel(series.label + " · 60s", palette, modifier, trailing = null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10f.d())) {
            Txt("NOW ${text(finite.lastOrNull())}", 11f, tone, weight = FontWeight.Bold)
            Txt("AVG ${text(finite.takeIf { it.isNotEmpty() }?.average())}", 11f, palette.text)
            Txt("PEAK ${text(finite.maxOrNull())}", 11f, palette.text)
            Txt("LOW ${text(finite.minOrNull())}", 11f, palette.text)
        }
        AreaChart(
            points, tile.min, tile.max, if (series.percent) tone else base, palette, Modifier.weight(1f).fillMaxWidth(),
            autoscale = !series.percent,
        )
    }
}

/** The game's icon, large, faded and to the right, over a soft glow of the accent colour. */
@Composable
private fun GameBackdrop(icon: androidx.compose.ui.graphics.ImageBitmap?, accent: Color, modifier: Modifier) {
    Box(modifier) {
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.10f)), 0f, Float.POSITIVE_INFINITY),
            ),
        )
        if (icon != null) {
            Image(
                icon, null,
                Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.95f).aspectRatio(1f).padding(end = 6f.d())
                    .graphicsLayer { alpha = 0.16f; scaleX = 1.15f; scaleY = 1.15f },
                contentScale = ContentScale.Fit,
            )
        }
    }
}
