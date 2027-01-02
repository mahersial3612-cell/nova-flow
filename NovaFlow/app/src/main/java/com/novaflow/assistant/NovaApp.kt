package com.novaflow.assistant

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.SystemClock
import com.novaflow.assistant.actions.BatteryWorker
import com.novaflow.assistant.actions.Notifications
import com.novaflow.assistant.ai.NetworkMonitor
import com.novaflow.assistant.assistant.Assistant
import com.novaflow.assistant.data.NovaDatabase
import com.novaflow.assistant.data.Routine
import com.novaflow.assistant.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NovaApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var settings: SettingsStore private set
    lateinit var network: NetworkMonitor private set
    lateinit var database: NovaDatabase private set
    lateinit var assistant: Assistant private set

    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> = _locked
    private var backgroundAt = 0L
    private var visible = 0

    override fun onCreate() {
        super.onCreate()
        instance = this
        Notifications.createChannels(this)
        settings = SettingsStore(this, scope)
        network = NetworkMonitor(this)
        database = NovaDatabase.get(this)
        assistant = Assistant(this, scope, database.dao(), settings, network)
        assistant.locked = true
        BatteryWorker.schedule(this)

        scope.launch {
            val enabled = settings.awaitLoaded().lockEnabled
            setLocked(enabled)
            seedRoutines()
        }
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                if (visible++ == 0) {
                    inForeground = true
                    // A short grace period so choosing a contact or file doesn't ask for the PIN again.
                    val away = SystemClock.elapsedRealtime() - backgroundAt
                    if (backgroundAt != 0L && away < 30_000 && !_locked.value) assistant.locked = false
                    else if (backgroundAt != 0L && settings.value.lockEnabled) setLocked(true)
                }
            }
            override fun onActivityStopped(activity: Activity) {
                if (--visible == 0) {
                    inForeground = false
                    backgroundAt = SystemClock.elapsedRealtime()
                    // Voice commands from the background never read private data.
                    if (settings.value.lockEnabled) assistant.locked = true
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    fun setLocked(value: Boolean) {
        _locked.value = value
        assistant.locked = value
    }

    private suspend fun seedRoutines() {
        val prefs = getSharedPreferences("seed", MODE_PRIVATE)
        if (prefs.getBoolean("done", false)) return
        val dao = database.dao()
        dao.save(Routine(name = "Study Mode", steps = "turn on do not disturb\nstart study timer 25 minutes"))
        dao.save(Routine(name = "Morning Routine", steps = "check battery\nweather\nplay music"))
        prefs.edit().putBoolean("done", true).apply()
    }

    companion object {
        lateinit var instance: NovaApp private set
        var inForeground = false
            private set
    }
}
