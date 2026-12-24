package io.github.shoalapps.squill.notes

/** Finding and replacing within one note. */
object TextFind {
    /** Where [query] is, as plain text and ignoring case unless asked. Matches never overlap. */
    fun matches(text: String, query: String, matchCase: Boolean = false): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val found = mutableListOf<IntRange>()
        var at = text.indexOf(query, 0, !matchCase)
        while (at >= 0) {
            found += at until at + query.length
            at = text.indexOf(query, at + query.length, !matchCase)
        }
        return found
    }

    /** Which match to show first: the one at or after [position], or back round to the top. -1 if there are none. */
    fun nearest(matches: List<IntRange>, position: Int): Int = if (matches.isEmpty()) -1 else matches.indexOfFirst { it.first >= position }.coerceAtLeast(0)

    /** The match [by] places on from [current], going round at either end. -1 if there are none. */
    fun step(matches: List<IntRange>, current: Int, by: Int): Int = if (matches.isEmpty()) -1 else (current + by).mod(matches.size)

    /** The text with every match replaced, and how many there were. */
    fun replaceAll(text: String, query: String, with: String, matchCase: Boolean = false): Pair<String, Int> {
        val found = matches(text, query, matchCase)
        if (found.isEmpty()) return text to 0
        val out = StringBuilder(text.length)
        var copied = 0
        found.forEach { out.append(text, copied, it.first).append(with); copied = it.last + 1 }
        return out.append(text, copied, text.length).toString() to found.size
    }
}

/** A heading to jump to. [line] is where it is in the text. */
data class OutlineEntry(val level: Int, val title: String, val line: Int)

object Outline {
    fun of(text: String): List<OutlineEntry> = Markdown.parse(text).filterIsInstance<Block.Heading>()
        .map { h -> OutlineEntry(h.level, Markdown.inlines(h.text).joinToString("") { it.text }.trim(), h.line) }
        .filter { it.title.isNotEmpty() }

    /** Where [line] starts in the text, for putting the cursor there. */
    fun offset(text: String, line: Int): Int {
        var at = 0
        repeat(line) {
            val next = text.indexOf('\n', at)
            if (next < 0) return text.length
            at = next + 1
        }
        return at
    }
}

data class NoteStats(val words: Int, val minutes: Int) {
    /** "312 words · 2 min read". A note shorter than a minute just has its words counted. */
    val label: String get() = (if (words == 1) "1 word" else "$words words") + if (words > PER_MINUTE) " · $minutes min read" else ""

    companion object {
        private const val PER_MINUTE = 230

        /** Marks such as - and ## aren't words. Chinese and Japanese don't use spaces, so there each character counts. */
        fun of(text: String): NoteStats {
            var words = 0
            var inWord = false
            text.forEach { c ->
                when {
                    c.isWhitespace() -> inWord = false
                    Character.isIdeographic(c.code) || c in '\u3040'..'\u30ff' -> { words++; inWord = false }
                    !inWord && c.isLetterOrDigit() -> { words++; inWord = true }
                }
            }
            return NoteStats(words, (words + PER_MINUTE - 1) / PER_MINUTE)
        }
    }
}
