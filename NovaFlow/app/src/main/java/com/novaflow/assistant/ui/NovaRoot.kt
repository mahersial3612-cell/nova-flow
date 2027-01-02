package com.novaflow.assistant.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.novaflow.assistant.actions.FindPhone
import com.novaflow.assistant.ui.screens.*
import kotlinx.coroutines.delay

@Composable
fun NovaRoot() {
    val vm: MainViewModel = viewModel()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val state by vm.state.collectAsStateWithLifecycle()
    val locked by vm.locked.collectAsStateWithLifecycle()
    val alert by FindPhone.active.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var splash by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(Unit) { delay(1500); splash = false }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        vm.assistant.permissionResult(result.values.any { it })
    }

    Box(Modifier.fillMaxSize().background(screenGradient)) {
        when {
            splash || !settings.loaded -> Splash()
            settings.lockEnabled && locked -> LockScreen(vm)
            else -> NovaNav(vm)
        }

        // Each permission is explained before Android's own dialog appears.
        if (state.permissionRequest.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { vm.assistant.permissionResult(false) },
                title = { Text("Permission needed") },
                text = { Text(state.permissionReason) },
                confirmButton = {
                    TextButton(onClick = {
                        var wanted = state.permissionRequest
                        if (Manifest.permission.RECORD_AUDIO in wanted && android.os.Build.VERSION.SDK_INT >= 31) {
                            wanted = wanted + Manifest.permission.BLUETOOTH_CONNECT
                        }
                        permissionLauncher.launch(wanted.toTypedArray())
                    }) { Text("Continue") }
                },
                dismissButton = { TextButton(onClick = { vm.assistant.permissionResult(false) }) { Text("Not now") } },
            )
        }

        state.error?.let { message ->
            LaunchedEffect(message) { delay(6000); vm.assistant.clearError() }
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
                action = { TextButton(onClick = vm.assistant::clearError) { Text("OK") } },
            ) { Text(message) }
        }

        if (alert) {
            var bright by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) { while (true) { delay(400); bright = !bright } }
            Column(
                Modifier.fillMaxSize().background(if (bright) Color.White else Color(0xFF9B5CFF)),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("I'M HERE!", color = Color.Black, style = MaterialTheme.typography.displayMedium)
                Button(onClick = { FindPhone.stop(context) }, Modifier.padding(32.dp)) { Text("STOP ALERT") }
            }
        }
    }
}

@Composable
private fun Splash() {
    var shown by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(900), label = "splash")
    LaunchedEffect(Unit) { shown = true }
    Column(
        Modifier.fillMaxSize().alpha(alpha),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Orb(200.dp, active = true)
        Text("NOVA FLOW", style = MaterialTheme.typography.headlineLarge)
        Text("Say \"Hey Nova!\"", color = MaterialTheme.colorScheme.tertiary)
    }
}

@Composable
private fun NovaNav(vm: MainViewModel) {
    val nav = rememberNavController()
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    NavHost(nav, startDestination = "home") {
        composable("home") { HomeScreen(vm, go) }
        composable("chat") { ChatScreen(vm, back, go) }
        composable("voice") { VoiceScreen(vm, back, go) }
        composable("notes") { NotesScreen(vm, back) }
        composable("planner") { PlannerScreen(back) }
        composable("automation") { AutomationScreen(vm, back, go) }
        composable("history") { HistoryScreen(vm, back, go) }
        composable("memory") { MemoryScreen(vm, back) }
        composable("search") { SearchScreen(vm, back) }
        composable("tools") { ToolsScreen(vm, back, go) }
        composable("translator") { TranslatorScreen(vm, back) }
        composable("notifications") { NotificationsScreen(vm, back) }
        composable("bluetooth") { BluetoothScreen(vm, back) }
        composable("wake") { WakeScreen(vm, back) }
        composable("ai") { AiSettingsScreen(vm, back) }
        composable("privacy") { PrivacyScreen(vm, back) }
        composable("about") { AboutScreen(back) }
    }
}
