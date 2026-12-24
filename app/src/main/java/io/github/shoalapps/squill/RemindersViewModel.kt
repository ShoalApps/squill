package io.github.shoalapps.squill

import android.app.Application
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RemindersViewModel(app: Application) : AndroidViewModel(app) {
    private val _items = MutableStateFlow(Store.load(app))
    val items: StateFlow<List<Reminder>> = _items.asStateFlow()

    private val _now = MutableStateFlow(System.currentTimeMillis())
    /** The time the list is laid out for, so yesterday's Tomorrow doesn't linger under that heading. */
    val now: StateFlow<Long> = _now.asStateFlow()
    fun tick() { _now.value = System.currentTimeMillis() }

    private val _notificationsOn = MutableStateFlow(true)
    /** Without notifications a reminder can't ring at all, so the screen warns about it. */
    val notificationsOn: StateFlow<Boolean> = _notificationsOn.asStateFlow()

    private val _jot = MutableStateFlow<String?>(null)
    /** The title to start jotting down with, or null when the dialog is closed. */
    val jot: StateFlow<String?> = _jot.asStateFlow()

    fun jot(title: String) { _jot.value = title }
    fun closeJot() { _jot.value = null }

    init {
        viewModelScope.launch { Store.changes.collect { tick(); _items.value = Store.load(getApplication()) } }
    }

    /** Pick up changes made while the app was in the background. */
    fun refresh() {
        val app = getApplication<Application>()
        tick()
        _items.value = Store.load(app)
        _notificationsOn.value = NotificationManagerCompat.from(app).areNotificationsEnabled()
    }

    fun save(reminder: Reminder) {
        val app = getApplication<Application>()
        Store.update(app) { list -> list.filterNot { it.id == reminder.id } + reminder }
    }

    fun toggleDone(reminder: Reminder) {
        NotificationManagerCompat.from(getApplication<Application>()).cancel(reminder.id.toInt())
        change(reminder.id) { it.copy(done = !reminder.done, snoozedUntil = 0) }
    }

    /** Puts back what ticking [before] changed, keeping any edit that arrived since. */
    fun undoToggle(before: Reminder) = change(before.id) { it.copy(done = before.done, snoozedUntil = before.snoozedUntil) }

    private fun change(id: Long, edit: (Reminder) -> Reminder) {
        Store.update(getApplication()) { list -> list.map { if (it.id == id) edit(it) else it } }
    }

    /** Removes everything ticked off, and returns it so it can be put back. */
    fun clearDone(): List<Reminder> {
        val finished = items.value.filter { it.done }
        Store.update(getApplication()) { list -> list.filterNot { it.done } }
        return finished
    }

    fun restore(reminders: List<Reminder>) {
        Store.update(getApplication()) { list -> list + reminders.filter { r -> list.none { it.id == r.id } } }
    }

    fun delete(reminder: Reminder) {
        val app = getApplication<Application>()
        NotificationManagerCompat.from(app).cancel(reminder.id.toInt())
        Scheduler.cancel(app, reminder.id)
        Store.update(app) { list -> list.filterNot { it.id == reminder.id } }
    }
}
