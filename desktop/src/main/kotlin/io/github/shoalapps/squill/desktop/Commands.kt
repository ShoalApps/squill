package io.github.shoalapps.squill.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.shoalapps.squill.notes.Choice
import io.github.shoalapps.squill.notes.QuickSwitch

private val mac = System.getProperty("os.name").orEmpty().startsWith("Mac")

/** Everything that can be asked for by name or by keyboard. [keys] is pressed with Ctrl, or Cmd on a Mac. */
internal enum class Command(val label: String, val keys: String? = null, val inNote: Boolean = false) {
    GO_TO("Go to a note or command", "P"),
    NEW_NOTE("New note", "N"),
    TODAY("Today's note", "D"),
    SEARCH("Search all notes", "Shift+F"),
    IMPORT("Import a file"),
    NOTES("Show notes", "1"),
    GRAPH("Show the graph", "2"),
    REMINDERS("Show reminders", "3"),
    DEVICES("Show devices", "4"),
    TRASH("Show the trash", "5"),
    LOCK("Lock this folder", "L"),
    SHORTCUTS("Keyboard shortcuts", "/"),
    FIND("Find in this note", "F", true),
    VIEW("Change between writing and reading", "E", true),
    BOLD("Bold", "B", true),
    ITALIC("Italic", "I", true),
    LINK("Link to a note", "K", true),
    SAVE("Save now", "S", true),
    PIN("Pin or unpin this note", null, true),
    HISTORY("Version history of this note", null, true),
    WORD("Save this note as a Word document", null, true),
    WEB("Save this note as a web page", null, true);

    /** How the keys read on this computer. */
    val chord: String? get() = keys?.let { (if (mac) "Cmd+" else "Ctrl+") + it }

    companion object {
        private val names = mapOf(
            Key.P to "P", Key.N to "N", Key.D to "D", Key.F to "F", Key.L to "L", Key.E to "E", Key.B to "B", Key.I to "I", Key.K to "K", Key.S to "S",
            Key.One to "1", Key.Two to "2", Key.Three to "3", Key.Four to "4", Key.Five to "5", Key.Slash to "/",
        )

        /** The command a key press means. AltGr counts as Ctrl and Alt together, and that's someone typing a letter. */
        fun of(e: KeyEvent): Command? {
            if (e.type != KeyEventType.KeyDown) return null
            if (e.key == Key.F1) return SHORTCUTS
            if (e.isAltPressed || !(if (mac) e.isMetaPressed else e.isCtrlPressed)) return null
            val pressed = (if (e.isShiftPressed) "Shift+" else "") + (names[e.key] ?: return null)
            return entries.firstOrNull { it.keys == pressed }
        }
    }
}

/** Lets the window hand its key presses to the app, so shortcuts work wherever the focus is. */
class Keys { var onKey: (KeyEvent) -> Boolean = { false } }

/** The note being edited, if there is one, for commands that act on it. */
internal class OpenEditor { var run: ((Command) -> Boolean)? by mutableStateOf(null) }

/** Type a few letters to go to a note, or to do something. */
@Composable
internal fun QuickSwitcher(choices: List<Choice>, onPick: (Choice) -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var at by remember { mutableIntStateOf(0) }
    val found = remember(query, choices) { QuickSwitch.search(query, choices) }
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val c = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(at, found) { if (at in found.indices) list.scrollToItem((at - 5).coerceAtLeast(0)) }
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(20.dp), tonalElevation = 3.dp) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query, { query = it; at = 0 }, singleLine = true, placeholder = { Text("Go to a note, or type > for commands") },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Go to" }.onPreviewKeyEvent { e ->
                        val pressed = e.type == KeyEventType.KeyDown
                        when (e.key) {
                            Key.DirectionDown -> { if (pressed && found.isNotEmpty()) at = (at + 1) % found.size; true }
                            Key.DirectionUp -> { if (pressed && found.isNotEmpty()) at = (at - 1).mod(found.size); true }
                            Key.Enter, Key.NumPadEnter -> { if (pressed) found.getOrNull(at)?.let(onPick); true }
                            Key.Escape -> { if (pressed) onClose(); true }
                            else -> false
                        }
                    },
                )
                if (found.isEmpty()) Text("Nothing matches", color = c.onSurfaceVariant, modifier = Modifier.padding(10.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp), state = list) {
                    itemsIndexed(found) { i, choice ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (i == at) c.secondaryContainer else Color.Transparent).clickable { onPick(choice) }.padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(choice.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (choice.detail.isNotEmpty()) Text(choice.detail, style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ShortcutSheet(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose, title = { Text("Keyboard shortcuts") },
        text = {
            Column(Modifier.widthIn(min = 380.dp).heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Anywhere" to Command.entries.filter { !it.inNote }, "In a note" to Command.entries.filter { it.inNote }).forEach { (heading, commands) ->
                    Text(heading, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                    commands.forEach { command ->
                        val chord = command.chord ?: return@forEach
                        Row(Modifier.fillMaxWidth()) {
                            Text(command.label, Modifier.weight(1f))
                            Text(if (command == Command.SHORTCUTS) "F1 or $chord" else chord, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
