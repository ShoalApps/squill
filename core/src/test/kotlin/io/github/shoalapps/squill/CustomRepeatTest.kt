package io.github.shoalapps.squill

import io.github.shoalapps.squill.reminders.ReminderEntry
import io.github.shoalapps.squill.reminders.ReminderMerge
import io.github.shoalapps.squill.reminders.ReminderStore
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Calendar
import java.util.TimeZone

class CustomRepeatTest {
    @get:Rule val dir = TemporaryFolder()
    private val original = TimeZone.getDefault()
    @Before fun london() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
    @After fun restore() = TimeZone.setDefault(original)

    private fun at(year: Int, month: Int, date: Int, h: Int, m: Int = 0): Long =
        Calendar.getInstance().apply { clear(); set(year, month - 1, date, h, m) }.timeInMillis

    private fun reminder(whenMillis: Long, repeat: Repeat, custom: CustomRepeat? = null) =
        Reminder(1, "Bins", whenMillis = whenMillis, repeat = repeat, syncId = "bins", custom = custom)

    @Test fun everyFewSteps() {
        val start = at(2026, 1, 5, 9)
        val fortnight = reminder(start, Repeat.WEEKLY, CustomRepeat(2))
        assertEquals(start, fortnight.nextAfter(start - 1))
        assertEquals(at(2026, 1, 19, 9), fortnight.nextAfter(start))
        // Years on, and across the clocks changing, it keeps to the same weeks and hour.
        assertEquals(at(2028, 7, 3, 9), fortnight.nextAfter(at(2028, 6, 20, 9)))
        assertEquals(at(2026, 1, 11, 9), reminder(start, Repeat.DAILY, CustomRepeat(3)).nextAfter(at(2026, 1, 8, 9)))
        assertEquals(at(2026, 4, 30, 9), reminder(at(2026, 1, 31, 9), Repeat.MONTHLY, CustomRepeat(3)).nextAfter(at(2026, 2, 1, 9)))
        assertEquals(at(2030, 1, 5, 9), reminder(start, Repeat.YEARLY, CustomRepeat(4)).nextAfter(start))
    }

    @Test fun chosenDays() {
        // 5 January 2026 is a Monday.
        val r = reminder(at(2026, 1, 5, 9), Repeat.DAILY, CustomRepeat(days = listOf(2, 4)))
        assertEquals(at(2026, 1, 6, 9), r.nextAfter(at(2026, 1, 1, 9)))
        assertEquals(at(2026, 1, 8, 9), r.nextAfter(at(2026, 1, 6, 9)))
        assertEquals(at(2026, 1, 13, 9), r.nextAfter(at(2026, 1, 8, 9)))
        assertEquals("Tue, Thu", r.repeatLabel)
        assertEquals("Every 2 weeks", reminder(0, Repeat.WEEKLY, CustomRepeat(2)).repeatLabel)
        assertEquals("Weekly", reminder(0, Repeat.WEEKLY, CustomRepeat()).repeatLabel)
        assertEquals("Weekdays", reminder(0, Repeat.WEEKDAYS, CustomRepeat(5, listOf(1))).repeatLabel)
    }

    @Test fun nonsenseFromElsewhereStillRings() {
        val now = at(2026, 1, 7, 12)
        listOf(CustomRepeat(0), CustomRepeat(-5), CustomRepeat(Int.MAX_VALUE), CustomRepeat(days = listOf(0, 8, 99)), CustomRepeat(3, listOf(3, 3))).forEach { c ->
            Repeat.entries.filter { it != Repeat.NONE }.forEach { assertTrue(reminder(at(2026, 1, 5, 9), it, c).nextAfter(now)!! > now) }
        }
    }

    @Test fun changingOnlyTheIntervalMakesItDueAgain() {
        val r = reminder(at(2026, 1, 5, 9), Repeat.WEEKLY).copy(done = true)
        assertFalse(r.edited("Bins", "", r.whenMillis, r.repeat, CustomRepeat(2)).done)
        // The same rule said another way isn't a change.
        assertTrue(r.edited("Bins", "", r.whenMillis, r.repeat, CustomRepeat()).done)
        assertEquals(CustomRepeat(2), r.copy(custom = CustomRepeat(2)).edited("New", "", r.whenMillis, r.repeat).custom)
    }

    /** What an older Squill makes of it: the field it doesn't know is dropped. */
    private fun ReminderEntry.throughAnOlderSquill() = copy(reminder = reminder?.copy(custom = null))
    private fun store(name: String) = ReminderStore(File(dir.root, name)) { name }

    @Test fun anOlderSquillStillReadsItAndCannotLoseIt() {
        val here = store("phone")
        here.update(100) { listOf(reminder(at(2026, 1, 5, 9), Repeat.WEEKLY, CustomRepeat(2))) }
        val mine = here.entries().single()
        // Handed straight back without it, in either order.
        assertEquals(listOf(mine), ReminderMerge.merge(listOf(mine), listOf(mine.throughAnOlderSquill())))
        assertEquals(listOf(mine), ReminderMerge.merge(listOf(mine.throughAnOlderSquill()), listOf(mine)))
        // Renamed over there: the new name arrives and the fortnight stays.
        val renamed = mine.throughAnOlderSquill().let { it.copy(reminder = it.reminder!!.copy(title = "Recycling"), edited = 200, writer = "old") }
        val item = here.receive(listOf(renamed)).single().reminder!!
        assertEquals("Recycling", item.title)
        assertEquals(CustomRepeat(2), item.custom)
        // Changed to monthly over there: that's a new rule, so the old one goes.
        val monthly = renamed.copy(reminder = renamed.reminder!!.copy(repeat = Repeat.MONTHLY), edited = 300)
        assertEquals("Monthly", here.receive(listOf(monthly)).single().reminder!!.repeatLabel)
        val before = Json { ignoreUnknownKeys = true }.decodeFromString<Reminder>("""{"id":5,"title":"t","whenMillis":100,"repeat":"DAILY"}""")
        assertNull(before.custom)
    }

    @Test fun takingTheIntervalOffReachesTheOtherDevice() {
        val here = store("a"); val there = store("b")
        val r = reminder(at(2026, 1, 5, 9), Repeat.WEEKLY, CustomRepeat(2))
        here.update(100) { listOf(r) }
        there.receive(here.entries())
        here.update(200) { list -> list.map { it.copy(custom = null) } }
        there.receive(here.entries())
        assertEquals("Weekly", there.items().single().repeatLabel)
        assertEquals(here.entries(), there.entries())
    }

    @Test fun searchLooksForEveryWordInTitleAndNote() {
        val r = Reminder(1, "Call Mum", "about the cake", 0)
        assertTrue(r.matches("CAKE call"))
        assertTrue(r.matches("  "))
        assertFalse(r.matches("call dad"))
    }

    @Test fun shownAtItsNextRingUntilDone() {
        val r = reminder(at(2026, 1, 5, 9), Repeat.WEEKLY)
        val now = at(2026, 1, 14, 9)
        assertEquals(at(2026, 1, 19, 9), r.shownAt(now))
        assertEquals(r.whenMillis, r.copy(done = true).shownAt(now))
        assertEquals(r.whenMillis, r.copy(repeat = Repeat.NONE).shownAt(now))
    }
}
