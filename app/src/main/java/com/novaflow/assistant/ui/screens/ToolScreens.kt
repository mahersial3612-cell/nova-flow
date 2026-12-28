package com.novaflow.assistant.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.provider.ContactsContract
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novaflow.assistant.NovaApp
import com.novaflow.assistant.actions.FindPhone
import com.novaflow.assistant.actions.NovaNotificationListener
import com.novaflow.assistant.ai.Translator
import com.novaflow.assistant.core.MediaAction
import com.novaflow.assistant.core.VolumeAction
import com.novaflow.assistant.ui.*
import com.novaflow.assistant.voice.Speaker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsScreen(vm: MainViewModel, back: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NovaApp
    val actions = app.assistant.actions
    val settings by vm.settings.collectAsStateWithLifecycle()
    var battery by remember { mutableStateOf(actions.battery()) }
    var music by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { while (true) { battery = actions.battery(); delay(5000) } }

    fun run(command: String) { vm.assistant.submit(command); go("chat") }

    // The system contact picker grants access to just the one number you choose.
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val name = c.getString(0).orEmpty()
                    val number = c.getString(1).orEmpty()
                    vm.update { it.copy(emergencyName = name, emergencyNumber = number) }
                }
            }
        }
    }
    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    Screen("Phone Tools", back) {
        NovaCard {
            Text("Battery", style = MaterialTheme.typography.titleMedium)
            Text(battery)
            TextButton(onClick = {
                runCatching { context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
                    .onFailure { vm.assistant.notice("Battery usage screen isn't available.") }
            }) { Text("See battery usage by app") }
        }
        NovaCard {
            Text("Quick controls", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { actions.flashlight(true) }) { Text("Torch on") }
                Button(onClick = { actions.flashlight(false) }) { Text("Torch off") }
                Button(onClick = { actions.volume(VolumeAction.UP) }) { Text("Volume +") }
                Button(onClick = { actions.volume(VolumeAction.DOWN) }) { Text("Volume -") }
                listOf("camera", "gallery", "calculator", "settings").forEach { name ->
                    OutlinedButton(onClick = { actions.openApp(name) }) { Text(name.replaceFirstChar(Char::uppercase)) }
                }
            }
        }
        NovaCard {
            Text("Music", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(music, { music = it }, Modifier.weight(1f), label = { Text("Song or artist") }, singleLine = true)
                Dictate(settings.urdu) { music = it }
            }
            Button(onClick = { actions.playMusic(music) }) { Text("Search and play") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { actions.media(MediaAction.PREVIOUS) }) { Text("Prev") }
                OutlinedButton(onClick = { actions.media(MediaAction.PLAY) }) { Text("Play") }
                OutlinedButton(onClick = { actions.media(MediaAction.PAUSE) }) { Text("Pause") }
                OutlinedButton(onClick = { actions.media(MediaAction.NEXT) }) { Text("Next") }
            }
            Text("Needs a music app. Streaming may need internet, an account or a subscription.", style = MaterialTheme.typography.bodySmall)
        }
        NovaCard {
            Text("Location and weather", style = MaterialTheme.typography.titleMedium)
            Text("Location is read only when you ask.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(city, { city = it }, label = { Text("City (empty = here)") }, singleLine = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { run(if (city.isBlank()) "weather" else "weather in $city") }) { Text("Weather") }
                Button(onClick = { run("where am i") }) { Text("My location") }
                OutlinedButton(onClick = { actions.nearby("restaurants") }) { Text("Nearby places") }
                OutlinedButton(onClick = { if (city.isNotBlank()) actions.navigate(city) else vm.assistant.notice("Type a destination above.") }) {
                    Text("Navigate")
                }
            }
        }
        NovaCard {
            Text("Emergency contact", style = MaterialTheme.typography.titleMedium)
            Text(if (settings.emergencyNumber.isEmpty()) "Not chosen" else "${settings.emergencyName}: ${settings.emergencyNumber}")
            Button(onClick = {
                runCatching {
                    contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                }.onFailure { vm.assistant.notice("No contacts app found.") }
            }) { Text("Choose contact") }
            var message by remember(settings.emergencyMessage) { mutableStateOf(settings.emergencyMessage) }
            OutlinedTextField(message, { message = it }, Modifier.fillMaxWidth(), label = { Text("Message") })
            TextButton(onClick = { vm.update { it.copy(emergencyMessage = message) } }) { Text("Save message") }
            ToggleRow("Include my location", "Added to the preview before you send", settings.emergencyLocation) { on ->
                vm.update { it.copy(emergencyLocation = on) }
                if (on) location.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }
            Button(
                onClick = { run("emergency") },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            ) { Text("Preview emergency message") }
            Text("Nothing is sent automatically. You confirm, then press send yourself.", style = MaterialTheme.typography.bodySmall)
        }
        NovaCard {
            Text("Find my phone", style = MaterialTheme.typography.titleMedium)
            Text("Say \"Hey Nova, find my phone\" with wake word on. It only works if the phone can hear you. There is no remote or internet tracking; use Google Find My Device for a lost phone.")
            Button(onClick = { FindPhone.start(context) }) { Text("Test the alert") }
        }
        NovaCard(onClick = { go("notifications") }) {
            Text("Notifications", style = MaterialTheme.typography.titleMedium)
            Text("Optional reading and summaries")
        }
    }
}

