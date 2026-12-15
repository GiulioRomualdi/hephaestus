package io.github.giulioromualdi.hephaestus.ui

import io.github.giulioromualdi.hephaestus.data.AxisKind
import io.github.giulioromualdi.hephaestus.data.Point
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

/**
 * Debiased exponential moving average (the TensorBoard/W&B "EMA" smoothing). [weight] is in
 * [0, 1); 0 returns the input unchanged.
 */
fun smooth(points: List<Point>, weight: Float): List<Point> {
    if (weight <= 0f || points.size < 2) return points
    val w = weight.toDouble().coerceIn(0.0, 0.999)
    var last = 0.0
    var debias = 0.0
    return points.map { p ->
        last = last * w + (1 - w) * p.value
        debias = debias * w + (1 - w)
        p.copy(value = last / debias)
    }
}

/** Evenly spaced "nice" tick values (1, 2, 2.5, 5 × 10^n) covering [low, high]. */
fun niceTicks(low: Double, high: Double, target: Int = 4): List<Double> {
    if (!low.isFinite() || !high.isFinite()) return emptyList()
    if (low == high) return listOf(low)
    val raw = (high - low) / target.coerceAtLeast(1)
    val magnitude = 10.0.pow(floor(log10(raw)))
    val step = listOf(1.0, 2.0, 2.5, 5.0, 10.0).map { it * magnitude }.minBy { abs(ln(it / raw)) }
    val first = ceil(low / step) * step
    // A span below the precision of the values would never advance past `first`.
    if (!step.isFinite() || step <= 0 || first + step == first) return listOf(low, high).distinct()
    return generateSequence(first) { it + step }
        .takeWhile { it <= high + step * 1e-9 }
        .take(target * 4 + 2)
        .map { if (abs(it) < step * 1e-9) 0.0 else it }
        .toList()
}

/** Compact numbers in the style of W&B tooltips: 1.23k, 4.5M, 0.0123, 1.2e-5. */
fun formatValue(v: Double): String {
    if (!v.isFinite()) return v.toString()
    val a = abs(v)
    return when {
        a == 0.0 -> "0"
        a >= 1e15 || a < 1e-4 -> String.format(Locale.US, "%.3g", v)
        a >= 1e12 -> trim(v / 1e12) + "T"
        a >= 1e9 -> trim(v / 1e9) + "B"
        a >= 1e6 -> trim(v / 1e6) + "M"
        a >= 1e4 -> trim(v / 1e3) + "k"
        // Trailing zeros are only dropped after a decimal point: 5000 stays "5000", not "5".
        else -> String.format(Locale.US, "%.4g", v).let { if ('e' in it || '.' !in it) it else it.trimEnd('0').trimEnd('.') }
    }
}

private fun trim(v: Double) = String.format(Locale.US, "%.3g", v).let { if ('.' in it) it.trimEnd('0').trimEnd('.') else it }

/** Seconds as "45s", "12m 3s", "5h 20m", "3d 4h". */
fun formatDuration(seconds: Double): String {
    if (!seconds.isFinite()) return "—"
    val s = seconds.toLong().coerceAtLeast(0)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m ${s % 60}s"
        s < 86400 -> "${s / 3600}h ${(s % 3600) / 60}m"
        else -> "${s / 86400}d ${(s % 86400) / 3600}h"
    }
}

private val wallFormat = DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.US)

fun formatX(v: Double, kind: AxisKind): String =
    when (kind) {
        AxisKind.RUNTIME -> formatDuration(v)
        AxisKind.TIMESTAMP -> wallFormat.format(Instant.ofEpochMilli((v * 1000).toLong()).atZone(ZoneId.systemDefault()))
        else -> formatValue(v)
    }

fun parseInstant(iso: String): Instant? =
    runCatching { Instant.parse(if (iso.endsWith("Z") || iso.contains('+')) iso else iso + "Z") }.getOrNull()

/** Where relative times measure "now" from; screenshot tests pin it so the images do not age. */
internal var clock: Clock = Clock.systemUTC()

/** "just now", "5 min ago", "3 h ago", "2 d ago", or a date for older times. */
fun relativeTime(iso: String, now: Instant = clock.instant()): String {
    val then = parseInstant(iso) ?: return iso
    val d = Duration.between(then, now)
    return when {
        d.isNegative || d.seconds < 60 -> "just now"
        d.toMinutes() < 60 -> "${d.toMinutes()} min ago"
        d.toHours() < 24 -> "${d.toHours()} h ago"
        d.toDays() < 30 -> "${d.toDays()} d ago"
        else -> DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US).format(then.atZone(ZoneId.systemDefault()))
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) {
        v /= 1024
        i++
    }
    return String.format(Locale.US, if (v >= 100) "%.0f %s" else "%.1f %s", v, units[i])
}

private val ansi = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")

fun stripAnsi(line: String) = ansi.replace(line, "")
