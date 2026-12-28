package com.novaflow.assistant.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.novaflow.assistant.NovaApp
import com.novaflow.assistant.actions.LocationHelper
import com.novaflow.assistant.core.CommandParser
import com.novaflow.assistant.data.*
import com.novaflow.assistant.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Date

private fun date(millis: Long) = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

/** A button that fills a text field by voice using the system speech dialog. */
@Composable
fun Dictate(urdu: Boolean, onText: (String) -> Unit) {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onText)
    }
    IconButton(onClick = {
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, if (urdu) "ur-PK" else "en-US")
        runCatching { launcher.launch(intent) }
            .onFailure { (context.applicationContext as NovaApp).assistant.notice("Voice input isn't available on this phone.") }
    }) { Icon(Icons.Default.Mic, "Dictate") }
}

@Composable
fun NotesScreen(main: MainViewModel, back: () -> Unit) {
    val vm: NotesViewModel = viewModel()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val settings by main.settings.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("All") }
    var editing by remember { mutableStateOf<Note?>(null) }
    val folders = listOf("All") + notes.map { it.folder }.distinct().sorted()
    val shown = notes.filter {
        (folder == "All" || it.folder == folder) && (it.title.contains(query, true) || it.body.contains(query, true))
    }

    Screen("Smart Notes", back, scroll = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), label = { Text("Search notes") }, singleLine = true)
            Dictate(settings.urdu) { query = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            folders.take(4).forEach { f -> FilterChip(folder == f, { folder = f }, { Text(f) }) }
        }
        Button(onClick = { editing = Note(title = "", body = "") }) { Text("New note") }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { note ->
                NovaCard(onClick = { editing = note }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(note.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(note.body, maxLines = 3)
                            Text("${note.folder} • ${date(note.updatedAt)}", style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { vm.delete(note) }) { Icon(Icons.Default.Delete, "Delete") }
                    }
                }
            }
        }
    }

    editing?.let { note ->
        var title by remember(note) { mutableStateOf(note.title) }
        var body by remember(note) { mutableStateOf(note.body) }
        var group by remember(note) { mutableStateOf(note.folder) }
        FormDialog("Note", { editing = null }, {
            vm.save(note.copy(title = title.ifBlank { body.take(40) }, body = body, folder = group.ifBlank { "General" }))
            editing = null
        }, saveEnabled = body.isNotBlank()) {
            OutlinedTextField(title, { title = it }, label = { Text("Title") })
            OutlinedTextField(body, { body = it }, label = { Text("Note") }, minLines = 4)
            Dictate(settings.urdu) { body = (body + " " + it).trim() }
            OutlinedTextField(group, { group = it }, label = { Text("Folder (e.g. Study)") }, singleLine = true)
        }
    }
}

