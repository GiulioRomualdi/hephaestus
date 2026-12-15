package io.github.giulioromualdi.hephaestus.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.giulioromualdi.hephaestus.data.AxisKind
import io.github.giulioromualdi.hephaestus.data.Point
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

data class ChartLine(val id: String, val label: String, val color: Color, val points: List<Point>)

private class Prepared(val line: ChartLine, val raw: List<Point>, val smooth: List<Point>)

/** Index of the point whose x is closest to [x]; points are sorted by x. */
internal fun nearest(points: List<Point>, x: Double): Point? {
    if (points.isEmpty()) return null
    var lo = 0
    var hi = points.lastIndex
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (points[mid].x < x) lo = mid + 1 else hi = mid
    }
    val after = points[lo]
    val before = points.getOrNull(lo - 1) ?: return after
    return if (abs(before.x - x) <= abs(after.x - x)) before else after
}

/**
 * Zooms the axis range [low, high] by [factor] around [anchor], then shifts it by [shift], keeping
 * it inside [limitLow, limitHigh] and no narrower than [minSpan].
 */
internal fun zoomAxis(
    low: Double,
    high: Double,
    anchor: Double,
    factor: Float,
    shift: Double,
    limitLow: Double,
    limitHigh: Double,
    minSpan: Double,
): Pair<Double, Double> {
    val f = factor.toDouble().takeIf { it.isFinite() && it > 0 } ?: 1.0
    var a = anchor - (anchor - low) / f + shift
    var b = anchor + (high - anchor) / f + shift
    if (b - a >= limitHigh - limitLow) return limitLow to limitHigh
    if (b - a < minSpan) {
        val mid = (a + b) / 2
        a = mid - minSpan / 2
        b = mid + minSpan / 2
    }
    if (a < limitLow) {
        b += limitLow - a
        a = limitLow
    }
    if (b > limitHigh) {
        a -= b - limitHigh
        b = limitHigh
    }
    return a to b
}

/**
 * Multi-run line plot. A tap or a horizontal drag inspects the closest samples, a vertical drag
 * scrolls the page. With [zoomable], two fingers zoom and pan: a horizontal pinch zooms x, a
 * vertical pinch zooms y, a diagonal one both. A double tap resets the zoom.
 */
