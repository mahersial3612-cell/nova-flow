package com.novaflow.assistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.novaflow.assistant.ai.AiClient
import com.novaflow.assistant.assistant.Phase
import com.novaflow.assistant.voice.WakeService
import com.novaflow.assistant.ui.*
import com.novaflow.assistant.ui.theme.NovaBlue
import com.novaflow.assistant.ui.theme.NovaPurple
import java.time.LocalTime

private data class Tile(val label: String, val route: String, val icon: ImageVector)

private val tiles = listOf(
    Tile("AI Chat", "chat", Icons.AutoMirrored.Filled.Chat),
    Tile("Voice", "voice", Icons.Default.Mic),
    Tile("Notes", "notes", Icons.Default.EditNote),
    Tile("Planner", "planner", Icons.Default.CalendarMonth),
    Tile("Automation", "automation", Icons.Default.AutoAwesome),
    Tile("Translator", "translator", Icons.Default.Translate),
    Tile("Search", "search", Icons.Default.Search),
    Tile("Phone Tools", "tools", Icons.Default.PhoneAndroid),
    Tile("History", "history", Icons.Default.History),
    Tile("Memory", "memory", Icons.Default.Psychology),
    Tile("Bluetooth", "bluetooth", Icons.Default.Bluetooth),
    Tile("Wake Word", "wake", Icons.Default.Hearing),
    Tile("AI Settings", "ai", Icons.Default.Tune),
    Tile("Privacy", "privacy", Icons.Default.Lock),
    Tile("About", "about", Icons.Default.Info),
)

@Composable
fun MicButton(listening: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(76.dp)
            .shadow(24.dp, CircleShape, ambientColor = NovaPurple, spotColor = NovaBlue)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(NovaBlue, NovaPurple)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, "Microphone", Modifier.size(34.dp), tint = Color.White)
    }
}

@Composable
fun HomeScreen(vm: MainViewModel, go: (String) -> Unit) {
    val online by vm.online.collectAsStateWithLifecycle()
    val frequent by vm.frequent.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val library: LibraryViewModel = viewModel()
    val memories by library.memories.collectAsStateWithLifecycle()
    val planner: PlannerViewModel = viewModel()
    val tasks by planner.tasks.collectAsStateWithLifecycle()
    val hour = LocalTime.now().hour

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (hour < 12) "Good morning" else if (hour < 17) "Good afternoon" else "Good evening",
            style = MaterialTheme.typography.headlineMedium,
        )
        AssistChip(
            onClick = {},
            label = { Text(if (online) "● Online" else "● Offline") },
            colors = AssistChipDefaults.assistChipColors(labelColor = if (online) Color(0xFF5CFFA8) else Color(0xFFFFB35C)),
        )
        val wake by WakeService.status.collectAsStateWithLifecycle()
        TextButton(onClick = { go("wake") }) { Text(wake.label) }
        Orb(150.dp, active = false, modifier = Modifier.clickable { go("voice") })
        MicButton(false) { go("voice"); vm.assistant.listen() }

        val open = tasks.count { !it.done }
        NovaCard(onClick = { go("planner") }) {
            Text("Today's progress", style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(
                progress = { if (tasks.isEmpty()) 0f else (tasks.size - open).toFloat() / tasks.size },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("$open task(s) open")
        }

        // Smart suggestions: time of day, what you use often, and favourites you saved.
        val byTime = when {
            hour < 11 -> "start morning routine"
            hour in 15..21 -> "start study mode"
            else -> "check battery"
        }
        val favourites = if (settings.memoryEnabled) memories
            .filter { it.kind == "Favorite app" || it.kind == "Common command" }
            .map { if (it.kind == "Favorite app") "open ${it.value}" else it.value } else emptyList()
        NovaCard {
            Text("Suggestions", style = MaterialTheme.typography.titleMedium)
            (favourites + frequent.map { it.input } + byTime).distinct().take(5).forEach { s ->
                SuggestionChip(onClick = { go("chat"); vm.assistant.submit(s) }, label = { Text(s) })
            }
        }

        tiles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { tile ->
                    NovaCard(Modifier.weight(1f), onClick = { go(tile.route) }) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(tile.icon, null, tint = MaterialTheme.colorScheme.tertiary)
                            Text(tile.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PendingCard(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val pending = state.pending ?: return
    NovaCard {
        Text(pending.title, style = MaterialTheme.typography.titleMedium)
        Text(pending.preview)
        pending.options.forEach { option ->
            Button(onClick = { vm.assistant.choose(option) }, Modifier.fillMaxWidth()) { Text(option.label) }
        }
        OutlinedButton(onClick = vm.assistant::cancelPending, Modifier.fillMaxWidth()) { Text("Cancel") }
    }
}

@Composable
fun ChatScreen(vm: MainViewModel, back: () -> Unit, go: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) list.animateScrollToItem(state.messages.size - 1)
    }

    Screen("AI Chat", back, scroll = false) {
        if (!AiClient.isConfigured(settings)) {
            OutlinedButton(onClick = { go("ai") }, Modifier.fillMaxWidth()) { Text("AI chat is not set up. Open AI Settings") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.messages) { m ->
                Box(Modifier.fillMaxWidth(), contentAlignment = if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
                    Surface(
                        color = if (m.fromUser) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.widthIn(max = 300.dp),
                    ) { Text(m.text, Modifier.padding(12.dp)) }
                }
            }
        }
        if (state.phase == Phase.THINKING) LinearProgressIndicator(Modifier.fillMaxWidth())
        PendingCard(vm)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text("Type a command or question") }, maxLines = 3)
            IconButton(onClick = { vm.assistant.listen() }) { Icon(Icons.Default.Mic, "Speak") }
            IconButton(onClick = { vm.assistant.submit(input); input = "" }, enabled = input.isNotBlank()) {
                Icon(Icons.AutoMirrored.Filled.Send, "Send")
            }
        }
        TextButton(onClick = vm.assistant::clearChat) { Text("Clear chat view") }
    }
}

@Composable
fun VoiceScreen(vm: MainViewModel, back: () -> Unit, go: (String) -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    Screen("Voice Assistant", back) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Orb(220.dp, active = state.phase != Phase.IDLE)
            Text(
                when (state.phase) {
                    Phase.IDLE -> "Microphone off"
                    Phase.LISTENING -> "● Microphone on: listening"
                    Phase.THINKING -> "Thinking"
                    Phase.SPEAKING -> "Speaking"
                },
                color = if (state.phase == Phase.LISTENING) Color(0xFF5CFFA8) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                state.partial.ifEmpty { state.messages.lastOrNull()?.text ?: "Tap the mic and speak" },
                style = MaterialTheme.typography.titleMedium,
            )
            MicButton(state.phase != Phase.IDLE) { if (state.phase == Phase.IDLE) vm.assistant.listen() else vm.assistant.stop() }
            Chips(listOf("English", "اردو"), if (settings.urdu) "اردو" else "English") { choice ->
                vm.update { it.copy(urdu = choice == "اردو") }
            }
        }
        PendingCard(vm)
        ToggleRow("Continuous conversation", "Listen again after each reply. Say \"stop listening\" to end.", settings.continuous) { on ->
            vm.update { it.copy(continuous = on) }
        }
        TextButton(onClick = { go("chat") }) { Text("Open the full conversation") }
    }
}
