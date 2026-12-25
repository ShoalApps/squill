package io.github.shoalapps.squill.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import io.github.shoalapps.squill.CustomRepeat
import io.github.shoalapps.squill.DAY_NAMES
import io.github.shoalapps.squill.MAX_EVERY
import io.github.shoalapps.squill.Reminder
import io.github.shoalapps.squill.Repeat
import io.github.shoalapps.squill.Section
import io.github.shoalapps.squill.SpottedTime
import io.github.shoalapps.squill.dayOfWeek
import io.github.shoalapps.squill.everyLabel
import io.github.shoalapps.squill.repeatLabel
import io.github.shoalapps.squill.spotTime
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private fun whenText(millis: Long): String = LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(dateFormat)

@Composable
fun RemindersPage(model: Model) {
    val reminders by model.reminders.collectAsState()
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var query by remember { mutableStateOf("") }
    // The last one ticked off or deleted, as it was before, with what happened to it.
    var undo by remember { mutableStateOf<Pair<String, Reminder>?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(reminders) { while (true) { now = System.currentTimeMillis(); delay(60_000L - now % 60_000L) } }
    val found = if (query.isBlank()) reminders else reminders.filter { it.matches(query) }
    // The same headings as the phone, with a repeating reminder at its next ring rather than the day it was first set.
    val groups = found.filter { !it.done }.sortedBy { it.shownAt(now) }.groupBy { it.section(now) }.toSortedMap().map { (section, list) -> section.label to list } +
        listOf("Done" to found.filter { it.done }.sortedByDescending { it.whenMillis }).filter { it.second.isNotEmpty() }

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Reminders", style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = {
                val inAnHour = (System.currentTimeMillis() + 3_600_000L) / 60_000L * 60_000L
                editing = Reminder(UUID.randomUUID().mostSignificantBits.and(Long.MAX_VALUE), "", whenMillis = inAnHour)
            }) { Text("Add reminder") }
            if (reminders.isNotEmpty() || query.isNotEmpty()) OutlinedTextField(query, { query = it }, label = { Text("Search reminders") }, singleLine = true)
        }
        undo?.let { (what, before) ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(what)
                TextButton(onClick = {
                    model.changeReminders { list ->
                        if (list.none { it.syncId == before.syncId }) list + before
                        else list.map { if (it.syncId == before.syncId) it.copy(done = before.done, snoozedUntil = before.snoozedUntil) else it }
                    }
                    undo = null
                }) { Text("Undo") }
            }
        }
        if (reminders.isEmpty()) Text("No reminders yet. Your phone rings the ones you add here, once it has synced.")
        else if (found.isEmpty()) Text("No reminders match.")
        LazyColumn {
            groups.forEach { (heading, list) ->
                item(key = "heading $heading") {
                    Text(
                        heading, Modifier.padding(top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall,
                        color = if (heading == Section.OVERDUE.label) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
                items(list, key = { it.syncId }) { r ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Checkbox(r.done, {
                            model.changeReminders { list -> list.map { if (it.syncId == r.syncId) it.copy(done = !r.done, snoozedUntil = 0) else it } }
                            undo = when {
                                r.done -> null
                                r.repeat == Repeat.NONE -> "${r.title} is done." to r
                                else -> "${r.title} is done, so it won't repeat again." to r
                            }
                        }, modifier = Modifier.semantics { contentDescription = if (r.done) "Mark ${r.title} unfinished" else "Complete ${r.title}" })
                        Column(Modifier.weight(1f)) {
                            Text(r.title)
                            Text(whenText(r.shownAt(now)) + " · " + r.repeatLabel)
                            if (r.note.isNotBlank()) Text(r.note)
                        }
                        TextButton(onClick = { editing = r }) { Text("Edit") }
                        TextButton(onClick = {
                            model.changeReminders { list -> list.filterNot { it.syncId == r.syncId } }
                            undo = "${r.title} was deleted." to r
                        }) { Text("Delete") }
                    }
                }
            }
        }
    }
    editing?.let { r -> EditReminder(model, r) { editing = null } }
}