@Composable
fun PlannerScreen(back: () -> Unit) {
    val vm: PlannerViewModel = viewModel()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = context.applicationContext as NovaApp
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("All") }
    val shown = tasks.filter {
        when (filter) { "Study" -> it.study; "Upcoming" -> !it.done && it.dueAt != null; else -> true }
    }.let { list -> if (filter == "Upcoming") list.sortedBy { it.dueAt } else list }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) permissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
    }

    Screen("Daily Planner", back, scroll = false) {
        val done = tasks.count { it.done }
        LinearProgressIndicator(progress = { if (tasks.isEmpty()) 0f else done.toFloat() / tasks.size }, modifier = Modifier.fillMaxWidth())
        Text("$done of ${tasks.size} done")
        Chips(listOf("All", "Study", "Upcoming"), filter) { filter = it }
        Button(onClick = { adding = true }) { Text("Add task or reminder") }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { task ->
                NovaCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(task.done, { vm.toggle(task) })
                        Column(Modifier.weight(1f)) {
                            Text(task.title, textDecoration = if (task.done) TextDecoration.LineThrough else null)
                            val details = listOfNotNull(
                                listOf("Low", "Normal", "High").getOrNull(task.priority),
                                task.dueAt?.let(::date),
                                "Study".takeIf { task.study },
                                "Daily".takeIf { task.daily },
                                "At a place".takeIf { task.latitude != null },
                            )
                            Text(details.joinToString(" • "), style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { vm.delete(task) }) { Icon(Icons.Default.Delete, "Delete") }
                    }
                }
            }
        }
    }

    if (adding) {
        var title by remember { mutableStateOf("") }
        var time by remember { mutableStateOf("") }
        var priority by remember { mutableStateOf("Normal") }
        var study by remember { mutableStateOf(false) }
        var daily by remember { mutableStateOf(false) }
        var here by remember { mutableStateOf(false) }
        var problem by remember { mutableStateOf("") }
        val spec = if (time.isBlank()) null else CommandParser.extractTime(time.lowercase()).second

        FormDialog("New task", { adding = false }, {
            scope.launch {
                if (time.isNotBlank() && spec == null) {
                    problem = "I don't understand that time. Try \"at 7 pm\" or \"in 20 minutes\"."
                    return@launch
                }
                val due = spec?.resolve(LocalDateTime.now())?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
                var task = Task(
                    title = title.trim(), priority = listOf("Low", "Normal", "High").indexOf(priority),
                    dueAt = due, study = study, daily = daily && due != null,
                )
                if (here) {
                    val actions = app.assistant.actions
                    val fine = actions.has(Manifest.permission.ACCESS_FINE_LOCATION)
                    if (!fine) {
                        permissions.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                        problem = "Allow precise location, then press Save again."
                        return@launch
                    }
                    if (Build.VERSION.SDK_INT >= 29 && !actions.has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
                        problem = "Set Location to \"Allow all the time\" for Nova Flow, then press Save again."
                        context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                        return@launch
                    }
                    val location = LocationHelper.current(context)
                    if (location == null) { problem = "Turn on Location and try again."; return@launch }
                    task = task.copy(latitude = location.latitude, longitude = location.longitude)
                }
                vm.add(task, geofence = here)
                adding = false
            }
        }, saveEnabled = title.isNotBlank()) {
            OutlinedTextField(title, { title = it }, label = { Text("Task") })
            OutlinedTextField(time, { time = it }, label = { Text("Time (e.g. tomorrow at 7 pm)") })
            Chips(listOf("Low", "Normal", "High"), priority) { priority = it }
            ToggleRow("Study schedule", "", study) { study = it }
            ToggleRow("Repeat daily", "Needs a time", daily) { daily = it }
            ToggleRow("Remind me when I return here", "Saves your current location on this phone", here) { here = it }
            if (problem.isNotEmpty()) Text(problem, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
fun AutomationScreen(main: MainViewModel, back: () -> Unit, go: (String) -> Unit) {
    val vm: LibraryViewModel = viewModel()
    val routines by vm.routines.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Routine?>(null) }
    Screen("Smart Automation", back) {
        Text("A routine runs one command per line. Say its name to start it, so it also works as your own shortcut.")
        Button(onClick = { editing = Routine(name = "", steps = "") }) { Text("New routine or shortcut") }
        routines.forEach { r ->
            NovaCard {
                Text(r.name, style = MaterialTheme.typography.titleMedium)
                Text(r.steps, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { main.assistant.runRoutineFromUi(r); go("chat") }) { Text("Run") }
                    TextButton(onClick = { editing = r }) { Text("Edit") }
                    TextButton(onClick = { vm.delete(r) }) { Text("Delete") }
                }
            }
        }
        NovaCard {
            Text("Focus options", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { main.assistant.submit("turn on do not disturb") }) { Text("DND on") }
                Button(onClick = { main.assistant.submit("turn off do not disturb") }) { Text("DND off") }
            }
            Button(onClick = { main.assistant.submit("start study timer 25 minutes") }) { Text("25 minute study timer") }
        }
    }
    editing?.let { r ->
        var name by remember(r) { mutableStateOf(r.name) }
        var steps by remember(r) { mutableStateOf(r.steps) }
        FormDialog("Routine", { editing = null }, {
            vm.save(r.copy(name = name.trim(), steps = steps.trim()))
            editing = null
        }, saveEnabled = name.isNotBlank() && steps.isNotBlank()) {
            OutlinedTextField(name, { name = it }, label = { Text("Name or trigger phrase") })
            OutlinedTextField(steps, { steps = it }, label = { Text("Commands, one per line") }, minLines = 4)
        }
    }
}

@Composable
fun HistoryScreen(main: MainViewModel, back: () -> Unit, go: (String) -> Unit) {
    val vm: LibraryViewModel = viewModel()
    val history by vm.history.collectAsStateWithLifecycle()
    val frequent by main.frequent.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    val shown = history.filter {
        (it.input.contains(query, true) || it.reply.contains(query, true)) &&
            when (filter) { "Chats" -> it.isChat; "Failed" -> !it.success; else -> true }
    }
    Screen("Command History", back, scroll = false) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search history") }, singleLine = true)
        Chips(listOf("All", "Chats", "Failed"), filter) { filter = it }
        if (frequent.isNotEmpty()) Text("Often used: " + frequent.joinToString { "${it.input} (${it.uses})" })
        TextButton(onClick = vm::clearHistory, enabled = history.isNotEmpty()) { Text("Delete all history") }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.id }) { h ->
                NovaCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(h.input, style = MaterialTheme.typography.titleSmall)
                            Text(h.reply, maxLines = 4)
                            Text((if (h.success) "Done" else "Failed") + " • " + date(h.at), style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { main.assistant.submit(h.input); go("chat") }) { Icon(Icons.Default.Replay, "Run again") }
                        IconButton(onClick = { vm.delete(h) }) { Icon(Icons.Default.Delete, "Delete") }
                    }
                }
            }
        }
    }
}

