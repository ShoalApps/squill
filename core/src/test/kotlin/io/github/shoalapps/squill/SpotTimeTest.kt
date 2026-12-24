package io.github.shoalapps.squill

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

class SpotTimeTest {
    private val original = TimeZone.getDefault()
    @Before fun london() = TimeZone.setDefault(TimeZone.getTimeZone("Europe/London"))
    @After fun restore() = TimeZone.setDefault(original)

    private fun ms(iso: String) = LocalDateTime.parse(iso).atZone(ZoneId.of("Europe/London")).toInstant().toEpochMilli()

    // A Wednesday.
    private val now = "2026-01-07T10:30"

    private fun once(text: String, title: String, at: String, from: String = now) =
        assertEquals(text, SpottedTime(title, ms(at)), spotTime(text, ms(from)))

    private fun repeats(text: String, title: String, at: String, repeat: Repeat, custom: CustomRepeat? = null, from: String = now) =
        assertEquals(text, SpottedTime(title, ms(at), repeat, custom), spotTime(text, ms(from)))

    private fun nothing(vararg texts: String) = texts.forEach { assertNull(it, spotTime(it, ms(now))) }

    @Test fun daysAndTimes() {
        once("call mum tomorrow 5pm", "call mum", "2026-01-08T17:00")
        once("Call Mum at 5.30pm tomorrow", "Call Mum", "2026-01-08T17:30")
        once("tomorrow at 9 call mum", "call mum", "2026-01-08T09:00")
        once("call mum tomorrow about the cake", "call mum about the cake", "2026-01-08T09:00")
        once("dentist on Friday at 14:15", "dentist", "2026-01-09T14:15")
        once("dentist fri 2pm", "dentist", "2026-01-09T14:00")
        once("dentist 2pm sat", "dentist", "2026-01-10T14:00")
        once("lunch at noon tomorrow", "lunch", "2026-01-08T12:00")
        once("lunch at 12pm", "lunch", "2026-01-07T12:00")
        once("post parcel 12am tomorrow", "post parcel", "2026-01-08T00:00")
        once("pay rent the day after tomorrow", "pay rent", "2026-01-09T09:00")
        once("essay due by friday", "essay due", "2026-01-09T09:00")
        once("book table for tomorrow 7pm", "book table", "2026-01-08T19:00")
        once("turn the heating on at 5pm", "turn the heating on", "2026-01-07T17:00")
        once("Remind me tomorrow to call mum", "call mum", "2026-01-08T09:00")
    }

    @Test fun aTimeAloneIsTheNextOneToCome() {
        once("tea 11am", "tea", "2026-01-07T11:00")
        once("tea 10am", "tea", "2026-01-08T10:00")
        once("tea at 5", "tea", "2026-01-07T17:00")
        once("tea at 8", "tea", "2026-01-07T20:00")
        once("tea at 08:00", "tea", "2026-01-08T08:00")
        once("tea at 11", "tea", "2026-01-07T11:00")
        once("tea at 5 o'clock", "tea", "2026-01-07T17:00")
    }

    @Test fun partsOfTheDay() {
        once("bins tonight", "bins", "2026-01-07T20:00")
        once("bins tonight at 9", "bins", "2026-01-07T21:00")
        once("bins at 7 in the evening", "bins", "2026-01-07T19:00")
        once("run tomorrow morning", "run", "2026-01-08T09:00")
        once("run at 6 tomorrow morning", "run", "2026-01-08T06:00")
        once("run on saturday evening", "run", "2026-01-10T19:00")
        once("run this afternoon", "run", "2026-01-07T14:00")
        once("buy milk today", "buy milk", "2026-01-07T20:00")
        nothing("run this morning", "read in the evening", "morning run", "tea today at 9am")
    }

    @Test fun weekdaysCountForwards() {
        once("bins wednesday", "bins", "2026-01-14T09:00")
        once("bins wednesday 5pm", "bins", "2026-01-07T17:00")
        once("bins wednesday 8am", "bins", "2026-01-14T08:00")
        once("bins next friday", "bins", "2026-01-16T09:00")
        once("bins this friday", "bins", "2026-01-09T09:00")
        once("bins next monday", "bins", "2026-01-12T09:00")
        once("bins next week", "bins", "2026-01-14T09:00")
    }

    @Test fun datesPutTheDayFirst() {
        once("party 5 march", "party", "2026-03-05T09:00")
        once("party on the 5th of March 2027 at 7pm", "party", "2027-03-05T19:00")
        once("party March 5th", "party", "2026-03-05T09:00")
        once("party on 5/3", "party", "2026-03-05T09:00")
        once("party 05/03/2027", "party", "2027-03-05T09:00")
        once("party 5/3/27 8pm", "party", "2027-03-05T20:00")
        once("party 2026-03-05 18:00", "party", "2026-03-05T18:00")
        once("party 6 jan", "party", "2027-01-06T09:00")
        once("party friday 9 jan", "party", "2026-01-09T09:00")
        once("leap 29 feb", "leap", "2028-02-29T09:00")
        once("rent on the 1st at 8am", "rent", "2026-02-01T08:00")
        once("rent on the 31st", "rent", "2026-01-31T09:00")
        nothing("party 31 feb", "party 2020-01-01", "party 5 march 2020", "party monday 9 january", "add 1/2 cup", "party 12/25/2026")
    }