@Composable
private fun EditReminder(model: Model, r: Reminder, onClose: () -> Unit) {
    var title by remember(r) { mutableStateOf(r.title) }
    var note by remember(r) { mutableStateOf(r.note) }
    var date by remember(r) { mutableStateOf(whenText(r.whenMillis)) }
    var repeat by remember(r) { mutableStateOf(r.repeat) }
    var every by remember(r) { mutableStateOf(r.every) }
    // Only for a reminder on chosen days; empty for every other kind.
    var days by remember(r) { mutableStateOf(r.days) }
    val shown = remember(r) { date }
    // Once a time is set by hand, or the title was saved with one in it, the words no longer change it.
    var chosen by remember(r) { mutableStateOf(r.syncId.isNotEmpty() && spotTime(r.title) != null) }
    fun set(seen: SpottedTime) {
        date = whenText(seen.whenMillis); repeat = seen.repeat; every = seen.custom?.every ?: 1; days = seen.custom?.days ?: emptyList()
    }
    fun retitle(words: String) {
        val had = spotTime(title) != null
        title = words
        if (chosen) return
        val seen = spotTime(words)
        if (seen != null) set(seen)
        else if (had) { date = shown; repeat = r.repeat; every = r.every; days = r.days }
    }
    LaunchedEffect(r) { if (!chosen) spotTime(title)?.let(::set) }
    // The box only shows minutes, so a date nobody touched must keep its exact time, or a title edit would count as moving it.
    val time = if (date == shown) r.whenMillis else runCatching { LocalDateTime.parse(date.trim(), dateFormat).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
    // A one-off set in the past would never ring, so don't let it look saved. Renaming an old one is fine.
    val moved = r.syncId.isEmpty() || time != r.whenMillis || repeat != r.repeat || every != r.every || days != r.days
    val inPast = time != null && repeat == Repeat.NONE && moved && time <= System.currentTimeMillis()
    AlertDialog(onDismissRequest = onClose, title = { Text("Reminder") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, ::retitle, label = { Text("Title") })
            remember(title) { spotTime(title) }?.let { seen ->
                val words = whenText(seen.whenMillis) + if (seen.repeat == Repeat.NONE) "" else " · ${seen.repeatLabel}"
                if (!chosen) Text("Will ring $words", color = MaterialTheme.colorScheme.primary)
                // Read again, as "in ten minutes" may have been typed a while ago.
                else FilledTonalButton(onClick = { (spotTime(title) ?: seen).let { set(it); title = it.title } }, shape = MaterialTheme.shapes.medium) { Text("Set for $words") }
            }
            OutlinedTextField(note, { note = it }, label = { Text("Note") })
            OutlinedTextField(date, { chosen = true; date = it }, label = { Text("When (yyyy-MM-dd HH:mm)") }, isError = time == null || inPast)
            if (inPast) Text("That time has already passed.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Repeat: ${repeatLabel(repeat, every, days)}")
                TextButton(onClick = { chosen = true; repeat = Repeat.entries[(repeat.ordinal + 1) % Repeat.entries.size]; every = 1; days = emptyList() }) { Text("Change repeat") }
            }
            if (days.isEmpty() && repeat != Repeat.NONE && repeat != Repeat.WEEKDAYS) Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { chosen = true; every-- }, enabled = every > 1, modifier = Modifier.semantics { contentDescription = "Repeat more often" }) { Text("−") }
                Text(everyLabel(repeat, every))
                TextButton(onClick = { chosen = true; every++ }, enabled = every < MAX_EVERY, modifier = Modifier.semantics { contentDescription = "Repeat less often" }) { Text("+") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(days.isNotEmpty(), {
                    chosen = true
                    every = 1
                    if (days.isEmpty()) { repeat = Repeat.DAILY; days = listOf(dayOfWeek(time ?: r.whenMillis)) } else days = emptyList()
                }, label = { Text("Chosen days") })
                if (days.isNotEmpty()) DAY_NAMES.forEachIndexed { i, name ->
                    val day = i + 1
                    // The last one stays on, or it would never ring.
                    FilterChip(day in days, { chosen = true; (if (day in days) days - day else (days + day).sorted()).let { if (it.isNotEmpty()) days = it } }, label = { Text(name) })
                }
            }
        }
    }, confirmButton = {
        TextButton(enabled = title.isNotBlank() && time != null && !inPast, onClick = {
            // Without a time of your own, the one in the words is the one you meant. Its exact time is used, as the box only shows minutes.
            val seen = if (chosen) null else spotTime(title)
            seen?.let { set(it); title = it.title }
            val at = seen?.whenMillis ?: time
            if (at != null) {
                val custom = if (every > 1 || days.isNotEmpty()) CustomRepeat(every, days) else null
                model.changeReminders { list ->
                    // Edit what's there now, or a sync that arrived while this was open would lose its Done or Snooze.
                    val latest = list.firstOrNull { r.syncId.isNotEmpty() && it.syncId == r.syncId } ?: r
                    list.filterNot { it.syncId == r.syncId } + latest.edited(title.trim(), note, at, repeat, custom)
                }
            }
            onClose()
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
}
