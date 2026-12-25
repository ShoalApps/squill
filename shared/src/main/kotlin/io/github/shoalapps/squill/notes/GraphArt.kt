package io.github.shoalapps.squill.notes

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.hypot

// How the graph looks, on phones and computers alike: both apps build this same file.

/** The colours of the graph, worked out from the app's own. */
class GraphColours(val body: Color, val paper: Color, val unwritten: Color, val cut: Color) {
    val frill = lerp(paper, body, .7f)
    val arm = lerp(paper, body, .5f)
    val sucker = lerp(paper, body, .2f)
}

/** A link being pulled apart: its two halves shrink back to their notes. */
class Severed(val from: String, val to: String, val at: Float, val phase: Float, val since: Long = System.nanoTime()) {
    /** How far along it is, from 0 to 1. */
    fun progress(now: Long = System.nanoTime()) = ((now - since) / 450_000_000f).coerceIn(0f, 1f)
}

/** Draws a link along [points] from [Tentacle.trace], with its suckers when there's room to see them. */
fun DrawScope.tentacle(points: FloatArray, thick: Float, colour: Color, suckers: Color?) {
    arm(points, 0f, 1f, colour) { Tentacle.thickness(it, thick, thick * .4f) }
    if (suckers != null) for (i in SUCKERS) {
        val t = i / Tentacle.STEPS.toFloat()
        drawCircle(suckers, Tentacle.thickness(t, thick, thick * .4f) * .16f, Offset(points[i * 2], points[i * 2 + 1]))
    }
}

/** What's left of a link that has been cut at [at], pulling back as [progress] goes from 0 to 1. */
fun DrawScope.severedTentacle(points: FloatArray, thick: Float, colour: Color, at: Float, progress: Float) {
    val left = at * (1f - progress)
    val right = 1f - (1f - at) * (1f - progress)
    if (left > .02f) arm(points, 0f, left, colour) { thick * (1f - it / left).coerceAtLeast(.15f) }
    if (right < .98f) arm(points, right, 1f, colour) { thick * ((it - right) / (1f - right)).coerceAtLeast(.15f) }
}

private fun DrawScope.arm(points: FloatArray, from: Float, to: Float, colour: Color, width: (Float) -> Float) {
    val last = Tentacle.STEPS
    fun along(t: Float, axis: Int): Float {
        val place = (t * last).coerceIn(0f, last.toFloat())
        val i = place.toInt().coerceAtMost(last - 1)
        return points[i * 2 + axis] + (points[i * 2 + 2 + axis] - points[i * 2 + axis]) * (place - i)
    }
    val steps = kotlin.math.ceil((to - from) * last).toInt().coerceAtLeast(2)
    val far = FloatArray((steps + 1) * 2)
    val path = Path()
    for (s in 0..steps) {
        val t = from + (to - from) * s / steps
        val x = along(t, 0); val y = along(t, 1)
        val dx = along(t + .04f, 0) - along(t - .04f, 0)
        val dy = along(t + .04f, 1) - along(t - .04f, 1)
        val half = width(t) / 2f / hypot(dx, dy).coerceAtLeast(.001f)
        if (s == 0) path.moveTo(x - dy * half, y + dx * half) else path.lineTo(x - dy * half, y + dx * half)
        far[s * 2] = x + dy * half; far[s * 2 + 1] = y - dx * half
    }
    for (s in steps downTo 0) path.lineTo(far[s * 2], far[s * 2 + 1])
    path.close()
    drawPath(path, colour)
}

/** How big a note is drawn: large enough to see its face, and larger the more links it has. */
fun cuttlefishSize(links: Int) = 15f + 1.5f * links.coerceAtMost(12)

/** A note, as a little cuttlefish. One that's linked to but not written yet is only an outline. */
fun DrawScope.cuttlefish(at: Offset, r: Float, colours: GraphColours, written: Boolean) {
    fun oval(x: Float, y: Float, w: Float, h: Float, colour: Color) = drawOval(colour, Offset(at.x + (x - w) * r, at.y + (y - h) * r), Size(w * 2f * r, h * 2f * r))
    val ink = if (written) colours.body else colours.unwritten
    if (written) for (side in SIDES) for (k in 0 until 4) {
        val out = .55f + .12f * kotlin.math.sin((k + .5f) / 4f * 3.14159f)
        oval(side * out, -.95f + .33f * k, .34f, .26f, colours.frill)
    }
    for (k in ARMS) {
        val arm = Path().apply {
            moveTo(at.x + k * r * .3f, at.y + r * .6f)
            quadraticTo(at.x + k * r * .35f, at.y + r * 1.05f, at.x + k * r * .55f, at.y + r * 1.15f)
        }
        drawPath(arm, ink, style = Stroke(r * if (written) .2f else .12f, cap = StrokeCap.Round))
    }
    if (written) {
        oval(0f, -.45f, .6f, .85f, ink)
        oval(0f, .42f, .75f, .52f, ink)
        for (side in SIDES) { oval(side * .3f, .4f, .21f, .21f, colours.paper); oval(side * .3f, .4f, .1f, .1f, ink) }
    } else {
        // Drawn a little larger in ink and filled in again with the background, which leaves only the edge.
        val edge = .12f
        oval(0f, -.45f, .6f, .85f, ink); oval(0f, .42f, .75f, .52f, ink)
        oval(0f, -.45f, .6f - edge, .85f - edge, colours.paper); oval(0f, .42f, .75f - edge, .52f - edge, colours.paper)
        for (side in SIDES) oval(side * .3f, .36f, .1f, .1f, ink)
    }
}

private val SIDES = floatArrayOf(-1f, 1f)
private val ARMS = floatArrayOf(-1.5f, -.5f, .5f, 1.5f)
private val SUCKERS = intArrayOf(4, 5, 6, 14, 15, 16)
