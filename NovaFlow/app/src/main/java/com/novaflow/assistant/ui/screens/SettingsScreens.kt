package com.novaflow.assistant.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.novaflow.assistant.NovaApp
import com.novaflow.assistant.ai.AiClient
import com.novaflow.assistant.data.Crypto
import com.novaflow.assistant.ui.*
import com.novaflow.assistant.voice.WakeModel
import com.novaflow.assistant.voice.WakeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun openSettings(vm: MainViewModel, context: android.content.Context, intent: Intent) {
    runCatching { context.startActivity(intent) }.onFailure { vm.assistant.notice("That settings screen isn't available on this phone.") }
}

private fun appDetails(context: android.content.Context) =
    Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

@Composable
fun BluetoothScreen(vm: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NovaApp
    var device by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 31) permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        while (true) { device = app.assistant.bluetooth.connectedName(); delay(1500) }
    }
    Screen("Bluetooth Settings", back) {
        NovaCard {
            Text(if (device != null) "Connected: $device" else "No Bluetooth audio device connected", style = MaterialTheme.typography.titleMedium)
            Text(
                if (app.assistant.bluetooth.hasMic()) "This device has a microphone. Nova uses it for commands."
                else "No headset microphone found, so the phone microphone is used. Replies still play on the earbuds."
            )
            Button(onClick = { openSettings(vm, context, Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS)) }) { Text("Pair or connect") }
            Button(onClick = { vm.assistant.listen() }) { Text("Test earbud microphone") }
        }
        NovaCard {
            Text("Earbud button", style = MaterialTheme.typography.titleMedium)
            Text("Long-press the button (on many earbuds) to start a voice command. Android will ask which assistant to use: choose Nova Flow and \"Always\". Some earbuds are hard-wired to Google Assistant.")
        }
        Text("Earbuds must be connected and in range. For \"Hey Nova\" on the earbuds, turn it on in Wake Word Settings.")
    }
}

@Composable
fun WakeScreen(vm: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as NovaApp
    val settings by vm.settings.collectAsStateWithLifecycle()
    var installed by remember { mutableStateOf(WakeModel.installed(context)) }
    var progress by remember { mutableStateOf<Int?>(null) }
    var overlay by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (true) { overlay = AndroidSettings.canDrawOverlays(context); delay(1000) } }

    fun enable() {
        vm.update { it.copy(wakeEnabled = true) }
        WakeService.start(context)
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (app.assistant.actions.has(Manifest.permission.RECORD_AUDIO)) enable()
        else vm.assistant.notice("The wake word can't work without the microphone permission.")
    }

    val status by WakeService.status.collectAsStateWithLifecycle()
    var unrestricted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val power = context.getSystemService(android.os.PowerManager::class.java)
        while (true) { unrestricted = power.isIgnoringBatteryOptimizations(context.packageName); delay(1000) }
    }
    val phonePermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        vm.assistant.notice(if (r.values.all { it }) "Phone permissions allowed." else "Some permissions are still off.")
    }

    Screen("Wake Word Settings", back) {
        Text(status.label, style = MaterialTheme.typography.titleMedium)
        NovaCard {
            Text("1. Offline wake word model", style = MaterialTheme.typography.titleMedium)
            Text(if (installed) "Installed" else "About 40 MB. Downloaded once from alphacephei.com (Vosk).")
            Button(enabled = progress == null, onClick = {
                progress = 0
                // App scope, so leaving this screen doesn't cancel the download.
                app.scope.launch {
                    try {
                        WakeModel.download(app) { n -> app.scope.launch(Dispatchers.Main) { progress = n } }
                        installed = true
                    } catch (e: Exception) {
                        vm.assistant.notice("Download failed: ${e.message}. Check internet and storage.")
                    }
                    withContext(Dispatchers.Main) { progress = null }
                }
            }) { Text(if (installed) "Download again" else "Download") }
            progress?.let {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Unpacked $it files")
            }
        }
        NovaCard {
            ToggleRow("2. Listen for \"Hey Nova\"", "Shows a permanent notification. Audio never leaves the phone.", settings.wakeEnabled) { on ->
                if (!on) {
                    vm.update { it.copy(wakeEnabled = false) }
                    WakeService.stop(context)
                } else if (!installed) {
                    vm.assistant.notice("Download the model first.")
                } else {
                    val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
                    if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
                    if (Build.VERSION.SDK_INT >= 31) wanted += Manifest.permission.BLUETOOTH_CONNECT
                    permissions.launch(wanted.toTypedArray())
                }
            }
        }
        NovaCard {
            ToggleRow("Hear from further away", "Also wakes on just \"Nova\". More false starts.", settings.wakeSensitive) { on ->
                vm.update { it.copy(wakeSensitive = on) }
            }
            ToggleRow("Wake word on earbud microphone", "Music sounds worse and both batteries drain faster. Not every earbud supports it.", settings.earbudWake) { on ->
                vm.update { it.copy(earbudWake = on) }
            }
            ToggleRow("Calls and SMS while phone is locked", "Anyone who can say \"yes\" near your phone could use this.", settings.lockedPhoneCalls) { on ->
                vm.update { it.copy(lockedPhoneCalls = on) }
            }
            Button(onClick = {
                phonePermissions.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS))
            }) { Text("Allow contacts, calls and SMS now") }
        }
        NovaCard {
            Text("3. Open apps from the background (optional)", style = MaterialTheme.typography.titleMedium)
            Text(if (overlay) "Allowed" else "Without this, Nova shows a notification you tap to open the app.")
            Button(onClick = {
                openSettings(vm, context, Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            }) { Text("Allow \"Display over other apps\"") }
        }
        NovaCard {
            Text("Battery and limits", style = MaterialTheme.typography.titleMedium)
            Text("Continuous listening uses battery; turn it off when not needed. Some phones (Xiaomi, Oppo, Vivo, Huawei, Infinix, Tecno) stop background apps: set Nova Flow's battery use to Unrestricted. After a restart, open Nova once to resume.")
            Text(if (unrestricted) "Battery optimization: off for Nova" else "Battery optimization is on and may stop listening.")
            if (!unrestricted) Button(onClick = {
                openSettings(vm, context, Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            }) { Text("Allow background running") }
            Button(onClick = { openSettings(vm, context, appDetails(context)) }) { Text("App battery settings") }
        }
    }
}

