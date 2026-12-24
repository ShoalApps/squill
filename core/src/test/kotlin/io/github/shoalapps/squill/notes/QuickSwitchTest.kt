package io.github.shoalapps.squill.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickSwitchTest {
    private fun file(title: String, folder: String = "") = Choice(Choice.Kind.FILE, "$folder/$title.md", title, folder)
    private val new = Choice(Choice.Kind.COMMAND, "NEW", "New note")
    private val choices = listOf(file("Shopping list"), file("Boats", "Ideas"), file("Lifeboats"), file("Café visits"), file("Notes on boats"), file("Plan", "Work"), new)
    private fun titles(q: String) = QuickSwitch.search(q, choices).filter { it.kind != Choice.Kind.CREATE }.map { it.title }

    @Test fun nothingTypedShowsEverythingInOrder() = assertEquals(choices, QuickSwitch.search("  ", choices))

    @Test fun theBestMatchComesFirst() {
        assertEquals(listOf("Boats", "Notes on boats", "Lifeboats"), titles("boats"))
        assertEquals(listOf("Boats"), titles("ideas boat"))
        assertEquals(listOf("Café visits"), titles("CAFE"))
        assertEquals("Shopping list", titles("shplst").first())
        assertEquals("Shopping list", titles("list sho").first())
        assertEquals(listOf("Plan"), titles("work"))
        assertTrue(titles("zz").isEmpty())
    }

    @Test fun commandsHaveTheirOwnPrefix() {
        assertEquals(listOf(new), QuickSwitch.search(">", choices))
        assertEquals(listOf(new), QuickSwitch.search("> new", choices))
        assertTrue(QuickSwitch.search("> boats", choices).isEmpty())
    }

    @Test fun aNameNobodyHasCanBeMade() {
        val made = QuickSwitch.search(" Sails ", choices).last()
        assertEquals(Choice.Kind.CREATE, made.kind)
        assertEquals("Sails", made.id)
        assertTrue(QuickSwitch.search("boats", choices).none { it.kind == Choice.Kind.CREATE })
        assertEquals(1, QuickSwitch.search("boat", choices, limit = 1).size)
    }

    @Test fun findingGoesRoundBothWays() {
        val at = TextFind.matches("Aa bb AA", "aa")
        assertEquals(listOf(0..1, 6..7), at)
        assertEquals(listOf(0..1), TextFind.matches("aaa", "aa"))
        assertTrue(TextFind.matches("abc", "").isEmpty())
        assertEquals(1, TextFind.nearest(at, 1))
        assertEquals(0, TextFind.nearest(at, 8))
        assertEquals(0, TextFind.step(at, 1, 1))
        assertEquals(1, TextFind.step(at, 0, -1))
        assertEquals(-1, TextFind.step(emptyList(), 0, 1))
        assertEquals(-1, TextFind.nearest(emptyList(), 0))
    }

    @Test fun aWindowComesBackWhereItWasUnlessTheScreenHasGone() {
        val laptop = WindowPlace(0, 0, 1440, 900)
        val monitor = WindowPlace(1440, 0, 1920, 1080)
        val left = WindowPlace(1500, 40, 1280, 820, true)
        assertEquals(left, WindowPlace.read(left.write()))
        assertEquals(left, left.on(listOf(laptop, monitor)))
        assertNull(left.on(listOf(laptop)))
        assertNull(left.on(emptyList()))
        // Too big for the screen it's on now, and off to the left of another.
        assertEquals(WindowPlace(10, 10, 1440, 900), WindowPlace(10, 10, 3000, 2000).on(listOf(laptop)))
        assertEquals(WindowPlace(-900, 5, 800, 600), WindowPlace(-900, 5, 800, 600).on(listOf(laptop, WindowPlace(-1024, 0, 1024, 768))))
        listOf("", "1 2 3", "a b c d", "0 0 -5 10").forEach { assertNull(WindowPlace.read(it)) }
    }
}
