package com.novaflow.assistant.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.novaflow.assistant.NovaApp
import com.novaflow.assistant.actions.Reminders
import com.novaflow.assistant.data.History
import com.novaflow.assistant.data.Memory
import com.novaflow.assistant.data.Note
import com.novaflow.assistant.data.Routine
import com.novaflow.assistant.data.Settings
import com.novaflow.assistant.data.Task
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

open class BaseViewModel(application: Application) : AndroidViewModel(application) {
    protected val app = application as NovaApp
    protected val dao = app.database.dao()

    /** Runs a database or file operation and shows a message instead of crashing if it fails. */
    protected fun safely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { app.assistant.notice("Couldn't save: ${e.message}") }
        }
    }
}

class MainViewModel(application: Application) : BaseViewModel(application) {
    val assistant = app.assistant
    val state = assistant.state
    val settings = app.settings.state
    val online = app.network.online
    val locked = app.locked
    val frequent = dao.frequent().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setLocked(value: Boolean) = app.setLocked(value)
    fun update(change: (Settings) -> Settings) = safely { app.settings.update(change) }
}

class NotesViewModel(application: Application) : BaseViewModel(application) {
    val notes = dao.notes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun save(note: Note) = safely { dao.save(note.copy(updatedAt = System.currentTimeMillis())) }
    fun delete(note: Note) = safely { dao.delete(note) }
}

class PlannerViewModel(application: Application) : BaseViewModel(application) {
    val tasks = dao.tasks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun add(task: Task, geofence: Boolean = false) = safely {
        val saved = task.copy(id = dao.insert(task))
        Reminders.schedule(app, saved)
        if (geofence) Reminders.addGeofence(app, saved) { app.assistant.notice(it) }
    }

    fun toggle(task: Task) = safely {
        val changed = task.copy(done = !task.done)
        dao.update(changed)
        if (changed.done) Reminders.cancel(app, task) else Reminders.schedule(app, changed)
    }

    fun delete(task: Task) = safely {
        Reminders.cancel(app, task)
        dao.delete(task)
    }
}

class LibraryViewModel(application: Application) : BaseViewModel(application) {
    val history = dao.history().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val memories = dao.memories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val routines = dao.routines().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun delete(item: History) = safely { dao.delete(item) }
    fun clearHistory() = safely { dao.clearHistory() }
    fun save(memory: Memory) = safely { dao.save(memory) }
    fun delete(memory: Memory) = safely { dao.delete(memory) }
    fun save(routine: Routine) = safely { dao.save(routine) }
    fun delete(routine: Routine) = safely { dao.delete(routine) }
}