@Composable
fun LineChart(
    lines: List<ChartLine>,
    kind: AxisKind,
    smoothing: Float,
    logY: Boolean,
    showRaw: Boolean,
    title: String,
    modifier: Modifier = Modifier,
    height: Dp = 180.dp,
    zoomable: Boolean = true,
    legendLimit: Int = 4,
) {
    val prepared =
        remember(lines, smoothing, logY) {
            lines.map { l ->
                val raw = if (logY) l.points.filter { it.value > 0 } else l.points
                Prepared(l, raw, smooth(raw, smoothing))
            }
        }
    val all = prepared.flatMap { it.raw }
    if (all.isEmpty()) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            Muted(if (logY && lines.any { it.points.isNotEmpty() }) "No positive values for a log scale." else "No data")
        }
        return
    }
    val domainLow = all.minOf { it.x }
    val domainHigh = all.maxOf { it.x }
    // Null shows the whole domain; a zoomed range survives refreshes that extend the data.
    var zoomX by remember(kind) { mutableStateOf<Pair<Double, Double>?>(null) }
    val view = zoomX?.let { (a, b) -> a.coerceIn(domainLow, domainHigh) to b.coerceIn(domainLow, domainHigh) }?.takeIf { it.second > it.first } ?: (domainLow to domainHigh)
    // Null follows the data in view; otherwise a zoomed range in plotted (possibly log) units.
    var yView by remember(kind, logY) { mutableStateOf<Pair<Double, Double>?>(null) }
    var hover by remember(kind) { mutableStateOf<Double?>(null) }
    val (xLow, xHigh) = view
    val xSpan = (xHigh - xLow).takeIf { it > 0 } ?: 1.0

    fun ty(v: Double) = if (logY) log10(v) else v
    val inView =
        prepared.flatMap { p ->
            (if (showRaw && smoothing > 0f) p.raw + p.smooth else p.smooth).filter { it.x in xLow..xHigh }
        }
    val yValues = (inView.ifEmpty { all }).map { ty(it.value) }
    fun padded(values: List<Double>): Pair<Double, Double> {
        val lo = values.min()
        val hi = values.max()
        if (hi - lo <= Math.ulp(maxOf(abs(lo), abs(hi))) * 16) {
            val half = maxOf(abs(lo) * 0.01, 0.5)
            return lo - half to hi + half
        }
        val pad = (hi - lo) * 0.06
        return lo - pad to hi + pad
    }
    val autoY = padded(yValues)
    val fullY = remember(prepared, logY) { padded(all.map { ty(it.value) }) }
    val (yLow, yHigh) = yView ?: autoY
    val currentY by rememberUpdatedState(yLow to yHigh)
    val zoomed = zoomX != null || yView != null
    // The gesture loop outlives recompositions; read the latest values through these.
    val currentView by rememberUpdatedState(view)
    val currentFullY by rememberUpdatedState(fullY)
    val currentDomain by rememberUpdatedState(domainLow to domainHigh)
    val yTicks = niceTicks(yLow, yHigh, 4)
    val xTicks = niceTicks(xLow, xHigh, 3)
    val measurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = TextStyle(fontSize = 10.sp, color = labelColor)

    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth()
                .height(height)
                .semantics {
                    contentDescription =
                        "Chart $title, ${lines.size} runs, x from ${formatX(domainLow, kind)} to ${formatX(domainHigh, kind)}"
                }
                .semantics { stateDescription = if (zoomed) "Zoomed in" else "Full range" }
                .pointerInput(zoomable, kind, logY) {
                    val left = 46.dp.toPx()
                    val right = 8.dp.toPx()
                    val top = 6.dp.toPx()
                    val bottom = 18.dp.toPx()
                    val minFingerSpan = 40.dp.toPx()
                    var lastTap = 0L
                    var lastTapAt = Offset.Zero
                    fun plotWidth() = (size.width - left - right).coerceAtLeast(1f)
                    fun plotHeight() = (size.height - top - bottom).coerceAtLeast(1f)
                    fun xAt(px: Float): Double {
                        val (a, b) = currentView
                        return a + ((px - left) / plotWidth()).coerceIn(0f, 1f) * (b - a)
                    }
                    fun span(points: List<Offset>, axis: (Offset) -> Float) = points.maxOf(axis) - points.minOf(axis)
                    fun centroid(points: List<Offset>) = Offset(points.map { it.x }.average().toFloat(), points.map { it.y }.average().toFloat())
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var moved = 0f
                        var multi = false
                        var scrubbing = false
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed && it.previousPressed }
                            if (zoomable && pressed.size >= 2) {
                                multi = true
                                val before = pressed.map { it.previousPosition }
                                val after = pressed.map { it.position }
                                // The pinch direction decides the axes: spread fingers sideways for x, vertically for y.
                                fun factor(axis: (Offset) -> Float): Float {
                                    val s0 = span(before, axis)
                                    val s1 = span(after, axis)
                                    return if (s0 > minFingerSpan && s1 > minFingerSpan) s1 / s0 else 1f
                                }
                                val zx = factor { it.x }
                                val zy = factor { it.y }
                                val c0 = centroid(before)
                                val c1 = centroid(after)
                                val (a, b) = currentView
                                val (domainLow, domainHigh) = currentDomain
                                val anchorX = a + ((c0.x - left) / plotWidth()).coerceIn(0f, 1f) * (b - a)
                                val shiftX = -(c1.x - c0.x) / plotWidth() * (b - a) / zx
                                val nextX = zoomAxis(a, b, anchorX, zx, shiftX, domainLow, domainHigh, (domainHigh - domainLow) / 1000)
                                zoomX = if (nextX == domainLow to domainHigh) null else nextX
                                if (zy != 1f || yView != null) {
                                    val (ya, yb) = currentY
                                    val anchorY = ya + (1 - ((c0.y - top) / plotHeight()).coerceIn(0f, 1f)) * (yb - ya)
                                    val shiftY = (c1.y - c0.y) / plotHeight() * (yb - ya) / zy
                                    val (fa, fb) = currentFullY
                                    val next = zoomAxis(ya, yb, anchorY, zy, shiftY, fa, fb, (fb - fa) / 1000)
                                    yView = if (next == fa to fb) null else next
                                }
                                event.changes.forEach { it.consume() }
                            } else if (pressed.size == 1 && !multi) {
                                val change = pressed[0]
                                val delta = change.positionChange()
                                moved += abs(delta.x) + abs(delta.y)
                                if (!change.isConsumed && (scrubbing || abs(delta.x) > abs(delta.y) * 1.2f && abs(delta.x) > 0.5f)) {
                                    scrubbing = true
                                    hover = xAt(change.position.x)
                                    change.consume()
                                }
                            }
                        } while (event.changes.any { it.pressed })
                        if (!multi && !scrubbing && moved < viewConfiguration.touchSlop) {
                            val now = down.uptimeMillis
                            if (now - lastTap < viewConfiguration.doubleTapTimeoutMillis && (down.position - lastTapAt).getDistance() < 48.dp.toPx()) {
                                zoomX = null
                                yView = null
                                hover = null
                                lastTap = 0L
                            } else {
                                hover = xAt(down.position.x)
                                lastTap = now
                                lastTapAt = down.position
                            }
                        }
                    }
                }
        ) {
            val left = 46.dp.toPx()
            val right = 8.dp.toPx()
            val top = 6.dp.toPx()
            val bottom = 18.dp.toPx()
            val w = (size.width - left - right).coerceAtLeast(1f)
            val h = (size.height - top - bottom).coerceAtLeast(1f)
            fun px(x: Double) = left + (((x - xLow) / xSpan) * w).toFloat()
            fun py(v: Double) = top + ((1 - (ty(v) - yLow) / (yHigh - yLow)) * h).toFloat()

            for (t in yTicks) {
                val y = top + ((1 - (t - yLow) / (yHigh - yLow)) * h).toFloat()
                drawLine(grid, Offset(left, y), Offset(left + w, y), 1f)
                val label = formatValue(if (logY) 10.0.pow(t) else t)
                val layout = measurer.measure(label, labelStyle, maxLines = 1)
                drawText(layout, topLeft = Offset((left - layout.size.width - 4.dp.toPx()).coerceAtLeast(0f), y - layout.size.height / 2))
            }
            for (t in xTicks) {
                val x = px(t)
                drawLine(grid, Offset(x, top + h), Offset(x, top + h + 3.dp.toPx()), 1f)
                val layout = measurer.measure(formatX(t, kind), labelStyle, maxLines = 1)
                val lx = (x - layout.size.width / 2).coerceIn(left - 10.dp.toPx(), size.width - layout.size.width.toFloat())
                drawText(layout, topLeft = Offset(lx, top + h + 4.dp.toPx()))
            }
            clipRect(left, top, left + w, top + h) {
                fun pathOf(points: List<Point>): Path {
                    val path = Path()
                    var started = false
                    // Draw one neighbour outside the view so lines reach the plot edges.
                    val from = (points.indexOfFirst { it.x >= xLow } - 1).coerceAtLeast(0)
                    val to = points.indexOfLast { it.x <= xHigh }.let { if (it < 0) -1 else (it + 1).coerceAtMost(points.lastIndex) }
                    for (i in from..to) {
                        val p = points[i]
                        if (!started) path.moveTo(px(p.x), py(p.value)) else path.lineTo(px(p.x), py(p.value))
                        started = true
                    }
                    return path
                }
                for (p in prepared) {
                    if (smoothing > 0f && showRaw)
                        drawPath(pathOf(p.raw), p.line.color.copy(alpha = 0.28f), style = Stroke(1.dp.toPx()))
                    drawPath(pathOf(p.smooth), p.line.color, style = Stroke(1.6.dp.toPx(), join = StrokeJoin.Round))
                    if (p.smooth.size == 1) drawCircle(p.line.color, 3.dp.toPx(), Offset(px(p.smooth[0].x), py(p.smooth[0].value)))
                }
                hover?.let { hx ->
                    drawLine(labelColor.copy(alpha = 0.6f), Offset(px(hx), top), Offset(px(hx), top + h), 1.dp.toPx())
                    for (p in prepared) {
                        val near = nearest(p.smooth, hx) ?: continue
                        if (near.x !in xLow..xHigh) continue
                        drawCircle(p.line.color, 3.5.dp.toPx(), Offset(px(near.x), py(near.value)))
                    }
                }
            }
        }
        Legend(prepared, hover, kind, legendLimit, zoomed = zoomed, onClear = { hover = null }, onReset = {
            zoomX = null
            yView = null
        })
    }
}

