package io.github.shoalapps.squill.desktop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.shoalapps.squill.notes.Deck
import io.github.shoalapps.squill.notes.Docx
import io.github.shoalapps.squill.notes.Edit
import io.github.shoalapps.squill.notes.Formatting
import io.github.shoalapps.squill.notes.Library
import io.github.shoalapps.squill.notes.Markdown
import io.github.shoalapps.squill.notes.Note
import io.github.shoalapps.squill.notes.NoteHistory
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import io.github.shoalapps.squill.notes.Choice
import io.github.shoalapps.squill.notes.Links
import io.github.shoalapps.squill.notes.NoteSearch
import io.github.shoalapps.squill.notes.NoteSort
import io.github.shoalapps.squill.notes.NoteStats
import io.github.shoalapps.squill.notes.TextFind
import io.github.shoalapps.squill.notes.WebPage
import io.github.shoalapps.squill.notes.NotesFolder
import io.github.shoalapps.squill.notes.WindowPlace
import kotlinx.coroutines.delay
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI

private val Light = lightColorScheme(primary = Color(0xFF4A4FA3), onPrimary = Color.White, primaryContainer = Color(0xFFE0E0FF), onPrimaryContainer = Color(0xFF05006C), secondaryContainer = Color(0xFFE1E0F9), background = Color(0xFFFBF8FF), surface = Color(0xFFFBF8FF), onSurface = Color(0xFF1B1B21))
private val Dark = darkColorScheme(primary = Color(0xFFBEC2FF), onPrimary = Color(0xFF181C6F), primaryContainer = Color(0xFF313587), onPrimaryContainer = Color(0xFFE0E0FF), secondaryContainer = Color(0xFF424559), background = Color(0xFF131318), surface = Color(0xFF131318), onSurface = Color(0xFFE4E1E9))

private enum class Page(val label: String) { NOTES("Notes"), GRAPH("Graph"), REMINDERS("Reminders"), DEVICES("Devices"), TRASH("Trash") }

/** Where notes live, remembered between runs. */
private object Settings {
    private val file = File(System.getProperty("user.home"), ".config/squill/folder")
    fun folder(): File = runCatching { File(file.readText().trim()) }.getOrNull()?.takeIf { it.isDirectory } ?: NotesFolder.inside(File(System.getProperty("user.home")))
    fun setFolder(f: File) { file.parentFile?.mkdirs(); file.writeText(f.path) }

    private val placeFile = File(file.parentFile, "window")
    /** Where the window was, if there's still a screen there. */
    fun place(): WindowPlace? = runCatching {
        val screens = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.map { it.defaultConfiguration.bounds }.map { WindowPlace(it.x, it.y, it.width, it.height) }
        WindowPlace.read(placeFile.readText())?.on(screens)
    }.getOrNull()
    fun setPlace(p: WindowPlace) { runCatching { placeFile.parentFile?.mkdirs(); placeFile.writeText(p.write()) } }
}

