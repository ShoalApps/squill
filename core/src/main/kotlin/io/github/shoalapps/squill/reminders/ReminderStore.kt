package io.github.shoalapps.squill.reminders

import io.github.shoalapps.squill.CustomRepeat
import io.github.shoalapps.squill.Reminder
import io.github.shoalapps.squill.notes.Vault
import io.github.shoalapps.squill.sync.PeerStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Deleted entries stay here so an offline device cannot bring them back. */
@Serializable
data class ReminderEntry(val key: String, val reminder: Reminder?, val edited: Long, val writer: String)

object ReminderMerge {
    /**
     * Advance past all observed edits even if the clock moves backwards. Concurrent edits use
     * their wall clocks; no direct protocol can know their real order when offline clocks disagree.
     */
    fun nextTime(now: Long, entries: List<ReminderEntry>): Long =
        maxOf(now, entries.maxOfOrNull { it.edited }?.let { if (it == Long.MAX_VALUE) it else it + 1 } ?: now)

    // An older CuttleNotes hands back what it was given without the custom repeat, so on a tie the fuller copy wins.
    private val newest = compareBy<ReminderEntry> { it.edited }.thenBy { it.writer }
        .thenBy { if (it.reminder == null) 1 else 0 }
        .thenBy { if (it.reminder?.custom != null) 1 else 0 }.thenBy { it.reminder.toString() }

    /**
     * The entry for [item] replacing [old]. A ring only just outranks the copy that rang, so
     * a real edit or deletion made elsewhere before the devices next meet still wins.
     */
    fun edit(old: ReminderEntry, item: Reminder?, time: Long, writer: String): ReminderEntry {
        val was = old.reminder
        val onlyRang = item != null && was != null && item.rungAt > was.rungAt &&
            item.copy(rungAt = was.rungAt, snoozedUntil = was.snoozedUntil) == was
        return ReminderEntry(old.key, item, if (onlyRang && old.edited < time) old.edited + 1 else time, writer)
    }

    fun merge(here: List<ReminderEntry>, there: List<ReminderEntry>): List<ReminderEntry> =
        (here + there).groupBy { it.key }.toSortedMap().values.map { versions ->
            val winner = versions.maxWith(newest)
            val reminder = winner.reminder
            if (reminder == null || reminder.custom != null) winner
            // This CuttleNotes always says when a custom repeat is removed, so a missing one was lost by an older version.
            else winner.copy(reminder = reminder.copy(custom = versions.filter { it.reminder?.custom != null && it.reminder.repeat == reminder.repeat }
                .maxWithOrNull(newest)?.reminder?.custom))
        }
}

/**
 * Separate from notes and their trash. A computer keeps these in its folder, sealed with everything
 * else. A phone keeps them in a private file of their own, because an alarm has to read its reminder
 * after a reboot, when no password has been given and encrypted notes can't be opened.
 */
class ReminderStore private constructor(
    private val load: () -> ByteArray?,
    private val store: (ByteArray) -> Unit,
    private val writerId: () -> String,
) {
    constructor(vault: Vault) : this(
        { if (vault.exists(PATH)) vault.readBytes(PATH) else null },
        { bytes -> vault.file(PATH).parentFile.mkdirs(); vault.writeFile(PATH) { it.write(bytes) } },
        { PeerStore(vault.root).selfId },
    )

    constructor(file: File, writerId: () -> String) : this(
        { if (file.exists()) file.readBytes() else null },
        { bytes ->
            val tmp = File(file.path + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) { file.delete(); check(tmp.renameTo(file)) { "Couldn't save reminders" } }
        },
        writerId,
    )

    companion object {
        const val PATH = ".reminders/data.json"
        // Store operations and sync share this lock, including across Vault instances for the same folder.
        private val lock = Any()
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val serializer = ListSerializer(ReminderEntry.serializer())
        fun <T> transaction(block: () -> T): T = synchronized(lock, block)
        fun encode(entries: List<ReminderEntry>): ByteArray = json.encodeToString(serializer, entries).toByteArray()
        fun decode(data: ByteArray): List<ReminderEntry> = json.decodeFromString(serializer, data.toString(Charsets.UTF_8))
    }

    fun entries(): List<ReminderEntry> = synchronized(lock) {
        load()?.let(::decode) ?: emptyList()
    }

    fun items(): List<Reminder> = entries().mapNotNull { it.reminder }

    private fun write(entries: List<ReminderEntry>) {
        store(encode(entries))
    }

    /** Repeated migration is harmless, including after a crash before the old file is removed. */
    fun migrate(old: List<Reminder>, source: String) = synchronized(lock) {
        val current = entries()
        val keys = current.map { it.key }.toSet()
        val imported = old.map { r ->
            val key = r.syncId.ifEmpty { "$source:${r.id}" }
            ReminderEntry(key, r.copy(syncId = key), 0, source)
        }.filterNot { it.key in keys }
        if (imported.isNotEmpty()) write(current + imported)
    }

    fun update(now: Long = System.currentTimeMillis(), change: (List<Reminder>) -> List<Reminder>): List<Reminder> = synchronized(lock) {
        val current = entries()
        val before = current.mapNotNull { it.reminder }
        val hadCustom = before.filter { it.custom != null }.map { it.syncId }.toSet()
        val after = change(before).map {
            when {
                it.syncId.isEmpty() -> it.copy(syncId = UUID.randomUUID().toString())
                // Say the custom repeat has gone, or a merge would take it for lost and put it back.
                it.custom == null && it.syncId in hadCustom -> it.copy(custom = CustomRepeat())
                else -> it
            }
        }
        require(after.map { it.syncId }.distinct().size == after.size) { "A reminder appears twice" }
        val writer = writerId()
        val time = ReminderMerge.nextTime(now, current)
        val wanted = after.associateBy { it.syncId }
        val changed = current.map { entry ->
            val item = wanted[entry.key]
            if (item == entry.reminder) entry else ReminderMerge.edit(entry, item, time, writer)
        } + after.filter { r -> current.none { it.key == r.syncId } }.map { ReminderEntry(it.syncId, it, time, writer) }
        if (changed != current) write(changed)
        after
    }

    /** Merge against the latest local edits, even if they happened during a sync. */
    fun receive(incoming: List<ReminderEntry>, beforeWrite: (List<ReminderEntry>) -> Unit = {}): List<ReminderEntry> = synchronized(lock) {
        val current = entries()
        val merged = ReminderMerge.merge(current, incoming)
        if (merged != current) { beforeWrite(merged); write(merged) }
        merged
    }
}
