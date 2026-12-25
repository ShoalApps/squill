@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package io.github.shoalapps.squill.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.shoalapps.squill.Prefs
import io.github.shoalapps.squill.R
import io.github.shoalapps.squill.focusWhenShown
import kotlinx.coroutines.launch

/** How many of a note's tasks can be ticked from its card. The rest are a tap away. */
private const val CARD_TASKS = 5

/** What a dialog on this screen is asking for. */
private sealed interface Ask {
    data object NewFolder : Ask
    data class RenameFolder(val path: String) : Ask
    data class RenameNote(val note: Note) : Ask
    data class Colour(val paths: Set<String>, val current: String?) : Ask
    data class Move(val paths: Set<String>, val current: String) : Ask
    data object Sort : Ask
}

@Composable
fun NotesScreen(
    vm: NotesViewModel,
    folder: String,
    tag: String?,
    openPath: String?,
    onFolder: (String) -> Unit,
    onTag: (String?) -> Unit,
    onOpen: (String) -> Unit,
    onBeforeChange: (String) -> Unit,
    onTrash: () -> Unit,
    onSettings: () -> Unit,
    onLocked: () -> Unit = {},
) {
    val library by vm.library.collectAsState()
    val problem by vm.problem.collectAsState()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var newMenu by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    // The paths of everything selected. Holding a card starts it, and it ends when nothing is left.
    var chosen by rememberSaveable(folder, tag, saver = pathsSaver) { mutableStateOf(emptySet<String>()) }
    var folderMenu by remember { mutableStateOf<String?>(null) }
    val snackbars = remember { SnackbarHostState() }
    LaunchedEffect(problem) {
        problem?.let { snackbars.showSnackbar(it); vm.clearProblem() }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val importOffice = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importOffice(context, uri, folder) { result ->
            result.onSuccess { onOpen(it) }
            result.onFailure { android.widget.Toast.makeText(context, it.message ?: "That file couldn't be opened", android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    if (searching) BackHandler { searching = false; query = "" }
    else if (tag != null) BackHandler { onTag(null) }
    else if (folder.isNotEmpty()) BackHandler { onFolder(folder.substringBeforeLast('/', "")) }

    var sort by remember { mutableStateOf(NoteSort.of(Prefs.noteSort(context))) }
    val search = remember(query) { NoteSearch.of(query) }
    val filtering = query.isNotBlank() || tag != null
    val shown = sort.sort(library.notes.filter { info ->
        when {
            query.isNotBlank() -> search.matches(info)
            tag != null -> info.tags.any { it == tag || it.startsWith("$tag/") }
            else -> info.note.folder == folder
        }
    })
    val subfolders = if (filtering) emptyList() else library.folders.filter { it.substringBeforeLast('/', "") == folder }
    val drawings = library.sketches.filter { s ->
        when {
            query.isNotBlank() -> search.matches(s.title, s.folder)
            tag != null -> false
            else -> s.folder == folder
        }
    }.sortedByDescending { it.modified }
    val presentations = library.decks.filter { d ->
        when {
            query.isNotBlank() -> search.matches(d.title, d.folder)
            tag != null -> false
            else -> d.folder == folder
        }
    }.sortedByDescending { it.modified }
    val artworks = library.paintings.filter { d ->
        when {
            query.isNotBlank() -> search.matches(d.title, d.folder)
            tag != null -> false
            else -> d.folder == folder
        }
    }.sortedByDescending { it.modified }
    val here = remember(shown, drawings, artworks, presentations) { (shown.map { it.note.path } + drawings.map { it.path } + artworks.map { it.path } + presentations.map { it.path }).toSet() }
    // Something deleted, renamed or searched away isn't selected any more, or it would be acted on unseen.
    val selected = chosen intersect here
    val selecting = selected.isNotEmpty()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun toggle(path: String) { chosen = if (path in selected) selected - path else selected + path }
    fun hold(path: String) { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); toggle(path) }
    fun tap(path: String) { if (selecting) toggle(path) else onOpen(path) }
    if (selecting) BackHandler { chosen = emptySet() }
    val pinned = shown.filter { it.note.pinned }
    val others = shown.filterNot { it.note.pinned }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbars) },
        topBar = {
            if (selecting) SelectionBar(
                library, selected, all = selected.size == here.size,
                onClear = { chosen = emptySet() },
                onAll = { chosen = if (selected.size == here.size) emptySet() else here },
                onDelete = {
                    val paths = selected
                    paths.forEach(onBeforeChange)
                    chosen = emptySet()
                    vm.trashAll(paths) { binned ->
                        if (binned.isNotEmpty()) scope.launch {
                            snackbars.currentSnackbarData?.dismiss()
                            val words = if (binned.size == 1) "Moved to the trash" else "${binned.size} items moved to the trash"
                            if (snackbars.showSnackbar(words, actionLabel = "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.restoreAll(binned)
                        }
                    }
                },
                onPin = { notes, pin -> notes.forEach(onBeforeChange); vm.pinAll(notes, pin); chosen = emptySet() },
                onAsk = { selected.forEach(onBeforeChange); ask = it },
            ) else TopAppBar(
                navigationIcon = {
                    when {
                        searching -> IconButton(onClick = { searching = false; query = "" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search") }
                        tag != null -> IconButton(onClick = { onTag(null) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                        folder.isNotEmpty() -> IconButton(onClick = { onFolder(folder.substringBeforeLast('/', "")) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                    }
                },
                title = {
                    if (searching) {
                        OutlinedTextField(query, { query = it }, placeholder = { Text("Search your notes") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(end = 8.dp).focusWhenShown())
                    } else if (tag == null && folder.isEmpty()) {
                        Surface(
                            onClick = { searching = true }, shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().padding(end = 4.dp).semantics { contentDescription = "Search" },
                        ) {
                            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Search your notes", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    } else {
                        Text(tag?.let { "#$it" } ?: folder.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                actions = {
                    if (searching) {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, contentDescription = "Clear search") }
                    } else {
                        if (tag != null || folder.isNotEmpty()) IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, contentDescription = "Search") }
                        IconButton(onClick = { vm.today { onOpen(it.path) } }) { Icon(painterResource(R.drawable.ic_today), contentDescription = "Today's note") }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem({ Text("Open a file") }, onClick = { menu = false; runCatching { importOffice.launch(arrayOf("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.presentationml.presentation", "image/*", "application/zip", "application/octet-stream")) } })
                                DropdownMenuItem({ Text("New folder") }, onClick = { menu = false; ask = Ask.NewFolder }, leadingIcon = { Icon(painterResource(R.drawable.ic_folder), null) })
                                DropdownMenuItem({ Text("Sort notes") }, onClick = { menu = false; ask = Ask.Sort })
                                DropdownMenuItem({ Text("Locked notes") }, onClick = { menu = false; onLocked() }, leadingIcon = { Icon(painterResource(R.drawable.ic_lock), null) })
                                val trashed = library.trash.size
                                DropdownMenuItem({ Text(if (trashed == 0) "Trash" else "Trash ($trashed)") }, onClick = { menu = false; onTrash() })
                                DropdownMenuItem({ Text("Settings") }, onClick = { menu = false; onSettings() }, leadingIcon = { Icon(Icons.Default.Settings, null) })
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!selecting) Box {
                ExtendedFloatingActionButton(
                    onClick = { newMenu = true },
                    // The button's own label is hidden from screen readers, so name it for them.
                    modifier = Modifier.semantics { contentDescription = "New" },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("New") },
                )
                DropdownMenu(newMenu, { newMenu = false }) {
                    DropdownMenuItem({ Text("New note") }, onClick = { newMenu = false; vm.create(folder, "Untitled") { onOpen(it.path) } }, leadingIcon = { Icon(painterResource(R.drawable.ic_note), null) })
                    DropdownMenuItem({ Text("New checklist") }, onClick = { newMenu = false; vm.create(folder, "Checklist", "- [ ] ") { onOpen(it.path) } }, leadingIcon = { Icon(painterResource(R.drawable.ic_checklist), null) })
                    DropdownMenuItem({ Text("New drawing") }, onClick = { newMenu = false; vm.createSketch(folder, "Drawing") { onOpen(it) } }, leadingIcon = { Icon(painterResource(R.drawable.ic_brush), null) })
                    DropdownMenuItem({ Text("New painting") }, onClick = { newMenu = false; vm.createPainting(folder, "Painting") { onOpen(it) } }, leadingIcon = { Icon(painterResource(R.drawable.ic_palette), null) })
                    DropdownMenuItem({ Text("New presentation") }, onClick = { newMenu = false; vm.createDeck(folder, "Presentation") { onOpen(it) } }, leadingIcon = { Icon(painterResource(R.drawable.ic_slides), null) })
                }
            }
        },
    ) { padding ->
        LazyVerticalStaggeredGrid(
            columns = StaggeredGridCells.Adaptive(160.dp),
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 96.dp),
            verticalItemSpacing = 8.dp,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val tags = library.tags
            if (tags.isNotEmpty() && !searching) item(span = StaggeredGridItemSpan.FullLine, key = "tags") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.forEach { t -> FilterChip(t == tag, { onTag(if (t == tag) null else t) }, label = { Text("#$t") }) }
                }
            }
            if (searching && query.isBlank()) item(span = StaggeredGridItemSpan.FullLine, key = "search help") {
                Text(
                    "Narrow it down with tag:work, folder:Ideas, title:boats, is:todo or is:pinned. Put \"quotes\" round words to keep them together, and a minus in front to leave something out.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp),
                )
            }
            if (subfolders.isNotEmpty()) items(subfolders, key = { "folder:$it" }, span = { StaggeredGridItemSpan.FullLine }) { path ->
                Box {
                    val count = library.notes.count { it.note.path.startsWith("$path/") }
                    ListItem(
                        headlineContent = { Text(path.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(if (count == 1) "1 note" else "$count notes") },
                        leadingContent = { Icon(painterResource(R.drawable.ic_folder), null, tint = MaterialTheme.colorScheme.primary) },
                        modifier = Modifier.combinedClickable(onClick = { onFolder(path) }, onLongClick = { folderMenu = path }),
                        trailingContent = {
                            IconButton(onClick = { folderMenu = path }) { Icon(Icons.Default.MoreVert, contentDescription = "Folder options") }
                        },
                    )
                    DropdownMenu(folderMenu == path, { folderMenu = null }) {
                        DropdownMenuItem({ Text("Rename") }, onClick = { folderMenu = null; onBeforeChange("$path/"); ask = Ask.RenameFolder(path) })
                        DropdownMenuItem({ Text("Delete, with its notes") }, onClick = { folderMenu = null; onBeforeChange("$path/"); vm.trashFolder(path) })
                    }
                }
            }
            if (pinned.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "pinned") { Label("Pinned") }
                items(pinned, key = { it.note.path }) { info ->
                    NoteCard(info, info.note.path == openPath, info.note.path in selected, selecting, filtering, ::tap, ::hold, vm, onBeforeChange, search)
                }
                if (others.isNotEmpty()) item(span = StaggeredGridItemSpan.FullLine, key = "others") { Label("Others") }
            }
            items(others, key = { it.note.path }) { info ->
                NoteCard(info, info.note.path == openPath, info.note.path in selected, selecting, filtering, ::tap, ::hold, vm, onBeforeChange, search)
            }
            if (drawings.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "drawings") { Label("Drawings") }
                items(drawings, key = { it.path }) { d ->
                    Box {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = edge(d.path == openPath, d.path in selected),
                            modifier = Modifier.fillMaxWidth().selectable(d.path in selected, selecting, { tap(d.path) }, { hold(d.path) }),
                        ) {
                            SketchPicture(d.sketch, Modifier.fillMaxWidth().height(120.dp))
                            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp))
                        }
                        if (selecting) Mark(d.path in selected)
                    }
                }
            }
            if (artworks.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "paintings") { Label("Paintings") }
                items(artworks, key = { it.path }) { d ->
                    Box {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = edge(d.path == openPath, d.path in selected),
                            modifier = Modifier.fillMaxWidth().selectable(d.path in selected, selecting, { tap(d.path) }, { hold(d.path) }),
                        ) {
                            val picture = remember(d.modified, d.size) {
                                d.thumbnail?.let { runCatching { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }.getOrNull() }
                            }
                            if (picture != null) androidx.compose.foundation.Image(picture.asImageBitmap(), null, Modifier.fillMaxWidth().height(120.dp), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(10.dp))
                        }
                        if (selecting) Mark(d.path in selected)
                    }
                }
            }
            if (presentations.isNotEmpty()) {
                item(span = StaggeredGridItemSpan.FullLine, key = "presentations") { Label("Presentations") }
                items(presentations, key = { it.path }) { d ->
                    Box {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = edge(d.path == openPath, d.path in selected),
                            modifier = Modifier.fillMaxWidth().selectable(d.path in selected, selecting, { tap(d.path) }, { hold(d.path) }),
                        ) {
                            SlideView(d.deck.slides.first(), Modifier.fillMaxWidth())
                            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp))
                            Text(if (d.deck.slides.size == 1) "1 slide" else "${d.deck.slides.size} slides", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 10.dp, bottom = 10.dp))
                        }
                        if (selecting) Mark(d.path in selected)
                    }
                }
            }
            if (shown.isEmpty() && subfolders.isEmpty() && drawings.isEmpty() && presentations.isEmpty() && artworks.isEmpty()) item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
                Column(Modifier.fillMaxWidth().padding(vertical = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(painterResource(R.drawable.ic_launcher_mono), null, Modifier.size(120.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(if (filtering) "Nothing found" else "Nothing inked here yet", style = MaterialTheme.typography.titleLarge)
                    if (!filtering) Text("Tap New to start.", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    when (val a = ask) {
        Ask.NewFolder -> NameDialog("New folder", "", onDismiss = { ask = null }) { vm.createFolder(folder, it); ask = null }
        is Ask.RenameFolder -> NameDialog("Rename folder", a.path.substringAfterLast('/'), onDismiss = { ask = null }) { vm.renameFolder(a.path, it); ask = null }
        is Ask.RenameNote -> NameDialog("Rename note", a.note.title, onDismiss = { ask = null }) { vm.move(a.note.path, a.note.folder, it); ask = null; chosen = emptySet() }
        is Ask.Colour -> ColourDialog(a.current, onDismiss = { ask = null }) { vm.colourAll(a.paths, it); ask = null; chosen = emptySet() }
        is Ask.Move -> FolderPicker(library.folders, a.current, onDismiss = { ask = null }) { vm.moveAll(a.paths, it); ask = null; chosen = emptySet() }
        Ask.Sort -> AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Sort notes") },
            text = {
                Column {
                    NoteSort.entries.forEach { s ->
                        TextButton(onClick = { sort = s; Prefs.setNoteSort(context, s.name); ask = null }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (s == sort) "${s.label} ✓" else s.label, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { ask = null }) { Text("Close") } },
        )
        null -> Unit
    }
}

private val pathsSaver = androidx.compose.runtime.saveable.listSaver<androidx.compose.runtime.MutableState<Set<String>>, String>(
    // A huge selection is let go when the screen is rebuilt, as Android limits how much can be kept.
    save = { if (it.value.size <= 500) it.value.toList() else emptyList() }, restore = { mutableStateOf(it.toSet()) },
)

/** What can be done to everything selected, across the top of the list. */
@Composable
private fun SelectionBar(
    library: Library, selected: Set<String>, all: Boolean,
    onClear: () -> Unit, onAll: () -> Unit, onDelete: () -> Unit,
    onPin: (Set<String>, Boolean) -> Unit, onAsk: (Ask) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val notes = library.notes.map { it.note }.filter { it.path in selected }
    val paths = notes.map { it.path }.toSet()
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        navigationIcon = { IconButton(onClick = onClear) { Icon(Icons.Default.Close, contentDescription = "Stop selecting") } },
        title = { Text("${selected.size} selected", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        actions = {
            IconButton(onClick = onAll) { Icon(painterResource(R.drawable.ic_select_all), contentDescription = if (all) "Select none" else "Select all") }
            IconButton(onClick = { onAsk(Ask.Move(selected, selected.map { it.substringBeforeLast('/', "") }.distinct().singleOrNull().orEmpty())) }) { Icon(painterResource(R.drawable.ic_folder), contentDescription = "Move to folder") }
            IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, contentDescription = "Delete") }
            // Pinning, colours and the rest are only for notes.
            if (notes.isNotEmpty()) Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More actions") }
                DropdownMenu(menu, { menu = false }) {
                    val pin = notes.any { !it.pinned }
                    DropdownMenuItem({ Text(if (pin) "Pin" else "Unpin") }, onClick = { menu = false; onPin(paths, pin) }, leadingIcon = { Icon(painterResource(R.drawable.ic_pin), null) })
                    DropdownMenuItem({ Text("Colour") }, onClick = { menu = false; onAsk(Ask.Colour(paths, notes.map { it.colour }.distinct().singleOrNull())) }, leadingIcon = { Icon(painterResource(R.drawable.ic_palette), null) })
                    if (selected.size == 1) DropdownMenuItem({ Text("Rename") }, onClick = { menu = false; onAsk(Ask.RenameNote(notes.single())) }, leadingIcon = { Icon(Icons.Default.Edit, null) })
                    DropdownMenuItem({ Text("Share") }, onClick = {
                        menu = false
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(android.content.Intent.EXTRA_SUBJECT, notes.singleOrNull()?.title ?: "${notes.size} notes")
                            .putExtra(android.content.Intent.EXTRA_TEXT, notes.singleOrNull()?.body ?: notes.joinToString("\n\n") { "# ${it.title}\n\n${it.body.trim()}" })
                        // Very long notes can be more than Android will pass between apps.
                        runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
                            .onFailure { android.widget.Toast.makeText(context, "That's too much to share at once", android.widget.Toast.LENGTH_LONG).show() }
                    }, leadingIcon = { Icon(Icons.Default.Share, null) })
                }
            }
        },
    )
}

/** Taps and holds for a card, which also say whether it's selected to a screen reader. */
private fun Modifier.selectable(selected: Boolean, selecting: Boolean, onTap: () -> Unit, onHold: () -> Unit): Modifier =
    combinedClickable(onClick = onTap, onLongClick = onHold, onLongClickLabel = "Select").then(if (selecting) Modifier.semantics { this.selected = selected } else Modifier)

@Composable
private fun edge(open: Boolean, selected: Boolean) =
    if (open || selected) androidx.compose.foundation.BorderStroke(if (selected) 3.dp else 2.dp, MaterialTheme.colorScheme.primary) else null

/** The tick in the corner of a card while things are being selected. */
@Composable
private fun BoxScope.Mark(selected: Boolean) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).clip(CircleShape).background(if (selected) c.primary else c.surface).border(2.dp, if (selected) c.primary else c.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) { if (selected) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = c.onPrimary) }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
}

