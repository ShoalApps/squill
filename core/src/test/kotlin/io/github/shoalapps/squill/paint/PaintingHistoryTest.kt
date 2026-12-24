package io.github.shoalapps.squill.paint

import org.junit.Assert.*
import org.junit.Test

class PaintingHistoryTest {
    private val red = 0xFFFF0000.toInt()

    private fun Painting.dot(x: Float, colour: Int = red) {
        val before = detach(active)
        val s = StrokePainter(active.pixels, width, height, BrushSettings("t", size = 4f, hardness = 1f, stabiliser = 0f), colour, before = before)
        s.add(x, 8f)
        recordPixels(active, s.changed, s.original)
    }

    @Test fun aChangeThatFailsPartWayIsPutBack() {
        val p = Painting.blank(6, 4)
        p.newLayer()
        p.assistants = listOf(Ruler(0f, 0f, 3f, 3f))
        // The top layer is the wrong size, so turning stops after the bottom one has been turned.
        p.layers[1].pixels = IntArray(3)
        p.layers[0].pixels[1] = red
        val bottom = p.layers[0].pixels.copyOf()
        val guides = p.assistants
        assertTrue(runCatching { p.rotate90(true) }.isFailure)
        assertEquals(6, p.width); assertEquals(4, p.height)
        assertArrayEquals(bottom, p.layers[0].pixels)
        assertEquals(guides, p.assistants)
        // The failed step isn't left for undo to trip over.
        p.undo()
        assertEquals(1, p.layers.size)
    }

    @Test fun strokesOnASharedCopyLeaveItAlone() {
        val p = Painting.blank(16, 16)
        p.dot(4f)
        val saving = p.snapshot(false)
        val look = saving.flattened()
        p.dot(12f); p.undo(); p.undo(); p.redo()
        assertArrayEquals(look, saving.flattened())
        assertArrayEquals(look, p.flattened())
    }

    @Test fun strokesMixedWithLayerChangesUndoAndRedoExactly() {
        val p = Painting.blank(16, 16)
        val looks = mutableListOf(p.flattened())
        fun step(block: () -> Unit) { block(); looks += p.flattened() }
        step { p.dot(4f) }
        step { p.change { p.active.opacity = .5f } }
        step { p.dot(12f) }
        step { p.newLayer(); p.dot(8f, 0xFF00FF00.toInt()) }
        step { p.filterActive(Filter.INVERT, 0f) }
        step { p.dot(2f) }
        var back = 0
        while (p.undo()) back++
        assertArrayEquals(looks.first(), p.flattened())
        while (p.redo()) back--
        assertEquals(0, back)
        assertArrayEquals(looks.last(), p.flattened())
    }

    @Test fun bigLayersThatDidNotChangeDoNotUseUpUndo() {
        val p = Painting.blank(1000, 1000)
        // More than the limit for the pixels alone, but no step holds any of its own.
        repeat(39) { p.newLayer() }
        val layer = p.active
        repeat(20) { i -> p.change { layer.opacity = i / 20f } }
        var count = 0
        while (p.undo()) count++
        assertEquals(59, count)
        assertEquals(1, p.layers.size)
    }

    @Test fun historyHasALength() {
        val p = Painting.blank(2, 2)
        repeat(Painting.MAX_STEPS + 50) { i -> p.change { p.active.name = "$i" } }
        var count = 0
        while (p.undo()) count++
        assertEquals(Painting.MAX_STEPS, count)
    }

    @Test fun aPictureCanLeaveOutThePaper() {
        val p = Painting.blank(2, 1)
        p.active.pixels[0] = 0x80FF0000.toInt()
        assertArrayEquals(intArrayOf(0x80FF0000.toInt(), 0), p.flattened(transparent = true))
        assertEquals(p.background, p.flattened()[1])
    }

    @Test fun pressureFadesABrushThatAsksForIt() {
        fun alpha(pressure: Float): Int {
            val px = IntArray(20 * 20)
            StrokePainter(px, 20, 20, BrushSettings("t", size = 8f, hardness = 1f, flow = .5f, pressureSize = false, pressureOpacity = true, stabiliser = 0f), red).add(10f, 10f, pressure)
            return alphaOf(px[10 * 20 + 10])
        }
        assertTrue(alpha(.3f) < alpha(1f))
    }
}