fun main() = application {
    var root by remember { mutableStateOf(Settings.folder()) }
    var closing by remember { mutableStateOf(false) }
    var nextRoot by remember { mutableStateOf<File?>(null) }
    var stuck by remember { mutableStateOf(false) }
    val was = remember { Settings.place() }
    val state = rememberWindowState(
        placement = if (was?.maximised == true) WindowPlacement.Maximized else WindowPlacement.Floating,
        position = if (was == null) WindowPosition.PlatformDefault else WindowPosition(was.x.dp, was.y.dp),
        width = (was?.width ?: 1280).dp, height = (was?.height ?: 820).dp,
    )
    // The size to go back to: while it fills the screen, the window's own size is the screen's.
    var floating by remember { mutableStateOf(was) }
    val keys = remember { Keys() }
    Window(onCloseRequest = { closing = true }, title = "CuttleNotes", state = state, onPreviewKeyEvent = { keys.onKey(it) }) {
        LaunchedEffect(state.placement, state.position, state.size) {
            val at = state.position
            if (state.placement == WindowPlacement.Floating && at.isSpecified) floating = WindowPlace(at.x.value.toInt(), at.y.value.toInt(), state.size.width.value.toInt(), state.size.height.value.toInt())
        }
        val model = remember(root) { Model(root).also { it.start() } }
        DisposableEffect(model) { onDispose { model.stop() } }
        fun leave() {
            stuck = false
            if (closing) {
                floating?.let { Settings.setPlace(it.copy(maximised = state.placement == WindowPlacement.Maximized)) }
                io.github.shoalapps.squill.paint.BrushLibraryFile.afterWrites { javax.swing.SwingUtilities.invokeLater { exitApplication() } }
            } else nextRoot?.let { Settings.setFolder(it); root = it; nextRoot = null }
        }
        fun leaveOnceSaved() = model.afterSaves { if (model.unsaved.value.isNotEmpty() || model.waiting.value.isNotEmpty()) stuck = true else leave() }
        LaunchedEffect(closing, nextRoot) { if (closing || nextRoot != null) leaveOnceSaved() }
        if (stuck) MaterialTheme {
            val clipboard = java.awt.Toolkit.getDefaultToolkit().systemClipboard
            AlertDialog(
                onDismissRequest = {}, title = { Text("Some of your work isn't saved") },
                text = { Text("CuttleNotes couldn't write these to the disk: " + (model.unsaved.value + model.waiting.value).joinToString() + ". Closing now loses those changes. The folder may be full, read-only or locked.") },
                confirmButton = { TextButton(onClick = { stuck = false; model.retrySaves(); leaveOnceSaved() }) { Text("Try again") } },
                dismissButton = {
                    Row {
                        if (model.waiting.value.isNotEmpty()) TextButton(onClick = { runCatching { clipboard.setContents(java.awt.datatransfer.StringSelection(model.unsavedText()), null) } }) { Text("Copy the words") }
                        TextButton(onClick = { stuck = false; closing = false; nextRoot = null }) { Text("Go back") }
                        TextButton(onClick = { leave() }) { Text("Close anyway") }
                    }
                },
            )
        }
        if (closing || nextRoot != null) Text("Saving…")
        else App(model, keys = keys, onChooseFolder = {
            val chooser = javax.swing.JFileChooser(root).apply { fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY; dialogTitle = "Choose a folder for your notes" }
            if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) { nextRoot = chooser.selectedFile }
        })
    }
}