@Composable
fun MemoryScreen(main: MainViewModel, back: () -> Unit) {
    val vm: LibraryViewModel = viewModel()
    val memories by vm.memories.collectAsStateWithLifecycle()
    val settings by main.settings.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Memory?>(null) }
    val kinds = listOf("Favorite app", "Music", "Common command", "Other")
    Screen("Smart Memory", back) {
        ToggleRow("Use saved preferences", "When on, they shape suggestions, music and AI answers.", settings.memoryEnabled) { on ->
            main.update { it.copy(memoryEnabled = on) }
        }
        Text("Only what you add here is remembered. Language and voice are in AI Settings; shortcuts are in Automation.")
        Button(onClick = { editing = Memory(kind = "Favorite app", value = "") }) { Text("Add preference") }
        memories.forEach { m ->
            NovaCard {
                Text(m.kind, style = MaterialTheme.typography.labelMedium)
                Text(m.value)
                Row {
                    TextButton(onClick = { editing = m }) { Text("Edit") }
                    TextButton(onClick = { vm.delete(m) }) { Text("Delete") }
                }
            }
        }
    }
    editing?.let { m ->
        var kind by remember(m) { mutableStateOf(m.kind) }
        var value by remember(m) { mutableStateOf(m.value) }
        FormDialog("Preference", { editing = null }, {
            vm.save(m.copy(kind = kind, value = value.trim()))
            editing = null
        }, saveEnabled = value.isNotBlank()) {
            kinds.forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k) }) }
            OutlinedTextField(value, { value = it }, label = { Text("Value") })
        }
    }
}

private data class Hit(val source: String, val text: String)

@Composable
fun SearchScreen(main: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NovaApp
    val settings by main.settings.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Hit>?>(null) }
    val scope = rememberCoroutineScope()

    // Storage Access Framework: Nova can read only the files you pick here.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        main.update { s -> s.copy(documents = s.documents + uris.map { it.toString() }) }
    }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        scope.launch {
            val dao = app.database.dao()
            val found = mutableListOf<Hit>()
            found += dao.searchNotes(q).map { Hit("Note", "${it.title}: ${it.body.take(150)}") }
            found += dao.searchTasks(q).map { Hit("Task", it.title) }
            found += dao.searchHistory(q).map { Hit("History", "${it.input} → ${it.reply.take(100)}") }
            found += withContext(Dispatchers.IO) { searchFiles(app, settings.documents, q) }
            hits = found
        }
    }

    Screen("Smart Search", back, scroll = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(query, { query = it }, Modifier.weight(1f), label = { Text("Search everything") }, singleLine = true)
            Dictate(settings.urdu) { query = it; search() }
            IconButton(onClick = { search() }) { Icon(Icons.Default.Search, "Search") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Choose files") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                settings.documents.forEach {
                    runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                }
                main.update { it.copy(documents = emptySet()) }
            }) { Text("Forget ${settings.documents.size} file(s)") }
        }
        Text("Text inside .txt, .md and .csv files is searched; other files are matched by name.", style = MaterialTheme.typography.bodySmall)
        hits?.let { list ->
            if (list.isEmpty()) Text("No results.")
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list) { h ->
                    NovaCard {
                        Text(h.source, style = MaterialTheme.typography.labelMedium)
                        Text(h.text)
                    }
                }
            }
        }
    }
}

private fun searchFiles(app: NovaApp, uris: Set<String>, query: String): List<Hit> = uris.mapNotNull { value ->
    runCatching {
        val uri = Uri.parse(value)
        val resolver = app.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "File"
        var line: String? = null
        val type = resolver.getType(uri).orEmpty()
        if (type.startsWith("text/") || name.endsWith(".md") || name.endsWith(".csv") || name.endsWith(".txt")) {
            resolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                // Read at most about 500k characters so a huge file can't freeze the app.
                val chars = CharArray(500_000)
                var length = 0
                while (length < chars.size) {
                    val n = reader.read(chars, length, chars.size - length)
                    if (n < 0) break
                    length += n
                }
                line = String(chars, 0, length).lineSequence().firstOrNull { it.contains(query, true) }
            }
        }
        when {
            line != null -> Hit("File: $name", line!!.take(200))
            name.contains(query, true) -> Hit("File", name)
            else -> null
        }
    }.getOrNull()
}
