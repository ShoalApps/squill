package io.github.shoalapps.squill.notes

import java.text.Normalizer

/** Something the quick switcher can go to or do. [id] is a file's path, or a command's name. */
data class Choice(val kind: Kind, val id: String, val title: String, val detail: String = "") {
    enum class Kind { FILE, COMMAND, CREATE }
}

/** Finds notes and commands from a few letters, forgiving about case, accents and skipped letters. */
object QuickSwitch {
    private val accents = Regex("\\p{Mn}+")
    private fun plain(s: String) = (if (s.all { it.code < 128 }) s else accents.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "")).lowercase()

    /**
     * The best matches for [query], best first, with ties left in the order given. A query starting
     * with > looks at commands only. If nothing is called exactly that, making it is offered last.
     */
    fun search(query: String, choices: List<Choice>, limit: Int = 40): List<Choice> {
        val only = query.trimStart().startsWith(">")
        val words = plain(query.trimStart().removePrefix(">")).split(' ', '\t').filter { it.isNotEmpty() }
        val pool = if (only) choices.filter { it.kind == Choice.Kind.COMMAND } else choices
        if (words.isEmpty()) return pool.take(limit)
        val found = pool.mapNotNull { c -> score(words, plain(c.title), plain(c.detail))?.let { c to it } }.sortedByDescending { it.second }.map { it.first }
        val name = query.trim()
        if (only || found.any { it.kind == Choice.Kind.FILE && it.title.equals(name, ignoreCase = true) }) return found.take(limit)
        return found.take(limit - 1) + Choice(Choice.Kind.CREATE, name, "New note called \"$name\"")
    }

    /** Every word has to be somewhere in the title or folder. The title counts for far more. */
    private fun score(words: List<String>, title: String, detail: String): Int? {
        var total = 0
        words.forEach { w -> total += word(w, title)?.let { it + 100 } ?: word(w, detail)?.takeIf { it >= 40 } ?: return null }
        val whole = words.joinToString(" ")
        if (title == whole) total += 200 else if (title.startsWith(whole)) total += 80
        // Of two titles that match as well as each other, the shorter is more likely the one meant.
        return total * 4 - title.length.coerceAtMost(80) / 4
    }

    private fun word(w: String, text: String): Int? {
        var at = text.indexOf(w)
        if (at == 0) return 80
        while (at > 0) {
            if (!text[at - 1].isLetterOrDigit()) return 60
            at = text.indexOf(w, at + 1)
        }
        if (w in text) return 40
        // One or two letters scattered through a title match nearly everything, so they don't count.
        if (w.length < 3) return null
        var from = 0
        var gaps = 0
        w.forEach { c ->
            val next = text.indexOf(c, from)
            if (next < 0) return null
            if (from > 0) gaps += next - from
            from = next + 1
        }
        return if (gaps > w.length * 3) null else (30 - gaps).coerceAtLeast(1)
    }
}