@Composable
fun TranslatorScreen(vm: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    var toUrdu by remember { mutableStateOf(true) }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val speaker = remember { Speaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.stop() } }

    fun speak() = speaker.speak(output, settings.speechRate, settings.pitch) {}
    fun translate(speakAfter: Boolean) {
        if (input.isBlank()) return
        busy = true
        scope.launch {
            Translator.translate(input, toUrdu).fold(
                { output = it; if (speakAfter) speak() },
                { output = ""; vm.assistant.notice("Translation failed. Connect to the internet once to download the model.") },
            )
            busy = false
        }
    }

    Screen("Live Translator", back) {
        Chips(listOf("English → اردو", "اردو → English"), if (toUrdu) "English → اردو" else "اردو → English") {
            toUrdu = it.startsWith("English"); output = ""
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(input, { input = it }, Modifier.weight(1f), label = { Text("Text") }, minLines = 3)
            Dictate(!toUrdu) { input = it; translate(speakAfter = true) }
        }
        Button(onClick = { translate(false) }, enabled = !busy && input.isNotBlank()) { Text("Translate") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (output.isNotEmpty()) NovaCard {
            Text(output, style = MaterialTheme.typography.titleLarge)
            Row {
                TextButton(onClick = { speak() }) { Text("Speak") }
                TextButton(onClick = { clipboard.setText(AnnotatedString(output)) }) { Text("Copy") }
            }
        }
        Text("Translation runs on the phone after a one-time model download. Spoken Urdu needs an Urdu voice in your phone's text-to-speech settings.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun NotificationsScreen(vm: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NovaApp
    val settings by vm.settings.collectAsStateWithLifecycle()
    val apps = remember { app.assistant.actions.installedApps() }
    var granted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            granted = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
            delay(1000)
        }
    }

    Screen("Notifications", back) {
        Text("Nova sees notifications only if you allow access, and only from apps you select. They are kept in memory, not saved.")
        Text(if (granted) "Access: allowed" else "Access: not allowed")
        Button(onClick = {
            runCatching { context.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                .onFailure { vm.assistant.notice("Open Android Settings and search for Notification access.") }
        }) { Text("Open access settings") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.assistant.submit("read my notifications") }) { Text("Read") }
            Button(onClick = { vm.assistant.submit("summarize my notifications") }) { Text("Summarize") }
            TextButton(onClick = { NovaNotificationListener.clear() }) { Text("Clear") }
        }
        ToggleRow("AI summaries", "Sends selected notification text to your AI backend", settings.notificationAi) { on ->
            vm.update { it.copy(notificationAi = on) }
        }
        Text("Choose apps", style = MaterialTheme.typography.titleMedium)
        apps.forEach { (label, pkg) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(pkg in settings.notificationApps, { on ->
                    vm.update { s -> s.copy(notificationApps = if (on) s.notificationApps + pkg else s.notificationApps - pkg) }
                })
                Text(label)
            }
        }
    }
}
