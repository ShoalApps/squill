package io.github.shoalapps.squill.notes

/**
 * What's typed in the search box. Every word has to be there, in any order. "Quotes" keep words
 * together, tag: and folder: narrow it down, is:pinned and is:todo do what they say, and a minus
 * in front leaves things out. Anything else with a colon is just text.
 */
class NoteSearch private constructor(private val terms: List<Term>) {
    private enum class Kind { TEXT, TITLE, TAG, FOLDER, IS }
    private data class Term(val kind: Kind, val value: String, val exclude: Boolean)

    val isEmpty: Boolean get() = terms.isEmpty()

    fun matches(info: NoteInfo): Boolean = terms.all { t ->
        val note = info.note
        t.exclude != when (t.kind) {
            Kind.TEXT -> note.title.contains(t.value, ignoreCase = true) || note.body.contains(t.value, ignoreCase = true)
            Kind.TITLE -> note.title.contains(t.value, ignoreCase = true)
            Kind.TAG -> info.tags.any { it.equals(t.value, ignoreCase = true) || it.startsWith("${t.value}/", ignoreCase = true) }
            Kind.FOLDER -> inFolder(note.folder, t.value)
            Kind.IS -> if (t.value == "pinned") note.pinned else info.done < info.tasks
        }
    }

    /** For drawings, paintings and presentations, which only have a name and a place. */
    fun matches(title: String, folder: String): Boolean = terms.all { t ->
        t.exclude != when (t.kind) {
            Kind.TEXT, Kind.TITLE -> title.contains(t.value, ignoreCase = true)
            Kind.FOLDER -> inFolder(folder, t.value)
            Kind.TAG, Kind.IS -> false
        }
    }

    private fun inFolder(folder: String, wanted: String) = "/$folder/".contains("/$wanted/", ignoreCase = true)

    /** The part of a note that was found, in plain text, or null if it's only in the title or nothing was looked for. */
    fun snippet(body: String, limit: Int = 160): String? {
        for (term in terms) {
            if (term.kind != Kind.TEXT || term.exclude) continue
            val at = body.indexOf(term.value, ignoreCase = true)
            if (at < 0) continue
            val start = body.lastIndexOf('\n', at) + 1
            val end = body.indexOf('\n', at).let { if (it < 0) body.length else it }
            // A line can be a whole book, so only the part near the match is looked at.
            val from = maxOf(start, at - limit)
            val near = body.substring(from, minOf(end, at + term.value.length + limit)).trim()
            val plain = Markdown.inlines(near.replace(lineMark, "")).joinToString("") { it.text }.trim()
            val found = plain.indexOf(term.value, ignoreCase = true)
            val first = if (found < 0) 0 else maxOf(0, found - limit / 4)
            val cut = plain.substring(first, minOf(plain.length, first + limit))
            return (if (first > 0 || from > start) "…" else "") + cut.trim() + (if (first + limit < plain.length) "…" else "")
        }
        return null
    }

    companion object {
        private val lineMark = Regex("^(#{1,6}\\s+|[-*+]\\s+\\[[ xX]]\\s*|[-*+]\\s+|\\d+[.)]\\s+|>\\s?)")
        private val token = Regex("(-(?=[\\p{L}\"]))?(?:(tag|folder|title|is):)?(?:\"([^\"]*)\"?|(\\S+))?", RegexOption.IGNORE_CASE)

        fun of(query: String): NoteSearch {
            val terms = mutableListOf<Term>()
            var at = 0
            while (at < query.length) {
                if (query[at].isWhitespace()) { at++; continue }
                val m = token.find(query, at)?.takeIf { it.range.first == at && it.value.isNotEmpty() } ?: break
                at = m.range.last + 1
                val value = (m.groups[3] ?: m.groups[4])?.value.orEmpty()
                val key = m.groupValues[2].lowercase()
                val exclude = m.groups[1] != null
                when {
                    // Still being typed: "tag:" on its own doesn't hide everything.
                    value.isBlank() -> Unit
                    key == "tag" -> value.trim('#', '/').takeIf { it.isNotEmpty() }?.let { terms += Term(Kind.TAG, it, exclude) }
                    key == "folder" -> value.trim('/').takeIf { it.isNotEmpty() }?.let { terms += Term(Kind.FOLDER, it, exclude) }
                    key == "title" -> terms += Term(Kind.TITLE, value, exclude)
                    key == "is" && value.lowercase() in listOf("pinned", "todo") -> terms += Term(Kind.IS, value.lowercase(), exclude)
                    key == "is" -> terms += Term(Kind.TEXT, "is:$value", exclude)
                    else -> terms += Term(Kind.TEXT, value, exclude)
                }
            }
            return NoteSearch(terms)
        }
    }
}

/** The order notes are listed in. Pinned ones always come first. */
enum class NoteSort(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), NAME("Name, A to Z"), NAME_BACK("Name, Z to A");

    fun sort(notes: List<NoteInfo>): List<NoteInfo> {
        val order: Comparator<NoteInfo> = when (this) {
            NEWEST -> compareByDescending { it.note.modified }
            OLDEST -> compareBy { it.note.modified }
            NAME -> Comparator { a, b -> byName(a.note.title, b.note.title) }
            NAME_BACK -> Comparator { a, b -> byName(b.note.title, a.note.title) }
        }
        return notes.sortedWith(compareByDescending<NoteInfo> { it.note.pinned }.then(order))
    }

    companion object {
        fun of(name: String?): NoteSort = entries.firstOrNull { it.name == name } ?: NEWEST

        /** Without case, and with numbers in counting order, so "Week 2" comes before "Week 10". */
        fun byName(a: String, b: String): Int {
            var i = 0
            var j = 0
            while (i < a.length && j < b.length) {
                if (a[i] in '0'..'9' && b[j] in '0'..'9') {
                    val x = a.substring(i).takeWhile { it in '0'..'9' }
                    val y = b.substring(j).takeWhile { it in '0'..'9' }
                    i += x.length
                    j += y.length
                    val m = x.trimStart('0')
                    val n = y.trimStart('0')
                    val c = if (m.length != n.length) m.length - n.length else m.compareTo(n)
                    if (c != 0) return c
                } else {
                    val c = a[i++].lowercaseChar().compareTo(b[j++].lowercaseChar())
                    if (c != 0) return c
                }
            }
            return (a.length - i) - (b.length - j)
        }
    }
}
