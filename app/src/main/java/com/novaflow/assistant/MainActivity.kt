package com.novaflow.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.novaflow.assistant.ui.NovaRoot
import com.novaflow.assistant.ui.theme.NovaTheme
import com.novaflow.assistant.voice.WakeModel
import com.novaflow.assistant.voice.WakeService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { NovaTheme { NovaRoot() } }
        if (savedInstanceState == null) handleVoiceIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleVoiceIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        val app = application as NovaApp
        lifecycleScope.launch {
            val s = app.settings.awaitLoaded()
            if (s.wakeEnabled && WakeModel.installed(app) && app.assistant.actions.has(android.Manifest.permission.RECORD_AUDIO)) {
                WakeService.start(app)
            }
        }
    }

    /** Earbud / headset long-press and the system assist gesture arrive here. */
    private fun handleVoiceIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VOICE_COMMAND || intent?.action == Intent.ACTION_ASSIST) {
            val app = application as NovaApp
            lifecycleScope.launch {
                app.settings.awaitLoaded()
                app.locked.first { !it }
                app.assistant.listen()
            }
        }
    }
}
