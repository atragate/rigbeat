package com.rigbeat.panel

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Small line icons drawn on a canvas, named by the host: `cpu`, `gpu`, `ram`, `disk`, `net`,
 * `temp`, `layers`, `pulse`, `bolt`, `clock`, `up`, `down`, `terminal`. An unknown name draws nothing.
 */
@Composable
fun IconGlyph(name: String?, color: Color, modifier: Modifier = Modifier) {
    if (name == null) return
    Canvas(modifier) { drawIcon(name, color) }
}

private fun DrawScope.drawIcon(name: String, color: Color) {
    val w = size.width
    val h = size.height
    val stroke = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * w, y * h)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, p(x1, y1), p(x2, y2), stroke.width, StrokeCap.Round)
    fun box(x1: Float, y1: Float, x2: Float, y2: Float, radius: Float = 0.08f) = drawRoundRect(
        color, p(x1, y1), Size((x2 - x1) * w, (y2 - y1) * h), CornerRadius(radius * w), stroke,
    )
    fun poly(vararg points: Pair<Float, Float>, close: Boolean = false) {
        val path = Path()
        points.forEachIndexed { index, (x, y) -> if (index == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h) }
        if (close) path.close()
        drawPath(path, color, style = stroke)
    }

    when (name) {
        "cpu" -> {
            box(0.26f, 0.26f, 0.74f, 0.74f)
            box(0.42f, 0.42f, 0.58f, 0.58f, 0.03f)
            for (t in listOf(0.38f, 0.5f, 0.62f)) {
                line(t, 0.08f, t, 0.26f); line(t, 0.74f, t, 0.92f)
                line(0.08f, t, 0.26f, t); line(0.74f, t, 0.92f, t)
            }
        }
        "gpu" -> {
            box(0.05f, 0.24f, 0.95f, 0.70f)
            drawCircle(color, w * 0.14f, p(0.33f, 0.47f), style = stroke)
            line(0.33f, 0.40f, 0.33f, 0.54f)
            line(0.62f, 0.38f, 0.84f, 0.38f); line(0.62f, 0.56f, 0.84f, 0.56f)
            line(0.14f, 0.82f, 0.86f, 0.82f)
        }
        "ram" -> {
            box(0.04f, 0.28f, 0.96f, 0.68f, 0.05f)
            for (x in listOf(0.22f, 0.40f, 0.58f, 0.76f)) line(x, 0.4f, x, 0.56f)
            for (x in listOf(0.18f, 0.34f, 0.5f, 0.66f, 0.82f)) line(x, 0.68f, x, 0.8f)
        }
        "disk" -> {
            box(0.08f, 0.2f, 0.92f, 0.8f, 0.1f)
            line(0.08f, 0.58f, 0.92f, 0.58f)
            drawCircle(color, w * 0.04f, p(0.74f, 0.69f))
            line(0.2f, 0.69f, 0.44f, 0.69f)
        }
        "net" -> {
            drawCircle(color, w * 0.11f, p(0.5f, 0.17f), style = stroke)
            drawCircle(color, w * 0.11f, p(0.2f, 0.83f), style = stroke)
            drawCircle(color, w * 0.11f, p(0.8f, 0.83f), style = stroke)
            line(0.5f, 0.28f, 0.5f, 0.52f); line(0.2f, 0.52f, 0.8f, 0.52f)
            line(0.2f, 0.52f, 0.2f, 0.72f); line(0.8f, 0.52f, 0.8f, 0.72f)
        }
        "temp" -> {
            drawCircle(color, w * 0.17f, p(0.5f, 0.76f), style = stroke)
            line(0.5f, 0.12f, 0.5f, 0.6f)
            line(0.38f, 0.12f, 0.38f, 0.62f); line(0.62f, 0.12f, 0.62f, 0.62f)
            line(0.38f, 0.12f, 0.62f, 0.12f)
        }
        "layers" -> {
            poly(0.5f to 0.1f, 0.92f to 0.32f, 0.5f to 0.54f, 0.08f to 0.32f, close = true)
            poly(0.08f to 0.5f, 0.5f to 0.72f, 0.92f to 0.5f)
            poly(0.08f to 0.68f, 0.5f to 0.9f, 0.92f to 0.68f)
        }
        "pulse" -> poly(0.04f to 0.55f, 0.28f to 0.55f, 0.42f to 0.2f, 0.58f to 0.85f, 0.72f to 0.55f, 0.96f to 0.55f)
        "bolt" -> poly(0.58f to 0.04f, 0.24f to 0.54f, 0.5f to 0.54f, 0.4f to 0.96f, 0.78f to 0.4f, 0.52f to 0.4f, close = true)
        "clock" -> {
            drawCircle(color, w * 0.4f, p(0.5f, 0.5f), style = stroke)
            line(0.5f, 0.5f, 0.5f, 0.24f); line(0.5f, 0.5f, 0.68f, 0.6f)
        }
        "down" -> {
            line(0.5f, 0.14f, 0.5f, 0.82f); poly(0.24f to 0.58f, 0.5f to 0.84f, 0.76f to 0.58f)
        }
        "up" -> {
            line(0.5f, 0.86f, 0.5f, 0.18f); poly(0.24f to 0.42f, 0.5f to 0.16f, 0.76f to 0.42f)
        }
        "sun" -> {
            drawCircle(color, w * 0.17f, p(0.5f, 0.5f), style = stroke)
            for (k in 0 until 8) {
                val a = k * Math.PI / 4
                val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
                line(0.5f + c * 0.29f, 0.5f + s * 0.29f, 0.5f + c * 0.42f, 0.5f + s * 0.42f)
            }
        }
        "play" -> poly(0.28f to 0.14f, 0.28f to 0.86f, 0.8f to 0.5f, close = true)
        "pause" -> { line(0.34f, 0.18f, 0.34f, 0.82f); line(0.66f, 0.18f, 0.66f, 0.82f) }
        "next" -> { poly(0.2f to 0.2f, 0.2f to 0.8f, 0.64f to 0.5f, close = true); line(0.8f, 0.2f, 0.8f, 0.8f) }
        "prev" -> { poly(0.8f to 0.2f, 0.8f to 0.8f, 0.36f to 0.5f, close = true); line(0.2f, 0.2f, 0.2f, 0.8f) }
        "volume", "volup", "voldown", "mute" -> {
            poly(0.1f to 0.38f, 0.28f to 0.38f, 0.5f to 0.2f, 0.5f to 0.8f, 0.28f to 0.62f, 0.1f to 0.62f, close = true)
            when (name) {
                "mute" -> { line(0.66f, 0.38f, 0.92f, 0.64f); line(0.92f, 0.38f, 0.66f, 0.64f) }
                "voldown" -> line(0.68f, 0.5f, 0.9f, 0.5f)
                else -> {
                    poly(0.66f to 0.38f, 0.76f to 0.5f, 0.66f to 0.62f)
                    if (name == "volup") poly(0.8f to 0.26f, 0.94f to 0.5f, 0.8f to 0.74f)
                }
            }
        }
        "snip" -> {
            drawCircle(color, w * 0.1f, p(0.25f, 0.28f), style = stroke); drawCircle(color, w * 0.1f, p(0.25f, 0.72f), style = stroke)
            line(0.33f, 0.34f, 0.88f, 0.76f); line(0.33f, 0.66f, 0.88f, 0.24f)
        }
        "camera" -> {
            box(0.07f, 0.28f, 0.93f, 0.8f, 0.1f)
            drawCircle(color, w * 0.18f, p(0.5f, 0.54f), style = stroke)
            line(0.34f, 0.28f, 0.4f, 0.16f); line(0.4f, 0.16f, 0.6f, 0.16f); line(0.6f, 0.16f, 0.66f, 0.28f)
        }
        "record" -> { drawCircle(color, w * 0.4f, p(0.5f, 0.5f), style = stroke); drawCircle(color, w * 0.2f, p(0.5f, 0.5f)) }
        "clip" -> {
            box(0.08f, 0.2f, 0.92f, 0.8f, 0.08f)
            poly(0.42f to 0.36f, 0.42f to 0.64f, 0.64f to 0.5f, close = true)
        }
        "gamepad" -> {
            box(0.06f, 0.28f, 0.94f, 0.76f, 0.24f)
            line(0.26f, 0.42f, 0.26f, 0.62f); line(0.16f, 0.52f, 0.36f, 0.52f)
            drawCircle(color, w * 0.04f, p(0.68f, 0.44f)); drawCircle(color, w * 0.04f, p(0.78f, 0.56f))
        }
        "desktop" -> { box(0.08f, 0.16f, 0.92f, 0.68f, 0.06f); line(0.4f, 0.84f, 0.6f, 0.84f); line(0.5f, 0.68f, 0.5f, 0.84f) }
        "taskview" -> { box(0.1f, 0.22f, 0.64f, 0.7f, 0.05f); box(0.38f, 0.38f, 0.92f, 0.84f, 0.05f) }
        "folder" -> poly(0.08f to 0.82f, 0.08f to 0.22f, 0.38f to 0.22f, 0.48f to 0.34f, 0.92f to 0.34f, 0.92f to 0.82f, close = true)
        "calc" -> {
            box(0.2f, 0.08f, 0.8f, 0.92f, 0.08f); line(0.32f, 0.26f, 0.68f, 0.26f)
            for (x in listOf(0.34f, 0.5f, 0.66f)) for (y in listOf(0.46f, 0.62f, 0.78f)) drawCircle(color, w * 0.025f, p(x, y))
        }
        "gear" -> {
            drawCircle(color, w * 0.15f, p(0.5f, 0.5f), style = stroke)
            for (k in 0 until 8) {
                val a = k * Math.PI / 4
                val c = kotlin.math.cos(a).toFloat(); val s = kotlin.math.sin(a).toFloat()
                line(0.5f + c * 0.3f, 0.5f + s * 0.3f, 0.5f + c * 0.42f, 0.5f + s * 0.42f)
            }
            drawCircle(color, w * 0.3f, p(0.5f, 0.5f), style = stroke)
        }
        "lock" -> { box(0.2f, 0.44f, 0.8f, 0.88f, 0.08f); poly(0.32f to 0.44f, 0.32f to 0.3f, 0.4f to 0.14f, 0.6f to 0.14f, 0.68f to 0.3f, 0.68f to 0.44f) }
        "moon" -> poly(0.62f to 0.1f, 0.42f to 0.2f, 0.3f to 0.4f, 0.32f to 0.64f, 0.46f to 0.82f, 0.66f to 0.9f, 0.86f to 0.82f, 0.64f to 0.76f, 0.52f to 0.6f, 0.5f to 0.4f, 0.56f to 0.24f, close = true)
        "restart" -> {
            drawArc(color, -60f, 290f, false, Offset(w * 0.16f, h * 0.16f), Size(w * 0.68f, h * 0.68f), style = stroke)
            poly(0.7f to 0.1f, 0.82f to 0.26f, 0.62f to 0.3f)
        }
        "power" -> {
            drawArc(color, -60f, 300f, false, Offset(w * 0.16f, h * 0.2f), Size(w * 0.68f, h * 0.68f), style = stroke)
            line(0.5f, 0.08f, 0.5f, 0.5f)
        }
        "app" -> { box(0.1f, 0.14f, 0.9f, 0.86f, 0.1f); line(0.1f, 0.34f, 0.9f, 0.34f); drawCircle(color, w * 0.03f, p(0.2f, 0.24f)) }
        "log" -> { for (y in listOf(0.26f, 0.5f, 0.74f)) { drawCircle(color, w * 0.03f, p(0.14f, y)); line(0.26f, y, 0.9f, y) } }
        "back" -> poly(0.62f to 0.16f, 0.3f to 0.5f, 0.62f to 0.84f)
        "check" -> poly(0.2f to 0.52f, 0.42f to 0.74f, 0.82f to 0.28f)
        "terminal" -> {
            poly(0.12f to 0.24f, 0.46f to 0.5f, 0.12f to 0.76f)
            line(0.54f, 0.8f, 0.88f, 0.8f)
        }
    }
}
