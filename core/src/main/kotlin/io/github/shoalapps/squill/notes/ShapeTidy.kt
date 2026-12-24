package io.github.shoalapps.squill.notes

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** How long the pen rests at the end of a stroke to have it tidied. */
const val TIDY_HOLD_MS = 500L

private class Pt(val x: Float, val y: Float)

private fun gap(a: Pt, b: Pt) = hypot(a.x - b.x, a.y - b.y)

/**
 * The clean line, circle, box or other straight-sided shape a hand-drawn stroke was meant to be, or null
 * if it isn't close to any, so handwriting and doodles are left alone. Keeps the tool, colour and size.
 */
fun SketchStroke.tidied(): SketchStroke? {
    if (count < 2) return null
    val raw = (0 until count).map { Pt(x(it), y(it)) }
    if (raw.any { !it.x.isFinite() || !it.y.isFinite() }) return null
    val length = raw.zipWithNext().sumOf { (a, b) -> gap(a, b).toDouble() }.toFloat()
    if (length < 24f) return null
    // Evenly spread, so slow parts and the rest at the end don't count for more.
    val pts = spread(raw, length)
    val chord = gap(pts.first(), pts.last())
    fun clean(s: SketchStroke) = s.copy(tool = tool)
    if (length <= chord * 1.12f && pts.all { offLine(it, pts.first(), pts.last()) <= chord * .06f }) {
        val (a, b) = levelled(pts.first(), pts.last())
        return clean(Sketch.line(a.x, a.y, b.x, b.y, colour, size))
    }
    if (chord > length * .18f) return null
    val l = pts.minOf { it.x }; val r = pts.maxOf { it.x }
    val t = pts.minOf { it.y }; val b = pts.maxOf { it.y }
    val w = r - l; val h = b - t
    if (minOf(w, h) < 12f) return null
    round(pts, l, t, r, b)?.let { (x0, y0, x1, y1) -> return clean(Sketch.ellipse(x0, y0, x1, y1, colour, size)) }
    val corners = corners(pts, hypot(w, h)) ?: return null
    if (corners.size == 4 && corners.indices.all { i -> val a = corners[i]; val c = corners[(i + 1) % 4]; offLevel(a, c) < .26f }) {
        // Each side goes where most of it was drawn, not out to the furthest wobble.
        val xs = corners.map { it.x }.sorted(); val ys = corners.map { it.y }.sorted()
        return clean(Sketch.rectangle((xs[0] + xs[1]) / 2f, (ys[0] + ys[1]) / 2f, (xs[2] + xs[3]) / 2f, (ys[2] + ys[3]) / 2f, colour, size))
    }
    return clean(Sketch.polygon(corners.map { it.x to it.y }, colour, size))
}

private fun spread(raw: List<Pt>, length: Float, n: Int = 96): List<Pt> {
    val out = ArrayList<Pt>(n + 1)
    out += raw.first()
    val step = length / n
    var at = raw.first(); var i = 1; var need = step
    while (i < raw.size && out.size < n) {
        val d = gap(at, raw[i])
        if (d < need) { need -= d; at = raw[i]; i++ } else {
            val f = need / d
            at = Pt(at.x + (raw[i].x - at.x) * f, at.y + (raw[i].y - at.y) * f)
            out += at; need = step
        }
    }
    out += raw.last()
    return out
}

private fun offLine(p: Pt, a: Pt, b: Pt): Float {
    val len = gap(a, b)
    if (len == 0f) return gap(p, a)
    return abs((b.x - a.x) * (a.y - p.y) - (a.x - p.x) * (b.y - a.y)) / len
}

/** How far from flat or upright a side is, in radians. */
private fun offLevel(a: Pt, b: Pt): Float {
    val angle = abs(atan2(b.y - a.y, b.x - a.x))
    return minOf(angle, abs(angle - (PI / 2).toFloat()), abs(angle - PI.toFloat()))
}

