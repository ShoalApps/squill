package io.github.shoalapps.squill

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A time found in a title, and the title without it. Only ever a suggestion. */
data class SpottedTime(val title: String, val whenMillis: Long, val repeat: Repeat = Repeat.NONE, val custom: CustomRepeat? = null) {
    val repeatLabel: String get() = Reminder(0, title, whenMillis = whenMillis, repeat = repeat, custom = custom).repeatLabel
}

/**
 * Reads times like "call mum tomorrow 5pm" or "bins every other tuesday at 7am". Days come before
 * months, as in Britain. Null if there's nothing to suggest, or it could mean more than one time.
 */
fun spotTime(text: String, now: Long = System.currentTimeMillis()): SpottedTime? {
    if (text.length > 300) return null
    return runCatching { TimeSpotter(text, now).read() }.getOrNull()
}

private const val MARK = '\u0001'
private const val DAYS = "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
private const val SHORT_DAYS = "mon|tues?|wed|thu(?:rs?)?|fri|sat|sun"
private const val MONTHS = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
private const val NUMBERS = "an?|one|two|three|four|five|six|seven|eight|nine|ten|\\d{1,3}"
/** What may follow a loose match: the end, some punctuation, or something else already read. */
private const val ENDS = "(?=\\s*(?:$|[,.;!?$MARK]))"

private fun words(pattern: String) = Regex("(?<![\\w/:.-])(?:$pattern)(?![\\w/:]|[.-]\\w)", RegexOption.IGNORE_CASE)

private val EVERY_COUNT = words("every (other|second|$NUMBERS) (day|week|fortnight|month|year)s?(?: on ($DAYS|$SHORT_DAYS))?")
private val EVERY_OTHER_DAY = words("every (?:other|second) ($DAYS|$SHORT_DAYS)")
private val EVERY_DAYS = words("(?:every|each) ((?:$DAYS|$SHORT_DAYS)s?(?:(?:, and |, ?|,? & | and )(?:$DAYS|$SHORT_DAYS)s?)*)|on ((?:$DAYS)s(?:(?:, and |, ?|,? & | and )(?:$DAYS)s)*)")
private val EVERY_UNIT = words("(?:every|each) (weekday|weekend|day|week|fortnight|month|year|morning|afternoon|evening|night)")
private val ADVERB = Regex("(?<![\\w-])(?:daily|weekly|fortnightly|monthly|yearly|annually)$ENDS", RegexOption.IGNORE_CASE)
private val UNREADABLE = words("(?:every|each) (?:$NUMBERS|few|other)? ?(?:minute|hour)s?|hourly|midnight|half past|quarter (?:past|to)")
private val IN_A_WHILE = words("in (half an|$NUMBERS) (min(?:ute)?|hour|hr|day|week|fortnight|month|year)s?(?:['\u2019] time)?")
private val ISO_DATE = words("(?:on |by )?(\\d{4})-(\\d{2})-(\\d{2})")
private val SLASH_DATE = words("(?:on |by )?(\\d{1,2})/(\\d{1,2})/(\\d{4}|\\d{2})|(?:on|by) (\\d{1,2})/(\\d{1,2})")
private val DAY_MONTH = words("(?:on |by )?(?:($DAYS|$SHORT_DAYS),? )?(?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: of)? ($MONTHS)(?:,? (\\d{4}))?")
private val MONTH_DAY = words("(?:on |by )?(?:($DAYS|$SHORT_DAYS),? )?($MONTHS) (?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?:,? (\\d{4}))?")
private val AFTER_TOMORROW = words("(?:on |by )?(?:the )?day after tomorrow")
private val RELATIVE_DAY = words("(?:by )?(today|tonight|tomorrow|tmrw|this morning|this afternoon|this evening)")
private val NEXT_UNIT = words("next (week|month|year)")
private val WEEKDAY = words("(?:(on|by|this|next) )?($DAYS)")
private val SHORT_WEEKDAY = words("(on|by|this|next) ($SHORT_DAYS)")
/** A short name such as "sat" or "sun" is a word too, so alone it only counts beside a time. */
private val LOOSE_WEEKDAY = Regex("(?<=$MARK) ?($SHORT_DAYS)$ENDS|(?<![\\w-])($SHORT_DAYS)(?= ?$MARK| at \\d{1,2}$ENDS)", RegexOption.IGNORE_CASE)
private val DAY_OF_MONTH = Regex("(?<![\\w-])(?:on |by )the (\\d{1,2})(?:st|nd|rd|th)$ENDS", RegexOption.IGNORE_CASE)
private val PART_OF_DAY = Regex("(?:(?<![\\w-])(?:in the|at) |(?<=$MARK) ?)(morning|afternoon|evening|night)(?![\\w-])", RegexOption.IGNORE_CASE)
private val CLOCK_12 = Regex("(?<![\\w/:.-])(?:at |by |@ ?)?(\\d{1,2})(?:[:.](\\d{2}))? ?([ap])\\.?m(?![\\w])\\.?", RegexOption.IGNORE_CASE)
private val CLOCK_24 = words("(?:at |by |@ ?)?(\\d{1,2}):(\\d{2})")
private val NOON = words("(?:at |by )?(?:12 )?(?:noon|midday)")
/** "At 5" needs nothing after it, or "at 5 Oak Street" would count, unless a day opens the title: "tomorrow at 5 call mum". */
private val BARE_HOUR = Regex("(?<![\\w/:.-])(?:at |@ ?)(\\d{1,2})(?: o['\u2019]?clock)?(?:$ENDS|(?<=^$MARK at \\d{1,2})(?= ))", RegexOption.IGNORE_CASE)

