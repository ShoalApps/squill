package io.github.shoalapps.squill.notes

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ShapeTidyTest {
    private val random = java.util.Random(4)

    /** Points along [corners], shaken by [wobble], with the pen resting at the end. */
    private fun drawn(corners: List<Pair<Double, Double>>, wobble: Double = 3.0, tool: String = Sketch.MARKER): SketchStroke {
        val points = ArrayList<Float>()
        fun add(x: Double, y: Double) { points += (x + (random.nextDouble() - .5) * 2 * wobble).toFloat(); points += (y + (random.nextDouble() - .5) * 2 * wobble).toFloat(); points += points.size * 2f; points += .5f }
        corners.zipWithNext().forEach { (a, b) -> repeat(20) { add(a.first + (b.first - a.first) * it / 20, a.second + (b.second - a.second) * it / 20) } }
        repeat(30) { points += corners.last().first.toFloat(); points += corners.last().second.toFloat(); points += points.size * 2f; points += .5f }
        return SketchStroke(tool, 42, 5f, points)
    }
    private fun arc(rx: Double, ry: Double, turn: Double, start: Double = .7) = (0..60).map { 300 + rx * cos(start + turn * it / 60) to 300 + ry * sin(start + turn * it / 60) }
    private fun SketchStroke.xs() = (0 until count).map { x(it) }
    private fun SketchStroke.ys() = (0 until count).map { y(it) }

    @Test fun aWobblyLineIsStraightenedAndKeepsItsLook() {
        val line = drawn(listOf(100.0 to 100.0, 400.0 to 260.0)).tidied()!!
        assertEquals(Sketch.MARKER, line.tool); assertEquals(42, line.colour); assertEquals(5f, line.size)
        assertEquals(100f, line.x(0), 4f); assertEquals(260f, line.y(line.count - 1), 4f)
        for (i in 0 until line.count) assertEquals(line.y(0) + (line.x(i) - line.x(0)) * (line.y(line.count - 1) - line.y(0)) / (line.x(line.count - 1) - line.x(0)), line.y(i), .1f)
    }

    @Test fun nearlyLevelLinesBecomeLevel() {
        val flat = drawn(listOf(100.0 to 100.0, 500.0 to 112.0)).tidied()!!
        assertEquals(1, flat.ys().toSet().size)
        val upright = drawn(listOf(100.0 to 100.0, 90.0 to 500.0)).tidied()!!
        assertEquals(1, upright.xs().toSet().size)
    }

    @Test fun circlesAndOvalsAreRounded() {
        val circle = drawn(arc(100.0, 92.0, 2 * PI * .97)).tidied()!!
        val cx = (circle.xs().min() + circle.xs().max()) / 2; val cy = (circle.ys().min() + circle.ys().max()) / 2
        for (i in 0 until circle.count) assertEquals(96f, hypot(circle.x(i) - cx, circle.y(i) - cy), 5f)
        val oval = drawn(arc(200.0, 80.0, 2 * PI * 1.05)).tidied()!!
        assertEquals(400f, oval.xs().max() - oval.xs().min(), 10f)
        assertEquals(160f, oval.ys().max() - oval.ys().min(), 10f)
    }

    @Test fun boxesAreSquaredUpWhereverTheyStart() {
        for (shape in listOf(
            listOf(100.0 to 100.0, 400.0 to 108.0, 396.0 to 300.0, 104.0 to 294.0, 98.0 to 106.0),
            listOf(250.0 to 100.0, 400.0 to 100.0, 400.0 to 300.0, 100.0 to 300.0, 100.0 to 100.0, 245.0 to 100.0),
        )) {
            val box = drawn(shape).tidied()!!
            assertEquals(2, box.xs().let { x -> x.count { abs(it - x.min()) < .01f } }.coerceAtMost(2))
            // Every point is on one of the four sides.
            for (i in 0 until box.count) assertTrue(minOf(abs(box.x(i) - box.xs().min()), abs(box.x(i) - box.xs().max()), abs(box.y(i) - box.ys().min()), abs(box.y(i) - box.ys().max())) < .01f)
            assertEquals(300f, box.xs().max() - box.xs().min(), 14f)
            assertEquals(195f, box.ys().max() - box.ys().min(), 14f)
        }
    }

    @Test fun trianglesGetStraightSides() {
        val t = drawn(listOf(300.0 to 100.0, 450.0 to 380.0, 140.0 to 370.0, 302.0 to 104.0)).tidied()!!
        assertEquals(37, t.count)
        assertEquals(t.x(0), t.x(36), 0f)
        // A tilted box stays tilted.
        val diamond = drawn(listOf(300.0 to 100.0, 440.0 to 300.0, 300.0 to 500.0, 160.0 to 300.0, 300.0 to 102.0)).tidied()!!
        assertEquals(49, diamond.count)
        assertEquals(400f, diamond.ys().max() - diamond.ys().min(), 12f)
    }

    @Test fun anythingElseIsLeftAlone() {
        assertNull("a tap", SketchStroke(Sketch.PEN, 0, 4f, listOf(1f, 1f, 0f, -1f)).tidied())
        assertNull("a dot", drawn(listOf(10.0 to 10.0, 14.0 to 12.0), 0.0).tidied())
        assertNull("half a circle", drawn(arc(100.0, 100.0, PI)).tidied())
        assertNull("a zigzag", drawn(listOf(0.0 to 0.0, 50.0 to 100.0, 100.0 to 0.0, 150.0 to 100.0, 200.0 to 0.0)).tidied())
        assertNull("a star", drawn((0..5).map { 300 + 150 * sin(it * 4 * PI / 5) to 300 - 150 * cos(it * 4 * PI / 5) }).tidied())
        assertNull("a figure of eight", drawn((0..60).map { 300 + 150 * sin(it * 2 * PI / 60) to 300 + 80 * sin(it * 4 * PI / 60) }).tidied())
        assertNull("there and back", drawn(listOf(0.0 to 0.0, 300.0 to 0.0, 0.0 to 5.0)).tidied())
        assertNull("twice round", drawn(arc(100.0, 100.0, 4 * PI)).tidied())
        assertNull(SketchStroke(Sketch.PEN, 0, 4f, emptyList()).tidied())
    }

    @Test fun strokesWithNoPointsAreDroppedOnReading() {
        val ok = Sketch.line(0f, 0f, 50f, 0f, 1, 2f)
        val back = Sketch.parse(Sketch(strokes = listOf(ok, ok.copy(points = emptyList()), ok.copy(points = listOf(1f, 2f)))).toSvg())!!
        assertEquals(listOf(ok), back.strokes)
    }

    @Test fun controlCharactersStillMakeAValidSvg() {
        val words = "bell\u0007 <&> \"tab\"\u0001"
        val svg = Sketch(texts = listOf(SketchText(0f, 0f, words, 1))).toSvg()
        javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(svg.byteInputStream())
        assertEquals(words, Sketch.parse(svg)!!.texts.single().text)
    }

    @Test fun aHugeDrawingFitsInItsPicture() {
        assertEquals(2f, Sketch.line(0f, 0f, 100f, 100f, 1, 2f).let { Sketch(strokes = listOf(it)) }.pictureScale())
        val wide = Sketch(strokes = listOf(Sketch.line(0f, 0f, 20_000f, 9000f, 1, 2f)))
        val b = wide.bounds(); val s = wide.pictureScale()
        assertTrue((b[2] - b[0]) * s <= 8001f && (b[3] - b[1]) * s <= 8001f && (b[2] - b[0]) * s * (b[3] - b[1]) * s <= 24_100_000f)
    }
}
