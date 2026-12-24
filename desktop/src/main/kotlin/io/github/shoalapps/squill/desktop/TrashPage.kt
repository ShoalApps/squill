package io.github.shoalapps.squill.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.shoalapps.squill.notes.Library
import io.github.shoalapps.squill.notes.Note

/** Everything deleted here or by a phone, until it's put back or removed for good. */
@Composable
internal fun TrashPage(model: Model, library: Library, onOpen: (String) -> Unit) {
    var doomed by remember { mutableStateOf<Note?>(null) }
    var emptying by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("In the trash", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (library.trash.isNotEmpty()) OutlinedButton(onClick = { emptying = true }) { Text("Empty the trash") }
        }
        if (library.trash.isEmpty()) Text("Nothing here. Notes you delete wait in the trash until you empty it.", color = c.onSurfaceVariant)
        LazyColumn {
            items(library.trash, key = { it.path }) { note ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(note.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val words = remember(note) { note.body.take(200).replace('\n', ' ').trim() }
                        Text(note.folder.ifEmpty { "Notes" } + if (words.isEmpty()) "" else "  ·  $words", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { model.restore(note.path, onOpen) }, modifier = Modifier.semantics { contentDescription = "Put back ${note.title}" }) { Text("Put back") }
                    TextButton(onClick = { doomed = note }, modifier = Modifier.semantics { contentDescription = "Delete ${note.title} for good" }) { Text("Delete for good") }
                }
            }
        }
    }
    doomed?.let { note ->
        Sure("Delete \"${note.title}\" for good?", "It can't be brought back, and neither can its earlier versions.", "Delete", { doomed = null }) { model.deleteForever(note.path) }
    }
    if (emptying) Sure("Empty the trash?", "These notes will be gone for good.", "Empty", { emptying = false }) { model.emptyTrash() }
}

@Composable
private fun Sure(title: String, text: String, yes: String, onClose: () -> Unit, onYes: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = { onYes(); onClose() }) { Text(yes) } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
