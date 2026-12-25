package io.github.shoalapps.squill.desktop

import io.github.shoalapps.squill.Reminder
import io.github.shoalapps.squill.notes.GraphNode
import io.github.shoalapps.squill.notes.LinkCut
import io.github.shoalapps.squill.notes.cutLinks
import io.github.shoalapps.squill.notes.mendLinks
import io.github.shoalapps.squill.reminders.ReminderStore

import io.github.shoalapps.squill.notes.Deck
import io.github.shoalapps.squill.notes.DeckInfo
import io.github.shoalapps.squill.notes.Docx
import io.github.shoalapps.squill.notes.Library
import io.github.shoalapps.squill.notes.Links
import io.github.shoalapps.squill.notes.LockedNotes
import io.github.shoalapps.squill.notes.Markdown
import io.github.shoalapps.squill.notes.Note
import io.github.shoalapps.squill.notes.NoteDrafts
import io.github.shoalapps.squill.notes.NoteInfo
import io.github.shoalapps.squill.notes.NoteHistory
import io.github.shoalapps.squill.notes.NoteFile
import io.github.shoalapps.squill.notes.PasswordKey
import io.github.shoalapps.squill.notes.Pptx
import io.github.shoalapps.squill.notes.Sketch
import io.github.shoalapps.squill.notes.SketchInfo
import io.github.shoalapps.squill.notes.Vault
import io.github.shoalapps.squill.notes.VaultException
import io.github.shoalapps.squill.sync.Peer
import io.github.shoalapps.squill.sync.PeerStore
import io.github.shoalapps.squill.sync.SyncCrypto
import io.github.shoalapps.squill.sync.SyncProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.time.LocalDate
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit

/** A painting on disk; its picture is decoded when shown. */
data class PaintingFile(val path: String, val modified: Long, val size: Long) {
    val title: String get() = path.substringAfterLast('/').removeSuffix(".ora")
    val folder: String get() = path.substringBeforeLast('/', "")
}