@Composable
fun AiSettingsScreen(vm: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var url by remember(settings.backendUrl) { mutableStateOf(settings.backendUrl) }
    var token by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }

    Screen("AI Settings", back) {
        NovaCard {
            Text("AI backend", style = MaterialTheme.typography.titleMedium)
            Text("Set up once using README section \"AI setup\". Your AI provider key stays on the server, not in this app.")
            OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), label = { Text("Backend URL (https://...)") }, singleLine = true)
            OutlinedTextField(
                token, { token = it.trim() }, Modifier.fillMaxWidth(),
                label = { Text(if (settings.backendTokenEncrypted.isEmpty()) "App password (APP_TOKEN)" else "App password saved. Type to replace") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(),
            )
            Text(if (AiClient.isConfigured(settings)) "Status: saved. Press Test connection." else "Status: not set up")
            Button(onClick = {
                if (url.isNotEmpty() && "://" !in url) url = "https://$url"
                if (!url.startsWith("https://") || url.length < 12) result = "Enter your Worker address (https://...)"
                else if (token.isEmpty() && settings.backendTokenEncrypted.isEmpty()) result = "Enter the APP_TOKEN too."
                else {
                    vm.update {
                        it.copy(backendUrl = url, backendTokenEncrypted = if (token.isEmpty()) it.backendTokenEncrypted else Crypto.encrypt(token))
                    }
                    token = ""
                    result = "Saved."
                }
            }) { Text("Save") }
            Button(enabled = AiClient.isConfigured(settings), onClick = {
                result = "Testing..."
                scope.launch {
                    result = try {
                        "Works: " + AiClient.chat(settings, "Reply very briefly.", listOf("user" to "Say hello"))
                    } catch (e: Exception) {
                        "Failed: ${e.message}"
                    }
                }
            }) { Text("Test connection") }
            if (result.isNotEmpty()) Text(result)
        }
        NovaCard {
            Text("Personality", style = MaterialTheme.typography.titleMedium)
            listOf("Friendly", "Professional", "Educational", "Simple").forEach { p ->
                FilterChip(settings.personality == p, { vm.update { it.copy(personality = p) } }, { Text(p) })
            }
            Chips(listOf("Short", "Detailed"), if (settings.detailed) "Detailed" else "Short") { c ->
                vm.update { it.copy(detailed = c == "Detailed") }
            }
            Chips(listOf("English", "اردو"), if (settings.urdu) "اردو" else "English") { c -> vm.update { it.copy(urdu = c == "اردو") } }
        }
        NovaCard {
            Text("Voice", style = MaterialTheme.typography.titleMedium)
            ToggleRow("Speak replies", "", settings.speakReplies) { on -> vm.update { it.copy(speakReplies = on) } }
            var rate by remember(settings.speechRate) { mutableFloatStateOf(settings.speechRate) }
            Text("Speed %.1fx".format(rate))
            Slider(rate, { rate = it }, valueRange = 0.5f..2f, onValueChangeFinished = { vm.update { it.copy(speechRate = rate) } })
            var pitch by remember(settings.pitch) { mutableFloatStateOf(settings.pitch) }
            Text("Pitch %.1f".format(pitch))
            Slider(pitch, { pitch = it }, valueRange = 0.5f..1.8f, onValueChangeFinished = { vm.update { it.copy(pitch = pitch) } })
            TextButton(onClick = { openSettings(vm, context, Intent("com.android.settings.TTS_SETTINGS")) }) {
                Text("Choose voices / install Urdu")
            }
        }
    }
}

private fun biometricAvailable(context: android.content.Context) =
    BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