@Composable
private fun Legend(
    prepared: List<Prepared>,
    hover: Double?,
    kind: AxisKind,
    limit: Int,
    zoomed: Boolean,
    onClear: () -> Unit,
    onReset: () -> Unit,
) {
    val rows =
        prepared.mapNotNull { p ->
            val point =
                if (hover == null) p.smooth.lastOrNull()
                else if (p.smooth.isNotEmpty() && hover in p.smooth.first().x..p.smooth.last().x) nearest(p.smooth, hover)
                else null
            p to point
        }
            .sortedByDescending { it.second?.value ?: Double.NEGATIVE_INFINITY }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Muted(
                if (hover == null) "Latest · drag to inspect"
                else "At ${formatX(hover, kind)}",
                Modifier.weight(1f),
                maxLines = 1,
            )
            if (zoomed) TextButton(onClick = onReset, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Reset zoom") }
            if (hover != null) TextButton(onClick = onClear, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Clear") }
        }
        for ((p, point) in rows.take(limit)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Dot(p.line.color, 8)
                Spacer(Modifier.width(6.dp))
                Text(p.line.label, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (point == null) "—" else formatValue(point.value) + if (kind == AxisKind.STEP) " @ ${point.step}" else " @ ${formatX(point.x, kind)}",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
        if (rows.size > limit) Muted("+${rows.size - limit} more runs")
    }
}