/** A line that's nearly flat or upright was meant to be. */
private fun levelled(a: Pt, b: Pt): Pair<Pt, Pt> {
    if (offLevel(a, b) > .07f) return a to b
    return if (abs(b.x - a.x) > abs(b.y - a.y)) { val y = (a.y + b.y) / 2f; Pt(a.x, y) to Pt(b.x, y) } else { val x = (a.x + b.x) / 2f; Pt(x, a.y) to Pt(x, b.y) }
}

/** The box around the circle or oval these points follow, or null. */
private fun round(pts: List<Pt>, l: Float, t: Float, r: Float, b: Float): FloatArray? {
    val cx = (l + r) / 2f; val cy = (t + b) / 2f
    val rx = (r - l) / 2f; val ry = (b - t) / 2f
    val off = pts.map { abs(hypot((it.x - cx) / rx, (it.y - cy) / ry) - 1f) }
    if (off.average() > .09 || off.max() > .26f) return null
    // Going nearly all the way round, not back and forth along part of it.
    val turn = pts.zipWithNext().sumOf { (p, q) ->
        val a = atan2((q.y - cy) / ry, (q.x - cx) / rx) - atan2((p.y - cy) / ry, (p.x - cx) / rx)
        atan2(sin(a), cos(a)).toDouble()
    }
    if (abs(turn) !in 4.7..8.2) return null
    if (maxOf(rx, ry) > minOf(rx, ry) * 1.18f) return floatArrayOf(l, t, r, b)
    val even = (rx + ry) / 2f
    return floatArrayOf(cx - even, cy - even, cx + even, cy + even)
}

/** Three or four corners, if straight sides between them follow the points closely. */
private fun corners(pts: List<Pt>, diagonal: Float): List<Pt>? {
    val cx = pts.map { it.x }.average().toFloat(); val cy = pts.map { it.y }.average().toFloat()
    val middle = Pt(cx, cy)
    // Starting from the furthest point out, which is always a corner, wherever the pen began.
    val from = pts.indices.maxBy { gap(pts[it], middle) }
    val ring = pts.drop(from) + pts.take(from + 1)
    val far = ring.indices.maxBy { gap(ring[it], ring[0]) }
    fun simple(a: Int, b: Int): List<Int> {
        val worst = (a + 1 until b).maxByOrNull { offLine(ring[it], ring[a], ring[b]) } ?: return listOf(a)
        return if (offLine(ring[worst], ring[a], ring[b]) <= diagonal * .055f) listOf(a) else simple(a, worst) + simple(worst, b)
    }
    val found = (simple(0, far) + simple(far, ring.lastIndex)).map { ring[it] }.toMutableList()
    // Where the pen started and stopped can leave two corners side by side, or one part way along a side.
    var i = 0
    while (found.size > 3 && i < found.size) {
        val a = found[(i + found.size - 1) % found.size]; val p = found[i]; val c = found[(i + 1) % found.size]
        if (gap(p, c) < diagonal * .12f || bend(a, p, c) < .45f) { found.removeAt(i); i = 0 } else i++
    }
    if (found.size !in 3..4) return null
    if (found.indices.any { bend(found[(it + found.size - 1) % found.size], found[it], found[(it + 1) % found.size]) !in .45f..2.75f }) return null
    val sides = found.indices.map { found[it] to found[(it + 1) % found.size] }
    if (sides.any { (a, b) -> gap(a, b) < diagonal * .12f }) return null
    return found.takeIf { pts.all { p -> sides.minOf { (a, b) -> offSide(p, a, b) } <= diagonal * .09f } }
}

/** How sharply the path turns at [p], in radians. */
private fun bend(a: Pt, p: Pt, c: Pt): Float {
    val turn = atan2(c.y - p.y, c.x - p.x) - atan2(p.y - a.y, p.x - a.x)
    return abs(atan2(sin(turn), cos(turn)))
}

private fun offSide(p: Pt, a: Pt, b: Pt): Float {
    val dx = b.x - a.x; val dy = b.y - a.y
    val f = (((p.x - a.x) * dx + (p.y - a.y) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
    return hypot(p.x - a.x - dx * f, p.y - a.y - dy * f)
}