/** The whole app, separate from its window so it can be tested without one. */
@Composable
fun App(model: Model, dark: Boolean = androidx.compose.foundation.isSystemInDarkTheme(), onChooseFolder: () -> Unit = {}, initialOpen: String? = null, initialPage: String = "NOTES", keys: Keys = remember { Keys() }) {
    val scheme: ColorScheme = if (dark) Dark else Light
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize()) {
            var page by remember { mutableStateOf(Page.valueOf(initialPage)) }
            var open by remember { mutableStateOf(initialOpen) }
            val library by model.library.collectAsState()
            val problem by model.problem.collectAsState()
            val locked by model.needsUnlock.collectAsState()
            val encrypted by model.encrypted.collectAsState()
            val notice by model.notice.collectAsState()
            val paintings by model.paintings.collectAsState()
            var folder by remember { mutableStateOf("") }
            var searchAsks by remember { mutableStateOf(0) }
            var switching by remember { mutableStateOf(false) }
            var shortcuts by remember { mutableStateOf(false) }
            val editor = remember { OpenEditor() }
            fun show(path: String) { page = Page.NOTES; open = path }
            fun importFile() {
                val d = FileDialog(null as Frame?, "Import a file", FileDialog.LOAD).apply { isVisible = true }
                val name = d.file
                if (name != null) model.importFile(folder, File(d.directory, name)) { show(it) }
            }
            fun run(command: Command): Boolean {
                if (command.inNote) return page == Page.NOTES && editor.run?.invoke(command) == true
                when (command) {
                    Command.GO_TO -> switching = !switching
                    Command.NEW_NOTE -> model.create(folder, "Untitled") { show(it.path) }
                    Command.TODAY -> model.today { show(it.path) }
                    Command.SEARCH -> { page = Page.NOTES; searchAsks++ }
                    Command.IMPORT -> importFile()
                    Command.NOTES -> page = Page.NOTES
                    Command.GRAPH -> page = Page.GRAPH
                    Command.REMINDERS -> page = Page.REMINDERS
                    Command.DEVICES -> page = Page.DEVICES
                    Command.TRASH -> page = Page.TRASH
                    // What's being typed goes to the disk while it still can.
                    Command.LOCK -> { editor.run?.invoke(Command.SAVE); model.lockNow() }
                    Command.SHORTCUTS -> shortcuts = true
                    else -> return false
                }
                return true
            }
            SideEffect { keys.onKey = { e -> if (locked) false else Command.of(e)?.let(::run) ?: false } }
            if (locked) {
                UnlockPane(model)
                return@Surface
            }
            Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                NavigationRail {
                    Page.entries.forEach { p -> NavigationRailItem(page == p, { page = p }, icon = { Text(when (p) { Page.NOTES -> "✎"; Page.GRAPH -> "◉"; Page.REMINDERS -> "◷"; Page.DEVICES -> "⇄"; Page.TRASH -> "⌫" }) }, label = { Text(p.label) }) }
                }
                when (page) {
                    Page.NOTES -> NotesPage(model, library, open, folder, { folder = it }, searchAsks, editor, ::importFile) { open = it }
                    Page.GRAPH -> GraphPane(library, { node ->
                        val path = node.path
                        page = Page.NOTES
                        if (path != null) open = path else model.create("", node.title) { open = it.path }
                    }, Modifier.weight(1f).fillMaxHeight(), onLink = { from, target, done -> model.linkNotes(from, target, done) }, onUnlink = { from, target -> model.unlink(from, target) }, onCut = { pairs, done -> model.cutLinks(pairs, done) }, onMend = { cuts, done -> model.mendLinks(cuts, done) })
                    Page.REMINDERS -> RemindersPage(model)
                    Page.DEVICES -> DevicesPage(model, onChooseFolder)
                    Page.TRASH -> TrashPage(model, library) { show(it) }
                }
            }
            notice?.let { words ->
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(words, Modifier.weight(1f))
                    TextButton(onClick = { model.clearNotice() }) { Text("Got it") }
                }
            }
            }
            if (switching) {
                val choices = remember(library, paintings, encrypted, editor.run) {
                    fun file(path: String, title: String, inside: String) = Choice(Choice.Kind.FILE, path, title, inside)
                    library.notes.sortedByDescending { it.note.modified }.map { file(it.note.path, it.note.title, it.note.folder) } +
                        library.sketches.map { file(it.path, it.title, it.folder) } + paintings.map { file(it.path, it.title, it.folder) } + library.decks.map { file(it.path, it.title, it.folder) } +
                        Command.entries.filter { it != Command.GO_TO && (!it.inNote || editor.run != null) && (it != Command.LOCK || encrypted) }
                            .map { Choice(Choice.Kind.COMMAND, it.name, it.label, it.chord.orEmpty()) }
                }
                QuickSwitcher(choices, { choice ->
                    switching = false
                    when (choice.kind) {
                        Choice.Kind.FILE -> show(choice.id)
                        Choice.Kind.COMMAND -> run(Command.valueOf(choice.id))
                        Choice.Kind.CREATE -> model.create(folder, choice.id) { show(it.path) }
                    }
                }) { switching = false }
            }
            if (shortcuts) ShortcutSheet { shortcuts = false }
            problem?.let { message ->
                AlertDialog(onDismissRequest = { model.clearProblem() }, title = { Text("Something went wrong") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { model.clearProblem() }) { Text("OK") } })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NotesPage(
    model: Model, library: Library, open: String?, folder: String, onFolder: (String) -> Unit, searchAsks: Int, editor: OpenEditor, onImport: () -> Unit, onOpen: (String?) -> Unit,
) {
    var sort by remember { mutableStateOf(NoteSort.NEWEST) }
    val searchBox = remember { FocusRequester() }
    var searchAnswered by remember { mutableStateOf(0) }
    LaunchedEffect(searchAsks) { if (searchAsks > searchAnswered) { searchAnswered = searchAsks; searchBox.requestFocus() } }
    var tag by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    val paintings by model.paintings.collectAsState()
    val searching = query.isNotBlank() || tag != null
    val search = remember(query) { NoteSearch.of(query) }
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(320.dp).fillMaxHeight().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(query, { query = it }, placeholder = { Text("Search, or try tag: or folder:") }, singleLine = true, modifier = Modifier.fillMaxWidth().focusRequester(searchBox).semantics { contentDescription = "Search your notes" })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { model.create(folder, "Untitled") { onOpen(it.path) } }) { Text("New note") }
                OutlinedButton(onClick = { asking = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) { Text("Folder", maxLines = 1) }
                OutlinedButton(onClick = onImport, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) { Text("Import", maxLines = 1) }
            }
            if (library.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                library.tags.take(24).forEach { t -> FilterChip(t == tag, { tag = if (t == tag) null else t }, label = { Text("#$t") }) }
            }
            TextButton(onClick = { sort = NoteSort.entries[(sort.ordinal + 1) % NoteSort.entries.size] }, modifier = Modifier.semantics { contentDescription = "Sort notes" }) { Text(sort.label) }
            if (folder.isNotEmpty() && !searching) TextButton(onClick = { onFolder(folder.substringBeforeLast('/', "")) }) { Text("← " + folder.substringBeforeLast('/', "All notes").ifEmpty { "All notes" }) }
            LazyColumn(Modifier.weight(1f)) {
                if (!searching) items(library.folders.filter { it.substringBeforeLast('/', "") == folder }, key = { "f$it" }) { f ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onFolder(f) }.padding(10.dp)) { Text("▸ " + f.substringAfterLast('/'), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                val notes = sort.sort(library.notes.filter { info ->
                    when {
                        query.isNotBlank() -> search.matches(info)
                        tag != null -> info.tags.any { it == tag || it.startsWith("$tag/") }
                        else -> info.note.folder == folder
                    }
                })
                items(notes, key = { it.note.path }) { info ->
                    ListRow(info.note.title + if (info.note.pinned) " 📌" else "", remember(info, search) { search.snippet(info.note.body) ?: info.excerpt }, info.note.path == open) { onOpen(info.note.path) }
                }
                fun <T> others(label: String, list: List<T>, path: (T) -> String, title: (T) -> String, f: (T) -> String) {
                    val shown = list.filter { if (query.isNotBlank()) search.matches(title(it), f(it)) else tag == null && f(it) == folder }
                    if (shown.isNotEmpty()) item(key = label) { Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 10.dp, top = 10.dp)) }
                    items(shown, key = { path(it) }) { x -> ListRow(title(x), "", path(x) == open) { onOpen(path(x)) } }
                }
                others("Drawings", library.sketches, { it.path }, { it.title }, { it.folder })
                others("Paintings", paintings, { it.path }, { it.title }, { it.folder })
                others("Presentations", library.decks, { it.path }, { it.title }, { it.folder })
            }
        }
        VerticalDivider()
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when {
                open == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Pick a note, or start a new one", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                open.endsWith(".svg") -> library.sketches.firstOrNull { it.path == open }?.let { s ->
                    Viewer(s.title, null) { androidx.compose.runtime.key(s.path) { SketchEditor(s.sketch, { model.saveSketch(s.path, it) }, Modifier.fillMaxSize(), model.saveFailures.collectAsState().value, { model.keepOtherSketch(s.path, it) }) } }
                }
                open.endsWith(".deck") -> library.decks.firstOrNull { it.path == open }?.let { d ->
                    Viewer(d.title, null) { androidx.compose.runtime.key(d.path) { DeckEditor(d.deck, { model.saveDeck(d.path, it) }, Modifier.fillMaxSize(), model.saveFailures.collectAsState().value, { model.keepOtherDeck(d.path, it) }) } }
                }
                open.endsWith(".ora") -> paintings.firstOrNull { it.path == open }?.let { p ->
                    androidx.compose.runtime.key(p.path) {
                        val loaded by androidx.compose.runtime.produceState<Result<PaintingCopy>?>(null, p.modified, p.size) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                runCatching { OraFile.load(model.vault.readBytes(p.path)) }
                            }
                        }
                        Viewer(p.title, null) {
                            val result = loaded
                            if (result == null) Text("Opening painting…")
                            else result.fold(
                                { PaintingEditor(it, { copy -> model.savePainting(p.path, copy) }, Modifier.fillMaxSize(), model.saveFailures.collectAsState().value, { copy -> model.keepOtherPainting(p.path, copy) }, { snapshot -> model.savePaintingOnLeave(p.path, snapshot) }) },
                                { Text("That painting couldn't be opened: ${it.message}") }
                            )
                        }
                    }
                }
                else -> androidx.compose.runtime.key(open) { NoteEditor(model, library, open, editor, onOpen) { tag = it; query = "" } }
            }
        }
    }
    if (asking) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { asking = false }, title = { Text("New folder") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { model.createFolder(folder, name); asking = false }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ListRow(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent).clickable(onClick = onClick).padding(10.dp)) {
        Text(title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (sub.isNotBlank()) Text(sub.replace('\n', ' '), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Viewer(title: String, hint: String?, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
        if (hint != null) Text(hint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

private enum class View(val label: String) { BOTH("Write and read"), WRITE("Write"), READ("Read") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoteEditor(model: Model, library: Library, path: String, editor: OpenEditor, onOpen: (String?) -> Unit, onTag: (String) -> Unit) {
    val note: Note = library.notes.firstOrNull { it.note.path == path }?.note ?: run {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("That note has gone") }
        return
    }
    // Words from a moment ago that haven't reached the disk yet are newer than the library.
    val opening = remember { model.pendingText(path) ?: note.body }
    var text by remember { mutableStateOf(TextFieldValue(opening)) }
    var saved by remember { mutableStateOf(opening) }
    var name by remember { mutableStateOf(note.title) }
    var view by remember { mutableStateOf(View.BOTH) }
    var finding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(-1) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val writing = rememberScrollState()
    val waiting by model.waiting.collectAsState()
    val unsaved by model.unsaved.collectAsState()
    var showingHistory by remember { mutableStateOf(false) }
    var versions by remember { mutableStateOf(emptyList<NoteHistory.Version>()) }
    var selectedVersion by remember { mutableStateOf<NoteHistory.Version?>(null) }
    var versionText by remember { mutableStateOf<String?>(null) }
    var historyLoading by remember { mutableStateOf(false) }

    fun flush() {
        if (text.text != saved) { val base = saved; saved = text.text; model.saveText(path, base, saved) }
    }
    LaunchedEffect(text.text) { delay(500); flush() }
    // A change from sync or another program, when nothing here is unsaved.
    LaunchedEffect(note.body) {
        if (model.pendingText(path) != null) return@LaunchedEffect
        // Looked up again, as one of our own saves may have landed since this was drawn.
        val now = model.library.value.notes.firstOrNull { it.note.path == path }?.note?.body ?: return@LaunchedEffect
        if (now != saved && text.text == saved) { saved = now; text = TextFieldValue(now, TextRange(text.selection.start.coerceAtMost(now.length))) }
    }
    DisposableEffect(path) { onDispose { flush() } }
    fun format(change: (Edit) -> Edit) {
        val s = text.selection
        val e = change(Edit(text.text, s.min, s.max))
        text = TextFieldValue(e.text, TextRange(e.start, e.end))
    }
    if (showingHistory) AlertDialog(
        onDismissRequest = { showingHistory = false },
        title = { Text("Version history") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).widthIn(min = 400.dp)) {
                if (historyLoading) Text("Loading versions…")
                else if (versions.isEmpty()) Text("No saved versions yet")
                Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                    versions.forEachIndexed { index, version ->
                        TextButton(
                            modifier = Modifier.semantics { contentDescription = "Saved version ${index + 1}" },
                            onClick = {
                                selectedVersion = version
                                versionText = null
                                model.previewVersion(path, version) { if (selectedVersion == version) versionText = it }
                            },
                        ) {
                            Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(version.time)) +
                                if (selectedVersion == version) " (selected)" else "")
                        }
                    }
                }
                if (versions.isNotEmpty()) {
                    HorizontalDivider()
                    if (selectedVersion == null) Text("Choose a version to preview")
                    versionText?.let {
                        Text(it.ifEmpty { "Empty note" }, modifier = Modifier.fillMaxWidth()
                            .heightIn(max = 260.dp).verticalScroll(rememberScrollState())
                            .semantics { contentDescription = "Version preview" })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selectedVersion != null && versionText != null, onClick = {
                selectedVersion?.let { version ->
                    flush()
                    model.restoreVersion(path, version) { restored ->
                        saved = restored.body
                        text = TextFieldValue(restored.body)
                        showingHistory = false
                    }
                }
            }) { Text("Restore") }
        },
        dismissButton = { TextButton(onClick = { showingHistory = false }) { Text("Close") } },
    )
    val c = MaterialTheme.colorScheme
    val resolver = library.resolver
    val known = remember(resolver) { { t: String -> resolver.resolve(t) != null } }
    fun paintingBytes(name: String): ByteArray? {
        val painting = Links.resolveEmbed(name, model.paintings.value.map { it.path }) ?: return null
        return runCatching { model.vault.readBytes(painting) }.getOrNull()
    }
    val actions = remember(path, resolver, library) {
        ReadActions(
            onNote = { target -> flush(); val to = resolver.resolve(target); if (to != null) onOpen(to) else model.create(note.folder, target.substringBefore('#').substringAfterLast('/')) { onOpen(it.path) } },
            onUrl = { url -> if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("mailto:")) runCatching { Desktop.getDesktop().browse(URI(url)) } },
            onTag = onTag,
            onTask = { line -> text = text.copy(text = Markdown.toggleTask(text.text, line)) },
            sketch = { n -> library.sketch(n)?.sketch },
            painting = ::paintingBytes,
        )
    }
    fun history() {
        flush()
        selectedVersion = null
        versionText = null
        versions = emptyList()
        historyLoading = true
        showingHistory = true
        model.noteVersions(path) { versions = it; historyLoading = false }
    }
    fun saveAs(prompt: String, extension: String, write: (String, java.io.OutputStream) -> Unit) {
        val d = FileDialog(null as Frame?, prompt, FileDialog.SAVE).apply { file = "${note.title}.$extension"; isVisible = true }
        val out = d.file ?: return
        val words = text.text
        model.exportTo(File(d.directory, out)) { write(words, it) }
    }
    fun saveAsWord() = saveAs("Save as Word", "docx") { words, out -> Docx.export(words, out) }
    fun saveAsWeb() = saveAs("Save as a web page", "html") { words, out ->
        out.write(WebPage.export(note.title, words, { n -> library.sketch(n)?.sketch }, ::paintingBytes).toByteArray())
    }
    fun pin() { flush(); model.setPinned(path, !note.pinned) }
    fun handle(command: Command): Boolean {
        when (command) {
            Command.FIND -> { if (view == View.READ) view = View.BOTH; finding = true }
            Command.VIEW -> view = if (view == View.READ) View.WRITE else View.READ
            Command.BOLD -> format { Formatting.wrap(it, "**") }
            Command.ITALIC -> format { Formatting.wrap(it, "*") }
            Command.LINK -> format { Formatting.wrap(it, "[[", "]]") }
            Command.SAVE -> flush()
            Command.PIN -> pin()
            Command.HISTORY -> history()
            Command.WORD -> saveAsWord()
            Command.WEB -> saveAsWeb()
            else -> return false
        }
        return true
    }
    val latest by rememberUpdatedState<(Command) -> Boolean>(::handle)
    DisposableEffect(editor) {
        val mine: (Command) -> Boolean = { latest(it) }
        editor.run = mine
        onDispose { if (editor.run === mine) editor.run = null }
    }
    val found = remember(text.text, query, finding) { if (finding) TextFind.matches(text.text, query) else emptyList() }
    LaunchedEffect(query, finding) { at = TextFind.nearest(found, text.selection.min) }
    LaunchedEffect(at, query) {
        val m = found.getOrNull(at) ?: return@LaunchedEffect
        val l = layout ?: return@LaunchedEffect
        if (m.first <= l.layoutInput.text.length) writing.animateScrollTo((l.getLineTop(l.getLineForOffset(m.first)).toInt() - 120).coerceAtLeast(0))
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BasicTextField(
                name, { name = it.replace("\n", " ") }, singleLine = true, cursorBrush = SolidColor(c.primary),
                textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold, color = c.onSurface),
                modifier = Modifier.weight(1f).onPreviewKeyEvent { e ->
                    if (e.type == KeyEventType.KeyDown && e.key == Key.Enter && name.isNotBlank() && name != note.title) {
                        flush(); model.move(path, note.folder, name.trim()) { onOpen(it.path) }; true
                    } else false
                },
            )
            View.entries.forEach { v -> FilterChip(view == v, { view = v }, label = { Text(v.label) }) }
            TextButton(onClick = ::pin) { Text(if (note.pinned) "Unpin" else "Pin") }
            TextButton(onClick = ::saveAsWord) { Text("Word") }
            TextButton(onClick = ::saveAsWeb) { Text("Web page") }
            TextButton(onClick = ::history) { Text("Version history") }
            TextButton(onClick = { flush(); model.trash(path) { onOpen(null) } }) { Text("Delete") }
        }
        if (finding) FindBar(query, { query = it }, at, found.size, { at = TextFind.step(found, at, it) }) { finding = false }
        HorizontalDivider()
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (view != View.READ) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(writing).padding(16.dp)) {
                    val marks = remember(found, at, c) { FoundMarks(found, at, c.tertiaryContainer, c.primaryContainer) }
                    BasicTextField(
                        text, { text = it }, cursorBrush = SolidColor(c.primary), visualTransformation = marks, onTextLayout = { layout = it },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.onSurface, fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                            if (e.type == KeyEventType.KeyDown && e.key == Key.Enter && text.selection.collapsed) {
                                when (val change = Formatting.continueList(text.text, text.selection.start)) {
                                    is Formatting.ListEnter.Continue -> {
                                        val at = text.selection.start
                                        val ins = "\n" + change.mark
                                        text = TextFieldValue(text.text.replaceRange(at, at, ins), TextRange(at + ins.length)); true
                                    }
                                    is Formatting.ListEnter.End -> {
                                        val at = text.selection.start
                                        text = TextFieldValue(text.text.removeRange(change.lineStart, at), TextRange(change.lineStart)); true
                                    }
                                    null -> false
                                }
                            } else false
                        },
                    )
                }
            }
            if (view == View.BOTH) VerticalDivider()
            if (view != View.WRITE) {
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(20.dp)) {
                    Column(Modifier.widthIn(max = 760.dp)) {
                        MarkdownPane(text.text, actions, known, Modifier.fillMaxWidth())
                        val links = library.backlinks(path)
                        if (links.isNotEmpty()) {
                            Spacer(Modifier.height(24.dp)); HorizontalDivider()
                            Text(if (links.size == 1) "1 note links here" else "${links.size} notes link here", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                            links.forEach { l -> ListRow(l.note.title, l.excerpt, false) { flush(); onOpen(l.note.path) } }
                        }
                    }
                }
            }
        }
        val stats = remember(text.text) { NoteStats.of(text.text) }
        val state = when {
            path in unsaved -> "Not saved yet, still trying"
            path in waiting || text.text != saved -> "Saving…"
            else -> "Saved"
        }
        HorizontalDivider()
        Text(
            "${stats.label}   $state   F1 for keyboard shortcuts",
            style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}

