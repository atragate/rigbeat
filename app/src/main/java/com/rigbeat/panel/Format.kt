package com.rigbeat.panel

import java.util.Locale

/** A reading split into its number and unit, so the unit can be drawn smaller. */
data class Formatted(val text: String, val unit: String)

private const val DASH = "—"

private fun number(value: Double, decimals: Int): String =
    String.format(Locale.US, "%.${decimals.coerceIn(0, 3)}f", value)

/** Three significant digits: 2.18, 21.8, 218. */
internal fun significant(value: Double): String = when {
    value < 10 -> number(value, 2)
    value < 100 -> number(value, 1)
    else -> number(value, 0)
}

/** Bytes per second, in steps of 1000: `B/s`, `KB/s`, `MB/s`, `GB/s`. */
internal fun formatBytesRate(bytesPerSecond: Double): Formatted {
    val units = listOf("B/s", "KB/s", "MB/s", "GB/s", "TB/s")
    var value = bytesPerSecond.coerceAtLeast(0.0)
    var index = 0
    while (value >= 1000 && index < units.lastIndex) {
        value /= 1000
        index++
    }
    return Formatted(if (index == 0) number(value, 0) else significant(value), units[index])
}

/** Bits per second, in steps of 1000: `b/s`, `Kb/s`, `Mb/s`, `Gb/s`. */
internal fun formatBitsRate(bitsPerSecond: Double): Formatted {
    val units = listOf("b/s", "Kb/s", "Mb/s", "Gb/s", "Tb/s")
    var value = bitsPerSecond.coerceAtLeast(0.0)
    var index = 0
    while (value >= 1000 && index < units.lastIndex) {
        value /= 1000
        index++
    }
    return Formatted(if (index == 0) number(value, 0) else significant(value), units[index])
}

/** `12d 04h 37m`, `4h 37m 12s` or `37m 12s`. */
internal fun formatDuration(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toLong()
    val days = total / 86_400
    val hours = total % 86_400 / 3_600
    val minutes = total % 3_600 / 60
    val secs = total % 60
    return when {
        days > 0 -> String.format(Locale.US, "%dd %02dh %02dm", days, hours, minutes)
        hours > 0 -> String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, secs)
        else -> String.format(Locale.US, "%dm %02ds", minutes, secs)
    }
}

/** Formats [value] the way [format], [scale], [decimals] and [unit] ask for. Null draws as a dash. */
internal fun formatReading(value: Double?, format: String?, scale: Double, decimals: Int, unit: String): Formatted {
    if (value == null || value.isNaN()) return Formatted(DASH, "")
    return when (format) {
        "bytes-rate" -> formatBytesRate(value)
        "bits-rate" -> formatBitsRate(value)
        "duration" -> Formatted(formatDuration(value), "")
        "bytes" -> formatBytes(value)
        "datetime" -> Formatted(java.text.SimpleDateFormat("MMM d, HH:mm", Locale.US).format(java.util.Date(value.toLong())), "")
        else -> Formatted(number(value * scale, decimals), unit)
    }
}

internal fun Stat.read(values: Values?): Double? = values?.numbers?.get(id)

/** `6.8 / 24 GB`, a single reading, or a dash. */
internal fun Stat.text(values: Values?): Formatted {
    val value = read(values)
    if (of != null) {
        val total = values?.numbers?.get(of)
        if (value == null || total == null) return Formatted(DASH, "")
        return Formatted("${number(value * scale, decimals)} / ${number(total * scale, decimals)}", unit)
    }
    return formatReading(value, format, scale, decimals, unit)
}

/** Clock time as `HH:mm:ss` in the phone's time zone. */
internal fun clockText(millis: Long): String {
    val calendar = java.util.Calendar.getInstance().apply { timeInMillis = millis }
    return String.format(
        Locale.US, "%02d:%02d:%02d",
        calendar.get(java.util.Calendar.HOUR_OF_DAY), calendar.get(java.util.Calendar.MINUTE), calendar.get(java.util.Calendar.SECOND),
    )
}

/** A size in bytes with 1000 steps: 812 B, 21.8 MB, 1.42 TB. */
internal fun formatBytes(bytes: Double): Formatted {
    val units = listOf("B", "KB", "MB", "GB", "TB", "PB")
    var value = bytes.coerceAtLeast(0.0)
    var index = 0
    while (value >= 1000 && index < units.lastIndex) {
        value /= 1000
        index++
    }
    return Formatted(if (index == 0) number(value, 0) else significant(value), units[index])
}