    @Test fun aWhileFromNow() {
        once("oven in 20 minutes", "oven", "2026-01-07T10:50")
        once("oven in an hour", "oven", "2026-01-07T11:30")
        once("oven in half an hour", "oven", "2026-01-07T11:00")
        once("oven in two hours", "oven", "2026-01-07T12:30")
        once("check in 3 days at 4pm", "check", "2026-01-10T16:00")
        once("check in a month", "check", "2026-02-07T09:00")
        once("check in a fortnight", "check", "2026-01-21T09:00")
        nothing("check in 0 days", "check in half a week")
    }

    @Test fun repeats() {
        repeats("water plants every day 8am", "water plants", "2026-01-08T08:00", Repeat.DAILY)
        repeats("bins every monday 9am", "bins", "2026-01-12T09:00", Repeat.WEEKLY)
        repeats("Every Monday at 9 bins", "bins", "2026-01-12T09:00", Repeat.WEEKLY)
        repeats("stand-up every weekday 9.45am", "stand-up", "2026-01-08T09:45", Repeat.WEEKDAYS)
        repeats("rent every month on the 31st", "rent", "2026-01-31T09:00", Repeat.MONTHLY)
        repeats("rent monthly on the 5th at 8am", "rent", "2026-02-05T08:00", Repeat.MONTHLY)
        repeats("birthday every year on 5 march", "birthday", "2026-03-05T09:00", Repeat.YEARLY)
        repeats("tablets every evening", "tablets", "2026-01-07T19:00", Repeat.DAILY)
        repeats("tablets daily at 9pm", "tablets", "2026-01-07T21:00", Repeat.DAILY)
        repeats("shop every monday, tuesday, wed, thu and friday", "shop", "2026-01-08T09:00", Repeat.WEEKDAYS)
        once("weekly shop on saturday 10am", "weekly shop", "2026-01-10T10:00")
    }

    @Test fun customRepeats() {
        repeats("bins every 2 weeks on tuesday", "bins", "2026-01-13T09:00", Repeat.WEEKLY, CustomRepeat(2))
        repeats("bins every other tuesday 7am", "bins", "2026-01-13T07:00", Repeat.WEEKLY, CustomRepeat(2))
        repeats("bins every fortnight", "bins", "2026-01-21T09:00", Repeat.WEEKLY, CustomRepeat(2))
        repeats("filter every three months", "filter", "2026-04-07T09:00", Repeat.MONTHLY, CustomRepeat(3))
        repeats("run every tue and thu 6pm", "run", "2026-01-08T18:00", Repeat.DAILY, CustomRepeat(days = listOf(2, 4)))
        repeats("run every mon, wed & fri at 6", "run", "2026-01-07T18:00", Repeat.DAILY, CustomRepeat(days = listOf(1, 3, 5)))
        repeats("run on mondays and fridays", "run", "2026-01-09T09:00", Repeat.DAILY, CustomRepeat(days = listOf(1, 5)))
        repeats("lie in every weekend", "lie in", "2026-01-10T09:00", Repeat.DAILY, CustomRepeat(days = listOf(6, 7)))
        nothing("stretch every hour", "stretch every 20 minutes", "stretch every 200 days")
    }

    @Test fun saysNothingWhenThereIsNothingOrTooMuch() = nothing(
        "", "buy ink", "tomorrow", "5pm", "buy sun cream", "fix sat nav", "7 up", "meet at 5 oak street", "route 66",
        "shift 9am-5pm", "monday or tuesday", "call at 5pm or 6pm", "tea at 25:00", "tea 13pm", "party at midnight",
        "tea at half past 5", "shop every monday to friday", "daily mail", "aim for 10", "x".repeat(400) + " 5pm",
    )

    @Test fun aClockThatSkipsAnHourStillGivesATimeAhead() {
        // UK clocks jump from 1am to 2am on 29 March 2026.
        assertEquals(ms("2026-03-29T02:30"), spotTime("feed baby 1:30am tomorrow", ms("2026-03-28T20:00"))!!.whenMillis)
    }

    @Test fun whateverIsOfferedIsAheadAndNamed() {
        val starts = listOf("2026-01-01T00:00", "2026-01-31T23:59", "2028-02-29T12:00", "2026-03-29T00:30", "2026-10-25T01:30", "2026-12-31T23:30")
        val phrases = listOf("5pm", "at 1", "tomorrow", "sunday", "next sunday", "on the 31st", "29 feb", "every sunday", "every other month", "every tue and sat 1am", "in 1 minute", "tonight", "every year")
        starts.forEach { from -> phrases.forEach { p ->
            spotTime("thing $p", ms(from))?.let {
                assertTrue("$p from $from", it.whenMillis > ms(from))
                assertEquals("$p from $from", "thing", it.title)
            }
        } }
    }
}
