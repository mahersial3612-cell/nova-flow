package com.novaflow.assistant.voice

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.novaflow.assistant.MainActivity
import com.novaflow.assistant.NovaApp
import com.novaflow.assistant.R
import com.novaflow.assistant.actions.Notifications
import com.novaflow.assistant.assistant.Phase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.net.URL
import java.util.zip.ZipInputStream

/** The free offline model (about 40 MB) that lets the phone recognise "Hey Nova" without internet. */
object WakeModel {
    private const val URL_ZIP = "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    private fun dir(context: Context) = File(context.filesDir, "wake-model")

    fun installed(context: Context) = File(dir(context), "ready").exists()

    suspend fun download(context: Context, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val target = dir(context)
        target.deleteRecursively()
        target.mkdirs()
        val connection = URL(URL_ZIP).openConnection().apply { connectTimeout = 20_000; readTimeout = 60_000 }
        var count = 0
        ZipInputStream(connection.getInputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                // Drop the top folder from the zip and refuse paths that escape the target folder.
                val name = entry.name.substringAfter('/')
                if (name.isEmpty()) continue
                val file = File(target, name)
                require(file.canonicalPath.startsWith(target.canonicalPath + File.separator)) { "Bad zip entry" }
                if (entry.isDirectory) file.mkdirs()
                else {
                    file.parentFile?.mkdirs()
                    file.outputStream().use { zip.copyTo(it) }
                    progress(++count)
                }
            }
        }
        require(count > 5) { "The download was incomplete" }
        File(target, "ready").createNewFile()
    }

    fun load(context: Context) = Model(dir(context).absolutePath)
}

/**
 * Foreground service that listens for "Hey Nova" on the device. Nothing is recorded or uploaded,
 * and Android shows a permanent notification and microphone indicator while it runs.
 */
class WakeService : Service(), RecognitionListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = NovaApp.instance
        if (intent?.action == ACTION_STOP) {
            scope.launch {
                app.settings.update { it.copy(wakeEnabled = false) }
                stopSelf()
            }
            return START_NOT_STICKY
        }
        try {
            ServiceCompat.startForeground(
                this, 1, notification(),
                if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
            )
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            scope.launch {
                val loaded = withContext(Dispatchers.IO) { runCatching { WakeModel.load(this@WakeService) }.getOrNull() }
                if (loaded == null) {
                    app.assistant.notice("Wake word model is missing or damaged. Download it again.")
                    stopSelf()
                    return@launch
                }
                model = loaded
                // Pause while Nova is listening or speaking so they don't fight over the microphone.
                app.assistant.state.map { it.phase == Phase.IDLE }.distinctUntilChanged().collectLatest { idle ->
                    if (idle) { delay(700); listen() } else release()
                }
            }
        }
        // Android doesn't allow restarting a microphone service from the background.
        return START_NOT_STICKY
    }

    private fun listen() {
        val m = model ?: return
        if (speech != null) return
        runCatching {
            val r = Recognizer(m, 16000f, "[\"hey nova\", \"[unk]\"]")
            recognizer = r
            speech = SpeechService(r, 16000f).also { it.startListening(this) }
        }.onFailure {
            release()
            NovaApp.instance.assistant.notice("The microphone is busy, so wake word is paused.")
        }
    }

    private fun release() {
        speech?.let { it.stop(); it.shutdown() }
        speech = null
        recognizer?.close()
        recognizer = null
    }

    private fun check(json: String?, key: String) {
        if (speech == null || json == null) return
        val heard = runCatching { JSONObject(json).optString(key) }.getOrDefault("")
        if (heard.contains("hey nova")) {
            release()
            NovaApp.instance.assistant.listen(fromWake = true)
        }
    }

    override fun onPartialResult(hypothesis: String?) = check(hypothesis, "partial")
    override fun onResult(hypothesis: String?) = check(hypothesis, "text")
    override fun onFinalResult(hypothesis: String?) {}
    override fun onError(exception: Exception?) { release() }
    override fun onTimeout() {}

    private fun notification() = NotificationCompat.Builder(this, Notifications.SERVICE)
        .setSmallIcon(R.drawable.ic_mic)
        .setContentTitle("Nova is waiting for \"Hey Nova\"")
        .setContentText("Audio stays on this phone.")
        .setOngoing(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, "Stop", PendingIntent.getService(this, 1, Intent(this, WakeService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE))
        .build()

    override fun onDestroy() {
        scope.cancel()
        release()
        model?.close()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_STOP = "com.novaflow.assistant.STOP_WAKE"
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, WakeService::class.java)) }
        }
        fun stop(context: Context) { context.stopService(Intent(context, WakeService::class.java)) }
    }
}