/** Shows where the words being looked for are, with the one you're at standing out. */
private class FoundMarks(private val found: List<IntRange>, private val at: Int, private val some: Color, private val current: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (found.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val marked = AnnotatedString.Builder(text)
        found.forEachIndexed { i, m -> if (m.last < text.length) marked.addStyle(SpanStyle(background = if (i == at) current else some), m.first, m.last + 1) }
        return TransformedText(marked.toAnnotatedString(), OffsetMapping.Identity)
    }
}

@Composable
private fun FindBar(query: String, onQuery: (String) -> Unit, at: Int, count: Int, onStep: (Int) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            query, onQuery, singleLine = true, placeholder = { Text("Find in this note") },
            modifier = Modifier.width(320.dp).focusRequester(focus).semantics { contentDescription = "Find in this note" }.onPreviewKeyEvent { e ->
                val pressed = e.type == KeyEventType.KeyDown
                when (e.key) {
                    Key.Enter, Key.NumPadEnter -> { if (pressed) onStep(if (e.isShiftPressed) -1 else 1); true }
                    Key.Escape -> { if (pressed) onClose(); true }
                    else -> false
                }
            },
        )
        Text(if (query.isEmpty()) "" else if (count == 0) "Not found" else "${at + 1} of $count", style = MaterialTheme.typography.labelLarge)
        TextButton(enabled = count > 0, onClick = { onStep(-1) }) { Text("Previous") }
        TextButton(enabled = count > 0, onClick = { onStep(1) }) { Text("Next") }
        TextButton(onClick = onClose) { Text("Done") }
    }
}