@Composable
private fun NoteCard(
    info: NoteInfo,
    open: Boolean,
    selected: Boolean,
    selecting: Boolean,
    showFolder: Boolean,
    onTap: (String) -> Unit,
    onHold: (String) -> Unit,
    vm: NotesViewModel,
    onBeforeChange: (String) -> Unit,
    search: NoteSearch,
) {
    val note = info.note
    val colour = NoteColours.background(note.colour)
    // While searching, the part that was found says more than the start of the note.
    val found = remember(info, search) { search.snippet(note.body) }
    val excerpt = found ?: info.excerpt
    val tasks = remember(info, found) { if (found != null || info.tasks == 0) emptyList() else WidgetLines.parse(note.body).filter { it.checked != null }.take(CARD_TASKS) }
    Box {
        Card(
            colors = CardDefaults.cardColors(containerColor = colour ?: MaterialTheme.colorScheme.surfaceContainerLow),
            border = edge(open, selected),
            modifier = Modifier.fillMaxWidth().selectable(selected, selecting, { onTap(note.path) }, { onHold(note.path) }),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(note.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (note.pinned) Icon(painterResource(R.drawable.ic_pin), "Pinned", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                }
                if (showFolder && note.folder.isNotEmpty()) Text(note.folder, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                if (excerpt.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(excerpt, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 8, overflow = TextOverflow.Ellipsis)
                }
                tasks.forEach { t ->
                    val done = t.checked == true
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp)
                            // While selecting, a tap anywhere on the card is about the card.
                            .then(if (selecting) Modifier else Modifier.toggleable(done, role = Role.Checkbox) { onBeforeChange(note.path); vm.tick(note.path, t) }),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(done, null)
                        Text(
                            t.text, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textDecoration = if (done) TextDecoration.LineThrough else null,
                            color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                if (info.tasks > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text("${info.done} of ${info.tasks} done", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (selecting) Mark(selected)
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onDone(name) }, enabled = name.isNotBlank()) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Notes you've deleted, until you say otherwise. */
@Composable
fun TrashScreen(vm: NotesViewModel, onBack: () -> Unit) {
    val library by vm.library.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Trash") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                actions = { if (library.trash.isNotEmpty()) TextButton(onClick = { confirm = true }) { Text("Empty") } },
            )
        },
    ) { padding ->
        androidx.compose.foundation.lazy.LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (library.trash.isEmpty()) item {
                Text("Nothing in the trash", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            }
            items(library.trash.size, key = { library.trash[it].path }) { i ->
                val note = library.trash[i]
                ListItem(
                    headlineContent = { Text(note.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(note.folder.ifEmpty { "Notes" }) },
                    trailingContent = {
                        Row {
                            TextButton(onClick = { vm.restore(note.path) }) { Text("Restore") }
                            TextButton(onClick = { vm.deleteForever(note.path) }) { Text("Delete") }
                        }
                    },
                )
            }
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Empty the trash?") },
        text = { Text("These notes will be gone for good.") },
        confirmButton = { TextButton(onClick = { vm.emptyTrash(); confirm = false }) { Text("Empty") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
}
