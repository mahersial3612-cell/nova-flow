package com.novaflow.assistant.actions

import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.CancellationSignal
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.novaflow.assistant.NovaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

object LocationHelper {
    /** Returns null if location is off or unavailable. The caller checks the permission. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): Location? {
        val lm = context.getSystemService(LocationManager::class.java)
        val providers = lm.getProviders(true)
        val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { it in providers } ?: return null
        return runCatching {
            if (Build.VERSION.SDK_INT >= 30) {
                withTimeoutOrNull(15_000) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        val signal = CancellationSignal()
                        cont.invokeOnCancellation { signal.cancel() }
                        lm.getCurrentLocation(provider, signal, context.mainExecutor) { cont.resume(it) }
                    }
                } ?: lm.getLastKnownLocation(provider)
            } else {
                lm.getLastKnownLocation(provider)
            }
        }.getOrNull()
    }
}

/** Loud alarm, blinking torch and a full-screen alert. Works only when this phone can hear you. */
object FindPhone {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active
    private var player: MediaPlayer? = null
    private var blink: Job? = null
    private var oldVolume = -1

    fun start(context: Context) {
        if (_active.value) return
        _active.value = true
        val app = context.applicationContext
        val am = app.getSystemService(AudioManager::class.java)
        runCatching {
            oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        }
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                setDataSource(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                isLooping = true
                prepare()
                start()
            }
        }
        val cm = app.getSystemService(CameraManager::class.java)
        blink = CoroutineScope(Dispatchers.Default).launch {
            val id = runCatching { cm.cameraIdList.first() }.getOrNull() ?: return@launch
            var on = false
            try {
                // Stops itself after 2 minutes so it can't drain the battery.
                var ticks = 0
                while (isActive && ticks++ < 240) {
                    on = !on
                    runCatching { cm.setTorchMode(id, on) }
                    delay(500)
                }
                if (isActive) stop(app)
            } finally {
                runCatching { cm.setTorchMode(id, false) }
            }
        }
        Notifications.show(app, 9002, "Find my phone", "Open Nova Flow and press Stop.")
    }

    fun stop(context: Context) {
        if (!_active.value) return
        _active.value = false
        blink?.cancel()
        runCatching { player?.stop(); player?.release() }
        player = null
        if (oldVolume >= 0) runCatching {
            context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0)
        }
    }
}

data class SeenNotification(val app: String, val title: String, val text: String)

/** Only runs after the user grants Notification access. Keeps the latest items in memory, never on disk. */
class NovaNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val allowed = NovaApp.instance.settings.value.notificationApps
        if (sbn.packageName !in allowed || sbn.isOngoing) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return
        val label = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        synchronized(recent) {
            recent.removeAll { it.app == label && it.title == title && it.text == text }
            recent.add(0, SeenNotification(label, title, text))
            while (recent.size > 30) recent.removeAt(recent.lastIndex)
        }
    }

    companion object {
        private val recent = mutableListOf<SeenNotification>()
        fun latest(): List<SeenNotification> = synchronized(recent) { recent.toList() }
        fun clear() = synchronized(recent) { recent.clear() }
    }
}