@Composable
private fun DevicesPage(model: Model, onChooseFolder: () -> Unit) {
    val peers by model.peerList.collectAsState()
    val code by model.pairingCode.collectAsState()
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).widthIn(max = 720.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Devices", style = MaterialTheme.typography.headlineSmall)
        Text("Your phone syncs directly with this computer over your own network, encrypted. There's no account and no cloud, and both need CuttleNotes open. If you edit the same note in both places before they sync, both versions are kept.", color = c.onSurfaceVariant)
        val current = code
        if (current == null) Button(onClick = { model.beginPairing() }) { Text("Pair a device") }
        else Surface(color = c.secondaryContainer, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("On your phone, open CuttleNotes, go to Settings, then Sync with your computer, and type:")
                Text(current, style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                Text("If it doesn't find this computer, its address is: " + model.addresses().joinToString("  or  ").ifEmpty { "unknown" }, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { model.endPairing() }) { Text("Cancel") }
            }
        }
        LaunchedEffect(peers.size) { if (code != null && peers.isNotEmpty()) model.endPairing() }
        EncryptSection(model)
        if (peers.isEmpty()) Text("Nothing paired yet.", color = c.onSurfaceVariant)
        peers.forEach { p ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontWeight = FontWeight.SemiBold)
                    Text(if (p.lastSync == 0L) "Not synced yet" else "Last synced " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(p.lastSync)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                TextButton(onClick = { model.forget(p) }) { Text("Forget") }
            }
        }
        HorizontalDivider()
        Text("Your notes are ordinary files in this folder, so other Markdown apps can open it too:", color = c.onSurfaceVariant)
        Text(model.root.path, fontFamily = FontFamily.Monospace)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { runCatching { Desktop.getDesktop().open(model.root) } }) { Text("Open folder") }
            OutlinedButton(onClick = onChooseFolder) { Text("Choose another folder") }
        }
    }
}
