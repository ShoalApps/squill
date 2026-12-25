package io.github.shoalapps.squill.notes

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.pow

class SlideDesignTest {
    private fun contrast(a: Int, b: Int): Double {
        fun light(c: Int) = listOf(.2126 to (c shr 16 and 255), .7152 to (c shr 8 and 255), .0722 to (c and 255)).sumOf { (w, v) -> w * (v / 255.0).let { if (it <= .03928) it / 12.92 else ((it + .055) / 1.055).pow(2.4) } }
        val (x, y) = light(a) to light(b)
        return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
    }

    @Test fun layoutsStayOnTheSlideWithTheirOwnIds() {
        for (layout in SlideLayout.entries) {
            val s = layout.slide(7)
            assertEquals(7, s.id)
            assertEquals(s.elements.size, s.elements.map { it.id }.toSet().size)
            assertTrue(layout.name, s.elements.all { it.x >= 0 && it.y >= 0 && it.x + it.w <= SLIDE_W && it.y + it.h <= SLIDE_H })
        }
        assertEquals(Deck.contentSlide(3), SlideLayout.CONTENT.slide(3))
        assertTrue(SlideLayout.BLANK.slide(1).elements.isEmpty())
    }

    @Test fun everyThemeCanBeRead() {
        for (t in SlideTheme.all) {
            assertTrue(t.name, contrast(t.ink, t.background) >= 4.5 && contrast(t.soft, t.background) >= 4.5 && contrast(t.ink, t.fill) >= 4.5 && contrast(t.soft, t.fill) >= 4.5)
        }
        for (b in listOf(0, 0x808080, 0xC62828, 0xE0A800, 0x4A4FA3)) assertTrue("%06X".format(b), contrast(SlideTheme.of(b).ink, b) >= 3.0)
    }

    @Test fun aThemeOnlyChangesColours() {
        val slide = Slide(1, elements = listOf(
            Element(1, "text", 0f, 0f, 9f, 9f, "Head", bold = true), Element(2, "text", 1f, 2f, 3f, 4f, "Words", step = 2),
            Element(3, "rect", 0f, 0f, 9f, 9f, fill = 5), Element(4, "ellipse", 0f, 0f, 9f, 9f), Element(5, "line", 0f, 0f, 9f, 0f), Element(6, "image", 0f, 0f, 9f, 9f, image = "x"),
        ), notes = "Say")
        val night = SlideTheme.all.first { it.name == "Night" }
        val out = Deck(listOf(slide)).themed(night).slides.single()
        assertEquals(night.background, out.background)
        assertEquals(listOf(night.ink, night.soft, night.ink, night.ink, night.ink), out.elements.take(5).map { it.colour })
        assertEquals(night.fill, out.elements[2].fill); assertEquals(-1, out.elements[3].fill)
        assertEquals(slide, out.copy(background = slide.background, elements = out.elements.zip(slide.elements) { a, b -> a.copy(colour = b.colour, fill = b.fill) }))
    }

    @Test fun newSlidesMatchTheOneBefore() {
        val night = SlideTheme.all.first { it.name == "Night" }
        val deck = Deck(listOf(Deck.titleSlide(1))).themed(night).addSlide(0)
        assertEquals(night.background, deck.slides[1].background)
        assertEquals(night.ink, deck.slides[1].elements[0].colour)
        assertEquals(Deck.contentSlide(2), Deck().addSlide(0).slides[1])
    }

    @Test fun thingsAreSentToEachPlace() {
        val e = Element(1, "rect", 5f, 6f, 200f, 100f)
        assertEquals(540f, SlidePlace.CENTRE.put(e).x); assertEquals(6f, SlidePlace.CENTRE.put(e).y)
        assertEquals(1000f, SlidePlace.RIGHT.put(e).x); assertEquals(80f, SlidePlace.LEFT.put(e).x)
        assertEquals(310f, SlidePlace.MIDDLE.put(e).y); assertEquals(540f, SlidePlace.BOTTOM.put(e).y); assertEquals(5f, SlidePlace.TOP.put(e).x)
    }

    @Test fun draggingCatchesOnTheMiddleMarginsAndNeighbours() {
        val other = Element(2, "rect", 300f, 200f, 100f, 100f)
        val e = Element(1, "rect", 0f, 0f, 200f, 60f)
        val slide = Slide(1, elements = listOf(e, other))
        assertEquals(SlideSnap(540f, 330f, 640f, 360f), slide.snap(e.copy(x = 547f, y = 322f)))
        // Right edge to the neighbour's left edge, top to its top.
        assertEquals(SlideSnap(100f, 200f, 300f, 200f), slide.snap(e.copy(x = 95f, y = 205f)))
        assertEquals(SlideSnap(700f, 500f), slide.snap(e.copy(x = 700f, y = 500f)))
        // It doesn't catch on itself.
        assertEquals(SlideSnap(700f, 500f), slide.copy(elements = listOf(e.copy(x = 700f, y = 500f))).snap(e.copy(x = 700f, y = 500f)))
    }

    @Test fun textOfNoSizeInADamagedFileIsMadeReadable() {
        val deck = Deck.parse("""{"slides":[{"id":1,"elements":[{"id":1,"kind":"text","x":0,"y":0,"w":9,"h":9,"text":"Hi","size":-4}]}]}""")!!
        assertEquals(32f, deck.slides[0].elements[0].size)
        assertEquals("Hi", deck.slides[0].elements[0].text)
    }

    @Test fun aNewLayoutKeepsWhatWasWritten() {
        var next = 100L
        val before = Deck.contentSlide(1).let { s ->
            s.copy(notes = "Say hello", elements = s.elements.map { if (it.bold) it.copy(text = "Squid", step = 1) else it } + Element(50, "rect", 0f, 0f, 10f, 10f))
        }
        val after = before.arranged(SlideLayout.COLUMNS) { next++ }
        assertEquals("Say hello", after.notes)
        assertEquals(listOf("Squid", "On one side", "On the other"), after.elements.filter { it.kind == "text" }.map { it.text })
        assertEquals(1, after.elements.first { it.text == "Squid" }.step)
        assertTrue(after.elements.any { it.kind == "rect" })
        assertEquals(after.elements.size, after.elements.map { it.id }.toSet().size)
        // Nowhere to put it is no reason to lose it.
        assertEquals(listOf("Squid"), after.arranged(SlideLayout.BLANK) { next++ }.elements.filter { it.kind == "text" }.map { it.text })
    }
}