/** The desktop's view of a folder of notes. The folder is the truth: edits from other programs turn up here too. */
class Model(val root: File, private val hosting: Boolean = true, private val deviceName: String = hostName()) {
    val vault = Vault(root)
    val reminderStore = ReminderStore(vault)
    private val _reminders = MutableStateFlow<List<Reminder>>(emptyList())
    val reminders: StateFlow<List<Reminder>> = _reminders.asStateFlow()
    fun changeReminders(change: (List<Reminder>) -> List<Reminder>) =
        background({ result -> result.onFailure { _problem.value = it.message } }) {
            reminderStore.update(change = change)
            reloadNow()
        }
    val peers = PeerStore(root)
    private val lock = Any()
    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "squill-files").apply { isDaemon = true } }
    private var server: SyncProtocol.Server? = null

    private val _library = MutableStateFlow(Library())
    val library: StateFlow<Library> = _library.asStateFlow()
    private val _paintings = MutableStateFlow<List<PaintingFile>>(emptyList())
    val paintings: StateFlow<List<PaintingFile>> = _paintings.asStateFlow()
    private val _peerList = MutableStateFlow(peers.peers())
    val peerList: StateFlow<List<Peer>> = _peerList.asStateFlow()
    private val _pairingCode = MutableStateFlow<String?>(null)
    val pairingCode: StateFlow<String?> = _pairingCode.asStateFlow()
    private val _problem = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = _problem.asStateFlow()
    fun clearProblem() { _problem.value = null }
    fun warn(message: String) { _problem.value = message }
    private val _notice = MutableStateFlow<String?>(null)
    /** Something worth knowing that doesn't need to stop anyone. */
    val notice: StateFlow<String?> = _notice.asStateFlow()
    fun clearNotice() { _notice.value = null }

    private val drafts = NoteDrafts(vault)
    /** A drawing, painting or presentation whose save failed, and how its file looked at the time. */
    private class Held(val stamp: Pair<Long, Long>?, val write: () -> Unit)
    private val held = LinkedHashMap<String, Held>()
    private val _unsaved = MutableStateFlow<Set<String>>(emptySet())
    /** Files whose last save didn't work. What was in them is still held here, and tried again. */
    val unsaved: StateFlow<Set<String>> = _unsaved.asStateFlow()
    private val _waiting = MutableStateFlow<Set<String>>(emptySet())
    /** Notes with words still on their way to the disk. */
    val waiting: StateFlow<Set<String>> = _waiting.asStateFlow()
    private fun publishWaiting() = synchronized(drafts) { _waiting.value = drafts.waiting() }
    /** Every word that isn't on disk, for saving somewhere else by hand. */
    fun unsavedText(): String = drafts.waiting().mapNotNull { path -> drafts.pending(path)?.let { titleOf(path) + "\n\n" + it } }.joinToString("\n\n\n")

    private var known = HashMap<String, NoteInfo>()
    private var knownSketches = HashMap<String, SketchInfo>()
    private var knownDecks = HashMap<String, DeckInfo>()
    private var lastStamp = 0L

    private val keyFile = File(root, LockedNotes.ALL_NOTES_KEY)
    private val _needsUnlock = MutableStateFlow(keyFile.exists())
    /** True while this folder is encrypted and its password hasn't been given. */
    val needsUnlock: StateFlow<Boolean> = _needsUnlock.asStateFlow()
    private val _encrypted = MutableStateFlow(keyFile.exists())
    val encrypted: StateFlow<Boolean> = _encrypted.asStateFlow()

    fun start() {
        worker.scheduleWithFixedDelay({
            if (!_needsUnlock.value) {
                runCatching { reloadIfChanged() }
                drafts.waiting().forEach(::writeDraft)
            }
        }, 2, 2, TimeUnit.SECONDS)
        if (!_needsUnlock.value) open()
    }

    /** Nothing is read, and no device can connect, until the folder can actually be opened. */
    private fun open() {
        reloadNow()
        if (hosting) runCatching {
            server = SyncProtocol.Server(vault, peers, deviceName, lock = lock).also {
                it.onChange = { _peerList.value = peers.peers(); worker.execute { runCatching { reloadNow() } } }
                it.start()
            }
        }.onFailure { _problem.value = "Sync couldn't start, so devices can't connect: ${it.message}" }
    }

    private fun <T> background(onDone: (Result<T>) -> Unit, block: () -> T) {
        worker.execute {
            val result = runCatching { synchronized(lock) { block() } }
            javax.swing.SwingUtilities.invokeLater { onDone(result) }
        }
    }

    fun unlock(password: String, onDone: (Boolean) -> Unit) = background({ onDone(it.isSuccess) }) {
        vault.cipher = PasswordKey.unlock(keyFile, password)
        runCatching { vault.finishSealing() }
        _needsUnlock.value = false
        open()
        if (_unsaved.value.isNotEmpty()) retrySaves()
    }

    /** Forgets the key and everything read with it, and stops devices connecting. Saves already asked for go first. */
    fun lockNow(onDone: () -> Unit = {}) {
        if (!keyFile.exists()) { onDone(); return }
        worker.execute {
            synchronized(lock) {
                runCatching { server?.close() }
                server = null
                vault.cipher = null
                known = HashMap(); knownSketches = HashMap(); knownDecks = HashMap()
                _library.value = Library()
                _paintings.value = emptyList()
                _reminders.value = emptyList()
                _needsUnlock.value = true
            }
            javax.swing.SwingUtilities.invokeLater(onDone)
        }
    }

    /** Seals everything here under this computer's own password. Notes reach it from phones over the sealed link. */
    fun encrypt(password: String, onDone: (Result<Unit>) -> Unit) = background(onDone) {
        if (keyFile.exists()) throw VaultException("This folder is already encrypted")
        val key = PasswordKey.create(keyFile, password)
        try {
            vault.convert(key)
        } catch (e: Exception) {
            // Nothing was sealed unless the vault took the key, and then the key has to stay.
            if (vault.cipher == null) keyFile.delete() else _encrypted.value = true
            throw e
        }
        _encrypted.value = true
        reloadNow()
    }

    fun decrypt(password: String, onDone: (Result<Unit>) -> Unit) = background(onDone) {
        PasswordKey.unlock(keyFile, password)
        vault.convert(null)
        keyFile.delete()
        _encrypted.value = false
        reloadNow()
    }

    fun stop() {
        runCatching { server?.close() }
        worker.shutdown()
    }

    private var remindersFailed = false

    /** Reminders that can't be read mustn't take the notes down with them. */
    private fun readReminders() {
        runCatching { reminderStore.items() }
            .onSuccess { _reminders.value = it; remindersFailed = false }
            .onFailure { if (!remindersFailed) _problem.value = "Your reminders couldn't be read: ${it.message}"; remindersFailed = true }
    }

    private fun reloadIfChanged() {
        readReminders()
        val stats = vault.stats()
        val stamp = stats.fold(stats.size.toLong()) { h, s -> h * 31 + s.path.hashCode() + s.modified + s.size }
        if (stamp != lastStamp) reloadNow()
    }

    /** Re-reads only what's changed. */
    fun reloadNow() = synchronized(lock) {
        readReminders()
        var missed = false
        val stats = vault.stats()
        lastStamp = stats.fold(stats.size.toLong()) { h, s -> h * 31 + s.path.hashCode() + s.modified + s.size }
        val notes = HashMap<String, NoteInfo>(stats.size * 2)
        val sketches = HashMap<String, SketchInfo>()
        val decks = HashMap<String, DeckInfo>()
        val paintings = mutableListOf<PaintingFile>()
        stats.forEach { s ->
            val lower = s.path.lowercase()
            when {
                lower.endsWith(".ora") -> paintings += PaintingFile(s.path, s.modified, s.size)
                lower.endsWith(".deck") -> {
                    val old = knownDecks[s.path]
                    if (old != null && old.modified == s.modified && old.size == s.size) decks[s.path] = old
                    else runCatching { Deck.parse(vault.readText(s.path)) }.getOrNull()?.let { decks[s.path] = DeckInfo(s.path, s.modified, s.size, it) }
                }
                lower.endsWith(".svg") -> {
                    val old = knownSketches[s.path]
                    if (old != null && old.modified == s.modified && old.size == s.size) sketches[s.path] = old
                    else runCatching { Sketch.parse(vault.readText(s.path)) }.getOrNull()?.let { sketches[s.path] = SketchInfo(s.path, s.modified, s.size, it) }
                }
                else -> {
                    val old = known[s.path]
                    if (old != null && old.note.modified == s.modified && old.size == s.size) notes[s.path] = old
                    else runCatching { notes[s.path] = describe(vault.read(s.path), s.size) }.onFailure {
                        // Another program may have it open just now. It hasn't gone, so it stays and is read again soon.
                        missed = true
                        if (old != null) notes[s.path] = old
                    }
                }
            }
        }
        if (missed) lastStamp = 0L
        known = notes; knownSketches = sketches; knownDecks = decks
        val trash = runCatching { vault.trashed() }.getOrElse { _library.value.trash }
        _library.value = Library(notes.values.toList(), vault.folders(), trash, sketches.values.toList(), decks.values.toList())
        _paintings.value = paintings.sortedByDescending { it.modified }
    }

    private fun describe(note: Note, size: Long): NoteInfo {
        val (links, tags) = Links.scan(note.body)
        val (done, tasks) = Markdown.taskCount(note.body)
        return NoteInfo(note, links, tags, Markdown.excerpt(note.body), done, tasks, size)
    }

    /** After [stop] there's no worker left, but the last words of an editor still have to go somewhere. */
    private fun queue(block: () -> Unit) {
        try { worker.execute(block) } catch (_: RejectedExecutionException) { block() }
    }

    /**
     * Saves a note's text soon, on the file thread. [base] is the text it was typed over: if the file
     * says something else by now, both versions are kept. The words are held until they're on disk.
     */
    fun saveText(path: String, base: String, body: String) {
        drafts.put(path, base, body)
        publishWaiting()
        queue { writeDraft(path) }
    }

    /** Text typed into a note that hasn't reached the disk yet. */
    fun pendingText(path: String): String? = drafts.pending(path)

    private fun writeDraft(path: String) {
        runCatching { synchronized(lock) { drafts.write(path, ::show) } }
            .onSuccess { _unsaved.value = _unsaved.value - path }
            .onFailure {
                // Said once, not every two seconds while it keeps being tried.
                if (path !in _unsaved.value) _problem.value = "\"${titleOf(path)}\" couldn't be saved: ${it.message}. Your words are still here, and CuttleNotes will keep trying."
                _unsaved.value = _unsaved.value + path
            }
        publishWaiting()
    }

    /** Puts what was just written in the library straight away, so opening the note again can't show old words. */
    private fun show(outcome: NoteDrafts.Outcome) {
        val written = when (outcome) {
            is NoteDrafts.Outcome.Saved -> listOf(outcome.note)
            is NoteDrafts.Outcome.KeptBoth -> listOf(outcome.note, outcome.other).also { _notice.value = "\"${outcome.note.title}\" was changed somewhere else too. That version is in \"${outcome.other.title}\"." }
            is NoteDrafts.Outcome.Recovered -> listOf(outcome.note).also { _notice.value = "The note you were writing was deleted somewhere else, so your words are in \"${outcome.note.title}\"." }
            NoteDrafts.Outcome.Dropped, NoteDrafts.Outcome.Nothing -> return
        }
        written.forEach { known[it.path] = describe(it, vault.file(it.path).length()) }
        _library.value = _library.value.copy(notes = known.values.toList())
    }

    private fun titleOf(path: String) = path.substringAfterLast('/').substringBeforeLast('.')

    private fun <T> act(onDone: (T) -> Unit = {}, onFailed: () -> Unit = {}, block: () -> T) {
        queue {
            runCatching { synchronized(lock) { block() } }.onSuccess {
                runCatching { reloadNow() }
                javax.swing.SwingUtilities.invokeLater { onDone(it) }
            }.onFailure { onFailed(); _problem.value = (it as? VaultException)?.message ?: "That didn't work: ${it.message}" }
        }
    }

    fun create(folder: String, name: String, body: String = "", onDone: (Note) -> Unit = {}) = act(onDone) { vault.create(folder, name, body).also { drafts.appeared(it.path) } }

    /** Today's note, made if it isn't there yet. The phone keeps its own in the same place. */
    fun today(onDone: (Note) -> Unit) = act(onDone) {
        val name = LocalDate.now().toString()
        if (vault.exists("Daily/$name.md")) vault.read("Daily/$name.md") else vault.create("Daily", name).also { drafts.appeared(it.path) }
    }

    /** Brings in a Word, PowerPoint, Markdown or text file, and says where it went. */
    fun importFile(folder: String, file: File, onDone: (String) -> Unit) = act(onDone) {
        val name = file.nameWithoutExtension
        try {
            when (file.extension.lowercase()) {
                "docx" -> vault.create(folder, name, file.inputStream().use { Docx.import(it) }).path
                "pptx" -> vault.createDeck(folder, name, file.inputStream().use { Pptx.import(it) })
                "md", "markdown" -> file.readBytes().let { bytes -> vault.createFile(folder, name, "md") { it.write(bytes) } }
                "txt" -> vault.create(folder, name, file.readText()).path
                else -> throw VaultException("CuttleNotes can bring in Word, PowerPoint, Markdown and text files")
            }.also { drafts.appeared(it) }
        } catch (e: VaultException) { throw e } catch (e: Exception) { throw VaultException("${file.name} couldn't be read, so nothing was brought in: ${e.message}") }
    }

    /** Writes a copy for another program. It's made in full first, so a failure can't leave half a file. */
    fun exportTo(file: File, write: (OutputStream) -> Unit) = background({ result ->
        result.onSuccess { _notice.value = "Saved ${file.name}" }.onFailure { _problem.value = "${file.name} couldn't be saved: ${it.message}" }
    }) {
        val bytes = java.io.ByteArrayOutputStream().also(write).toByteArray()
        file.writeBytes(bytes)
    }

    fun noteVersions(path: String, onDone: (List<NoteHistory.Version>) -> Unit) = background({ result ->
        result.onFailure { _problem.value = "Couldn't read version history" }
        onDone(result.getOrDefault(emptyList()))
    }) { vault.history.list(path) }
    fun previewVersion(path: String, version: NoteHistory.Version, onDone: (String) -> Unit) =
        background({ result ->
            result.onSuccess(onDone).onFailure { _problem.value = "Couldn't read that version" }
        }) { NoteFile.read(vault.history.read(path, version)).first }
    fun restoreVersion(path: String, version: NoteHistory.Version, onDone: (Note) -> Unit) =
        act(onDone) { vault.history.restore(path, version) }

    fun createFolder(parent: String, name: String) = act<Any> { vault.createFolder(parent, name) }
    fun move(path: String, folder: String, name: String, onDone: (Note) -> Unit = {}) = act(onDone) { vault.move(path, folder, name).also { drafts.moved(path, it.path) } }
    fun trash(path: String, onDone: () -> Unit = {}) = act<Unit>({ onDone() }) { vault.trash(path); drafts.deleted(path) }
    fun restore(path: String, onDone: (String) -> Unit = {}) = act(onDone) { vault.restore(path).path.also { drafts.appeared(it) } }
    fun deleteForever(path: String) = act<Unit> { vault.deleteForever(path) }
    fun emptyTrash() = act<Unit> { vault.emptyTrash() }

    /** Only the pin changes: the text and colour are whatever's on disk by then. */
    fun setPinned(path: String, pinned: Boolean) = act<Unit> { val note = vault.read(path); vault.save(path, note.body, pinned, note.colour) }

    /** Adds a link from one note to another, and says whether that changed anything. */
    fun linkNotes(fromPath: String, target: String, onDone: (Boolean) -> Unit = {}) = act(onDone) {
        val note = vault.read(fromPath)
        val updated = Links.addLink(note.body, target, Links.Resolver(vault.stats().map { it.path }.filter { it.endsWith(".md") }))
        if (updated != note.body) vault.save(fromPath, updated, note.pinned, note.colour)
        updated != note.body
    }

    /** Cuts the links between each pair of notes, and hands back what's needed to undo it. */
    fun cutLinks(pairs: List<Pair<GraphNode, GraphNode>>, onDone: (List<LinkCut>) -> Unit) = act(onDone) { vault.cutLinks(pairs) }
    fun mendLinks(cuts: List<LinkCut>, onDone: (Boolean) -> Unit) = act(onDone) { vault.mendLinks(cuts) }

    fun unlink(fromPath: String, target: String) = act<Unit> {
        val note = vault.read(fromPath)
        val updated = Links.removeLink(note.body, target)
        if (updated != note.body) vault.save(fromPath, updated, note.pinned, note.colour)
    }

    private val _saveFailures = MutableStateFlow(0)
    /** Goes up whenever an editor's save didn't reach the disk. */
    val saveFailures: StateFlow<Int> = _saveFailures.asStateFlow()

    private fun saving(block: () -> Unit) = act<Unit>(onFailed = { _saveFailures.value++ }) { block() }

    private fun stamp(path: String): Pair<Long, Long>? = vault.file(path).takeIf { it.exists() }?.let { it.lastModified() to it.length() }

    /**
     * Runs a save, holding on to it if it fails. [seen] is how the file looked when it was last read:
     * a version that has arrived since, too recently for the editor to know, is kept beside this one.
     */
    private fun keeping(path: String, seen: Pair<Long, Long>?, write: () -> Unit) {
        val now = stamp(path)
        try {
            if (seen != null && now != null && now != seen) {
                val (folder, name) = besideIt(path)
                val theirs = vault.readBytes(path)
                val other = vault.createFile(folder, name, path.substringAfterLast('.')) { it.write(theirs) }
                _notice.value = "\"${titleOf(path)}\" was changed somewhere else too. That version is in \"${titleOf(other)}\"."
            }
            write()
            held.remove(path)
            _unsaved.value = _unsaved.value - path
        } catch (e: Exception) {
            held[path] = Held(stamp(path), write)
            _unsaved.value = _unsaved.value + path
            throw e
        }
    }

    private fun seenPainting(path: String) = _paintings.value.firstOrNull { it.path == path }?.let { it.modified to it.size }

    /** Tries everything that hasn't reached the disk again. */
    fun retrySaves() = queue {
        drafts.waiting().forEach(::writeDraft)
        synchronized(lock) { held.toMap().forEach { (path, h) -> runCatching { keeping(path, h.stamp, h.write) } } }
        runCatching { reloadNow() }
    }

    /** Queued immediately on leaving; the painting worker supplies the final snapshot. */
    fun savePaintingOnLeave(path: String, snapshot: () -> PaintingCopy?) = saving {
        snapshot()?.let { copy -> keeping(path, seenPainting(path)) { if (vault.exists(path)) vault.writeFile(path) { OraFile.save(copy, it) } } }
    }

    /** Runs after the editor's final writes, without blocking the window. */
    fun afterSaves(onDone: () -> Unit) { queue { javax.swing.SwingUtilities.invokeLater(onDone) } }

    fun savePainting(path: String, copy: PaintingCopy) = saving {
        keeping(path, seenPainting(path)) { if (vault.exists(path)) vault.writeFile(path) { OraFile.save(copy, it) } }
    }

    fun keepOtherPainting(path: String, copy: PaintingCopy) = act<Unit> {
        val (folder, name) = besideIt(path)
        vault.createFile(folder, name, "ora") { output -> copy.originalBytes?.let { output.write(it) } ?: OraFile.save(copy, output) }
    }

    fun saveSketch(path: String, sketch: Sketch) = saving {
        keeping(path, knownSketches[path]?.let { it.modified to it.size }) { if (vault.exists(path)) vault.saveSketch(path, sketch) }
    }

    private fun besideIt(path: String) = path.substringBeforeLast('/', "") to path.substringAfterLast('/').substringBeforeLast('.') + " (from another device)"

    /** A drawing changed elsewhere while it was being edited here. Nothing's lost: it goes beside this one. */
    fun keepOtherSketch(path: String, sketch: Sketch) = act<Unit> { val (folder, name) = besideIt(path); vault.createSketch(folder, name, sketch) }

    fun keepOtherDeck(path: String, deck: Deck) = act<Unit> { val (folder, name) = besideIt(path); vault.createDeck(folder, name, deck) }

    fun saveDeck(path: String, deck: Deck) = saving {
        keeping(path, knownDecks[path]?.let { it.modified to it.size }) { if (vault.exists(path)) vault.saveDeck(path, deck) }
    }

    /** Saved before this returns, over whatever's there. Skipped if the note has gone. */
    fun saveNow(path: String, body: String, pinned: Boolean, colour: String?) {
        synchronized(lock) { if (vault.exists(path)) vault.save(path, body, pinned, colour) }
    }

    fun beginPairing() {
        if (hosting && server == null) { _problem.value = "Devices can't connect just now, because sync couldn't start. Close any other copy of CuttleNotes, then open this one again."; return }
        val code = SyncCrypto.pairingCode()
        server?.allowPairing(code)
        _pairingCode.value = code
    }

    fun endPairing() { server?.allowPairing(null); _pairingCode.value = null }

    fun forget(peer: Peer) { peers.remove(peer.id); _peerList.value = peers.peers() }

    /** Where a phone can reach this computer. */
    fun addresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
    }.getOrDefault(emptyList())
}

fun hostName(): String = runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()?.takeIf { it.isNotBlank() } ?: System.getProperty("user.name") ?: "Computer"
