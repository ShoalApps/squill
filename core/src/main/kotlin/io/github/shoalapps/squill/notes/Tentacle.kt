package io.github.shoalapps.squill.notes

import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** The shape of a link in the graph, and where a cutter crosses it. Points are x and y in turn, from one note to the other. */
object Tentacle {
    const val STEPS = 20

    /** Fills [into], which holds (STEPS + 1) * 2 numbers, with a wavy line. [wave] is how far it may stray, and [phase] where in its sway it is. */
    fun trace(ax: Float, ay: Float, bx: Float, by: Float, phase: Float, wave: Float, into: FloatArray = FloatArray((STEPS + 1) * 2)): FloatArray {
        val dx = bx - ax
        val dy = by - ay
        val length = hypot(dx, dy).coerceAtLeast(1f)
        val sway = min(length * .09f, wave)
        for (i in 0..STEPS) {
            val t = i / STEPS.toFloat()
            val off = sin(PI.toFloat() * t) * sway * sin(t * 2.5f * PI.toFloat() + phase)
            into[i * 2] = ax + dx * t - dy / length * off
            into[i * 2 + 1] = ay + dy * t + dx / length * off
        }
        return into
    }

    /** How thick it is at [t], from 0 at one note to 1 at the other: thick at both, and thin where the two arms meet. */
    fun thickness(t: Float, thick: Float, thin: Float): Float = thin + (thick - thin) * kotlin.math.abs(2f * t - 1f).pow(1.4f)

    /** Where a cut from p to q goes through it, from 0 to 1, or null if it misses. */
    fun crossing(points: FloatArray, px: Float, py: Float, qx: Float, qy: Float): Float? {
        for (i in 0 until STEPS) {
            val ax = points[i * 2]; val ay = points[i * 2 + 1]
            val rx = points[i * 2 + 2] - ax; val ry = points[i * 2 + 3] - ay
            val sx = qx - px; val sy = qy - py
            val across = rx * sy - ry * sx
            if (across == 0f) continue
            val along = ((px - ax) * sy - (py - ay) * sx) / across
            val cut = ((px - ax) * ry - (py - ay) * rx) / across
            if (along in 0f..1f && cut in 0f..1f) return (i + along) / STEPS
        }
        return null
    }

    /** The nearest place on it to a tap, as how far away that is and where, from 0 to 1. */
    fun nearest(points: FloatArray, x: Float, y: Float): Pair<Float, Float> {
        var best = Float.MAX_VALUE
        var at = 0f
        for (i in 0 until STEPS) {
            val ax = points[i * 2]; val ay = points[i * 2 + 1]
            val rx = points[i * 2 + 2] - ax; val ry = points[i * 2 + 3] - ay
            val t = (((x - ax) * rx + (y - ay) * ry) / (rx * rx + ry * ry).coerceAtLeast(.0001f)).coerceIn(0f, 1f)
            val d = hypot(ax + rx * t - x, ay + ry * t - y)
            if (d < best) { best = d; at = (i + t) / STEPS }
        }
        return best to at
    }
}