/** Anything still here after reading one time means there were two, or a date in a form not known. */
private val LEFTOVER = Regex("\\d ?[ap]\\.?m\\b|\\d:\\d{2}|\\bon the \\d{1,2}(?:st|nd|rd|th)\\b", RegexOption.IGNORE_CASE)

private class TimeSpotter(text: String, private val now: Long) {
    private var rest = text.replace(MARK, ' ').replace(Regex("\\s+"), " ").trim()
    private val zone = ZoneId.systemDefault()
    private val nowLocal = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone)
    private val today = nowLocal.toLocalDate()

    /** Takes the first match out of the text, leaving a mark so its neighbours can tell it was there. */
    private fun take(pattern: Regex): MatchResult? {
        val m = pattern.find(rest) ?: return null
        rest = rest.replaceRange(m.range, MARK.toString())
        return m
    }

    fun read(): SpottedTime? {
        if (UNREADABLE.containsMatchIn(rest)) return null
        var repeat = Repeat.NONE
        var every = 1
        var days = emptyList<Int>()
        var date: LocalDate? = null
        var part: String? = null
        var time: LocalTime? = null
        // An hour with nothing to say whether it's morning or evening.
        var loose = false

        fun unit(name: String, count: Int) {
            repeat = when (name) { "day" -> Repeat.DAILY; "month" -> Repeat.MONTHLY; "year" -> Repeat.YEARLY; else -> Repeat.WEEKLY }
            every = if (name == "fortnight") count * 2 else count
        }
        val counted = take(EVERY_COUNT)
        if (counted != null) {
            unit(counted.word(2), if (counted.word(1) in setOf("other", "second")) 2 else number(counted.word(1)))
            if (counted.word(3).isNotEmpty()) { if (repeat != Repeat.WEEKLY) return null; date = coming(dayNamed(counted.word(3))) }
        } else take(EVERY_OTHER_DAY)?.let {
            repeat = Repeat.WEEKLY; every = 2; date = coming(dayNamed(it.word(1)))
        } ?: take(EVERY_DAYS)?.let { m ->
            days = Regex("[a-z]+").findAll(m.word(1).ifEmpty { m.word(2) }).map { it.value }.filter { it != "and" }.map { dayNamed(it) }.distinct().sorted().toList()
            when {
                days.size == 1 -> { repeat = Repeat.WEEKLY; date = coming(days.single()); days = emptyList() }
                days == listOf(1, 2, 3, 4, 5) -> { repeat = Repeat.WEEKDAYS; days = emptyList() }
                else -> { repeat = Repeat.DAILY; if (days.size == 7) days = emptyList() }
            }
        } ?: take(EVERY_UNIT)?.let {
            when (val name = it.word(1)) {
                "weekday" -> repeat = Repeat.WEEKDAYS
                "weekend" -> { repeat = Repeat.DAILY; days = listOf(6, 7) }
                "morning", "afternoon", "evening", "night" -> { repeat = Repeat.DAILY; part = name }
                else -> unit(name, 1)
            }
        }
        if (every !in 1..MAX_EVERY) return null

        var wait: MatchResult? = null
        if (repeat == Repeat.NONE) wait = take(IN_A_WHILE)
        if (wait != null) {
            val count = if (wait.word(1) == "half an") 30L else number(wait.word(1)).toLong()
            if (count == 0L) return null
            val minutes = when (wait.word(2)) { "min", "minute" -> count; "hour", "hr" -> if (wait.word(1) == "half an") 30L else count * 60; else -> 0L }
            // "in half an" only makes sense with an hour.
            if (wait.word(1) == "half an" && wait.word(2) !in setOf("hour", "hr")) return null
            if (minutes > 0) return finish((now + minutes * 60_000L) / 60_000L * 60_000L, Repeat.NONE, null)
            date = when (wait.word(2)) {
                "day" -> today.plusDays(count); "week" -> today.plusWeeks(count); "fortnight" -> today.plusWeeks(count * 2)
                "month" -> today.plusMonths(count); else -> today.plusYears(count)
            }
        }

        // Clock times go first, so that what follows them can be seen to.
        if (take(NOON) != null) time = LocalTime.NOON
        else take(CLOCK_12)?.let {
            val hour = it.word(1).toInt()
            if (hour !in 1..12) return null
            time = LocalTime.of(hour % 12 + if (it.word(3) == "p") 12 else 0, it.word(2).ifEmpty { "0" }.toInt())
        } ?: take(CLOCK_24)?.let {
            val hour = it.word(1).toInt()
            time = LocalTime.of(hour, it.word(2).toInt())
            loose = hour in 1..12 && !it.word(1).startsWith("0")
        }
        if (date == null) date = readDate { part = it }
        if (part == null) take(PART_OF_DAY)?.let { part = it.word(1) }
        if (time == null) take(BARE_HOUR)?.let {
            val hour = it.word(1).toInt()
            time = LocalTime.of(hour, 0)
            loose = hour in 1..12
        }
        if (repeat == Repeat.NONE) take(ADVERB)?.let {
            when (it.value.lowercase()) {
                "daily" -> unit("day", 1)
                "weekly" -> unit("week", 1)
                "fortnightly" -> unit("fortnight", 1)
                "monthly" -> unit("month", 1)
                else -> unit("year", 1)
            }
        }
        if (time == null && date == null && repeat == Repeat.NONE) return null
        // Two times or two days: better to say nothing than to guess.
        if (LEFTOVER.containsMatchIn(rest) || listOf(NOON, BARE_HOUR, WEEKDAY, SHORT_WEEKDAY, RELATIVE_DAY, DAY_MONTH, MONTH_DAY, ISO_DATE, IN_A_WHILE).any { it.containsMatchIn(rest) }) return null

        val clock = time?.let { t ->
            if (!loose) t else when (part) {
                "morning" -> if (t.hour == 12) return null else t
                "afternoon", "evening" -> if (t.hour < 12) t.plusHours(12) else t
                "night" -> if (t.hour in 5..11) t.plusHours(12) else return null
                // Nobody means five in the morning by "at 5".
                else -> if (t.hour < 7) t.plusHours(12) else t
            }
        } ?: when (part) { "afternoon" -> LocalTime.of(14, 0); "evening" -> LocalTime.of(19, 0); "night" -> LocalTime.of(20, 0); else -> LocalTime.of(9, 0) }

        val unsure = loose && part == null && clock.hour < 12
        var at = millis(date ?: today, clock)
        if (repeat == Repeat.NONE && at <= now && (date == null || date == today)) {
            val later = when {
                unsure -> millis(today, clock.plusHours(12))
                // "today" with no hour, after nine in the morning.
                time == null && part == null && !weekdaySaid -> millis(today, LocalTime.of(20, 0))
                else -> at
            }
            at = when { later > now -> later; date == null -> millis(today.plusDays(1), clock); weekdaySaid -> millis(today.plusDays(7), clock); else -> return null }
        }
        val custom = if (every > 1 || days.isNotEmpty()) CustomRepeat(every, days) else null
        // A repeat starts at its first ring, so what's offered is what will happen.
        if (repeat != Repeat.NONE) at = Reminder(0, "", whenMillis = at, repeat = repeat, custom = custom).nextAfter(now) ?: return null
        return if (at > now) finish(at, repeat, custom) else null
    }

    private var weekdaySaid = false

    private fun readDate(onPart: (String) -> Unit): LocalDate? {
        take(ISO_DATE)?.let { return LocalDate.of(it.word(1).toInt(), it.word(2).toInt(), it.word(3).toInt()) }
        take(SLASH_DATE)?.let {
            if (it.word(3).isEmpty()) return yearly(it.word(5).toInt(), it.word(4).toInt())
            val year = it.word(3).toInt().let { y -> if (y < 100) 2000 + y else y }
            return LocalDate.of(year, it.word(2).toInt(), it.word(1).toInt())
        }
        take(DAY_MONTH)?.let { return dated(it.word(1), it.word(2).toInt(), it.word(3), it.word(4)) }
        take(MONTH_DAY)?.let { return dated(it.word(1), it.word(3).toInt(), it.word(2), it.word(4)) }
        take(AFTER_TOMORROW)?.let { return today.plusDays(2) }
        take(RELATIVE_DAY)?.let {
            return when (val said = it.word(1)) {
                "today" -> today
                "tomorrow", "tmrw" -> today.plusDays(1)
                "tonight" -> { onPart("night"); today }
                else -> { onPart(said.removePrefix("this ")); today }
            }
        }
        take(NEXT_UNIT)?.let {
            return when (it.word(1)) { "week" -> today.plusWeeks(1); "month" -> today.plusMonths(1); else -> today.plusYears(1) }
        }
        (take(WEEKDAY) ?: take(SHORT_WEEKDAY))?.let { return weekday(it.word(1), it.word(2)) }
        take(DAY_OF_MONTH)?.let {
            val day = it.word(1).toInt()
            return (0L..12L).firstNotNullOfOrNull { n ->
                val month = today.withDayOfMonth(1).plusMonths(n)
                if (day in 1..month.lengthOfMonth()) month.withDayOfMonth(day).takeIf { d -> d > today } else null
            } ?: throw IllegalArgumentException("No such day")
        }
        take(LOOSE_WEEKDAY)?.let { return weekday("", it.word(1).ifEmpty { it.word(2) }) }
        return null
    }

    private fun weekday(lead: String, name: String): LocalDate {
        val day = dayNamed(name)
        // "Next" means the one in next week, however soon this week's is.
        if (lead == "next") return today.minusDays(today.dayOfWeek.value - 1L).plusDays(6L + day)
        weekdaySaid = true
        return coming(day)
    }

    /** The next [day] of the week, counting today. */
    private fun coming(day: Int): LocalDate = today.plusDays((day - today.dayOfWeek.value + 7) % 7L)

    private fun dated(weekday: String, day: Int, month: String, year: String): LocalDate {
        val m = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(month.take(3)) + 1
        val date = if (year.isEmpty()) yearly(m, day) else LocalDate.of(year.toInt(), m, day)
        // "Monday 5 March" when the 5th isn't a Monday is a slip only the person can settle.
        require(weekday.isEmpty() || date.dayOfWeek == DayOfWeek.of(dayNamed(weekday))) { "The day and date disagree" }
        return date
    }

    /** The next time a date comes round, which for 29 February can be years away. */
    private fun yearly(month: Int, day: Int): LocalDate =
        (0..8).firstNotNullOf { n -> runCatching { LocalDate.of(today.year + n, month, day) }.getOrNull()?.takeIf { it >= today } }

    private fun millis(date: LocalDate, time: LocalTime) =
        date.atTime(time).truncatedTo(ChronoUnit.MINUTES).atZone(zone).toInstant().toEpochMilli()

    /** What's left of the title, without the gaps or a joining word left hanging. */
    private fun finish(at: Long, repeat: Repeat, custom: CustomRepeat?): SpottedTime? {
        val title = rest.replace(Regex("(?<!\\S)(?:for|from|starting(?: from| on)?) (?=$MARK)", RegexOption.IGNORE_CASE), " ").replace(MARK, ' ').replace(Regex("\\s+"), " ").replace(Regex(" (?=[,.;!?])"), "")
            .replace(Regex("^[\\s,.;:!-]+|[\\s,;:-]+$"), "").replace(Regex("^(?:please )?remind me (?:to |about |that )?", RegexOption.IGNORE_CASE), "").trim()
        return if (title.none { it.isLetterOrDigit() }) null else SpottedTime(title, at, repeat, custom)
    }
}

private fun MatchResult.word(n: Int): String = groups[n]?.value?.lowercase().orEmpty()

private fun number(word: String): Int = when (word) {
    "a", "an" -> 1
    else -> listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(word).let { if (it >= 0) it + 1 else word.toInt() }
}

/** 1 for Monday to 7 for Sunday, from any name the patterns allow, plural or not. */
private fun dayNamed(name: String): Int = listOf("mo", "tu", "we", "th", "fr", "sa", "su").indexOf(name.take(2)) + 1