@Composable
fun LockScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var failures by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    fun biometric() {
        val activity = context as? FragmentActivity ?: return
        val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(context), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = vm.setLocked(false)
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Nova Flow")
                .setNegativeButtonText("Use PIN")
                .build()
        )
    }
    LaunchedEffect(Unit) { if (settings.biometric && biometricAvailable(context)) biometric() }

    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Orb(120.dp, active = false)
        Text("Nova Flow is locked", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            pin, { pin = it.filter(Char::isDigit).take(8) }, label = { Text("PIN") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        )
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Button(enabled = pin.length >= 4 && !busy, onClick = {
            busy = true
            scope.launch {
                val ok = withContext(Dispatchers.Default) { Crypto.checkPin(pin, settings.pinHash) }
                pin = ""
                if (ok) vm.setLocked(false)
                else {
                    failures++
                    if (failures >= 5) {
                        error = "Too many tries. Wait 30 seconds."
                        delay(30_000)
                        failures = 0
                        error = ""
                    } else error = "Wrong PIN"
                }
                busy = false
            }
        }) { Text("Unlock") }
        if (settings.biometric && biometricAvailable(context)) TextButton(onClick = { biometric() }) { Text("Use fingerprint or face") }
    }
}

@Composable
fun PrivacyScreen(vm: MainViewModel, back: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var settingPin by remember { mutableStateOf(false) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.assistant.notice(if (granted) "Notifications allowed." else "Notifications are off. Reminders won't appear.")
    }

    Screen("Privacy Settings", back) {
        NovaCard {
            ToggleRow("App lock (PIN)", "Locks the app and blocks private voice commands", settings.lockEnabled) { on ->
                if (on) settingPin = true
                else vm.update { it.copy(lockEnabled = false, pinHash = "", biometric = false) }
            }
            if (settings.lockEnabled) {
                ToggleRow("Fingerprint or face", if (biometricAvailable(context)) "" else "Not set up on this phone", settings.biometric) { on ->
                    if (biometricAvailable(context)) vm.update { it.copy(biometric = on) }
                }
                TextButton(onClick = { settingPin = true }) { Text("Change PIN") }
            }
        }
        NovaCard {
            ToggleRow("Save command history", "Turning off stops new entries", settings.saveHistory) { on ->
                vm.update { it.copy(saveHistory = on) }
            }
        }
        NovaCard {
            Text("Permissions, and why", style = MaterialTheme.typography.titleMedium)
            Text(
                "Microphone: hearing your commands and the wake word.\n" +
                    "Contacts: finding who to call or message.\n" +
                    "Phone and SMS: calling and sending, only after you confirm.\n" +
                    "Location: weather, emergency link, place reminders.\n" +
                    "\"All the time\" location: only for place reminders.\n" +
                    "Notifications: showing reminders.\n" +
                    "Nearby devices: using Bluetooth earbuds.\n" +
                    "Display over apps: opening apps from the background.\n" +
                    "Do Not Disturb and Notification access: optional, turned on by you."
            )
            if (Build.VERSION.SDK_INT >= 33) {
                Button(onClick = { notifications.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow reminders") }
            }
            Button(onClick = { openSettings(vm, context, appDetails(context)) }) { Text("Review or remove permissions") }
        }
        Text("Data stays in this app's private storage and is excluded from backups. The database itself is not separately encrypted; Android's device encryption protects it. Text sent to AI chat goes to your backend and AI provider.")
    }

    if (settingPin) {
        var first by remember { mutableStateOf("") }
        var second by remember { mutableStateOf("") }
        val number = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
        FormDialog("Set PIN (4 to 8 digits)", { settingPin = false }, {
            scope.launch {
                val hash = withContext(Dispatchers.Default) { Crypto.hashPin(first) }
                vm.setLocked(false)
                vm.update { it.copy(lockEnabled = true, pinHash = hash) }
                settingPin = false
            }
        }, saveEnabled = first.length >= 4 && first == second) {
            OutlinedTextField(first, { first = it.filter(Char::isDigit).take(8) }, label = { Text("PIN") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = number)
            OutlinedTextField(second, { second = it.filter(Char::isDigit).take(8) }, label = { Text("Repeat PIN") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = number)
            Text("If you forget the PIN, clear the app's data in Android settings (this erases notes).")
        }
    }
}

@Composable
fun AboutScreen(back: () -> Unit) {
    Screen("About", back) {
        Orb(140.dp, active = false, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("Nova Flow 1.0", style = MaterialTheme.typography.headlineSmall)
        Text("A personal voice assistant in English and Urdu. Wake phrase: \"Hey Nova!\"")
        NovaCard {
            Text("Try saying", style = MaterialTheme.typography.titleMedium)
            Text(
                "Open WhatsApp\nTurn on flashlight\nSet an alarm at 7 am\nRemind me to study at 6 pm\n" +
                    "Remember this: homework is due tomorrow\nCall Ali\nMessage Sara saying I'm on my way\n" +
                    "Play music\nWeather in Lahore\nTranslate good morning to Urdu\nStart study mode\nFind my phone\n" +
                    "یوٹیوب کھولو\nٹارچ بند کرو"
            )
        }
        Text("Wake word: Vosk (Apache 2.0). Translation: Google ML Kit. Weather: Open-Meteo.")
    }
}
