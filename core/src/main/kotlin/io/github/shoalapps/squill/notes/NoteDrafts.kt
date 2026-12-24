package io.github.shoalapps.squill.notes

/**
 * What's been typed but isn't on disk yet, for a folder that a phone or another program can change at
 * any moment. Words stay here until a save has worked, so a full disk or a locked folder can't lose them,
 * and a note that changed underneath keeps both versions. Writes must be serialized with other writers.
 */
class NoteDrafts(private val vault: Vault) {
    private class Draft(var base: String, var body: String)

    private val drafts = LinkedHashMap<String, Draft>()
    /** Where a note went when it was renamed, for words typed before the editor heard. */
    private val moved = HashMap<String, String>()
    /** Notes deleted here on purpose, whose last words shouldn't bring them back. */
    private val deleted = HashSet<String>()

    sealed interface Outcome {
        /** Nothing was waiting. */
        data object Nothing : Outcome
        data class Saved(val note: Note) : Outcome
        /** Someone else changed it too. This version is in the note, and theirs is beside it in [other]. */
        data class KeptBoth(val note: Note, val other: Note) : Outcome
        /** The note was taken away elsewhere, so the words typed here are in a note of their own. */
        data class Recovered(val note: Note) : Outcome
        /** Deleted here, or nothing in it worth keeping. */
        data object Dropped : Outcome
    }

    /** Holds [body] until it's written. [base] is the text it was typed over, as this editor last knew it. */
    @Synchronized fun put(path: String, base: String, body: String) {
        val waiting = drafts[path]
        if (waiting == null) drafts[path] = Draft(base, body) else waiting.body = body
    }

    /** The words still waiting to be saved, or null if the file is up to date. */
    @Synchronized fun pending(path: String): String? = drafts[path]?.body

    @Synchronized fun waiting(): Set<String> = drafts.keys.toSet()

    @Synchronized fun moved(from: String, to: String) {
        if (from != to) { moved[from] = to; moved.remove(to) }
        deleted.remove(to)
    }

    @Synchronized fun deleted(path: String) { deleted += path }

    /** A note was made or put back here, so what happened to the last one with this name no longer counts. */
    @Synchronized fun appeared(path: String) { deleted.remove(path); moved.remove(path) }

    @Synchronized private fun follow(path: String): String {
        var at = path
        repeat(moved.size) { at = moved[at] ?: return at }
        return at
    }

    /**
     * Writes what's waiting for [path]. If that throws, the words are still waiting. [onWritten] hears
     * first, before the draft goes, so nobody can catch neither the draft nor the new note.
     */
    fun write(path: String, onWritten: (Outcome) -> Unit = {}): Outcome {
        val (base, body) = synchronized(this) { drafts[path]?.let { it.base to it.body } } ?: return Outcome.Nothing
        val at = if (vault.exists(path)) path else follow(path)
        val outcome = when {
            vault.exists(at) -> {
                synchronized(this) { deleted.remove(at) }
                val disk = vault.read(at)
                when {
                    disk.body == body -> Outcome.Saved(disk)
                    disk.body == base -> Outcome.Saved(vault.save(at, body, disk.pinned, disk.colour))
                    // Their version is put safely beside this one before this one goes in.
                    else -> {
                        val other = vault.create(disk.folder, disk.title + BESIDE, disk.body)
                        Outcome.KeptBoth(vault.save(at, body, disk.pinned, disk.colour), other)
                    }
                }
            }
            synchronized(this) { at in deleted } || body.isBlank() -> Outcome.Dropped
            else -> vault.create(at.substringBeforeLast('/', ""), at.substringAfterLast('/').removeSuffix(".md") + RECOVERED, body).let {
                // Anything typed while this was happening belongs in the same place.
                moved(at, it.path)
                Outcome.Recovered(it)
            }
        }
        onWritten(outcome)
        synchronized(this) {
            val now = drafts[path]
            if (now != null) {
                // More was typed while that was going to disk: it carries on from what's there now.
                if (now.body == body) drafts.remove(path) else now.base = body
            }
        }
        return outcome
    }

    companion object {
        const val BESIDE = " (from another device)"
        const val RECOVERED = " (recovered)"
    }
}
