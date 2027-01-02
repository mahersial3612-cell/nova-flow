package com.novaflow.assistant.voice

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/** Wraps Android SpeechRecognizer. Must be used on the main thread. */
class SpeechInput(private val context: Context) {
    private var recognizer: SpeechRecognizer? = null

    fun start(urdu: Boolean, offline: Boolean, onPartial: (String) -> Unit, onResult: (String) -> Unit, fail: (String) -> Unit) {
        cancel()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            fail("Speech recognition isn't available. Install or enable the Google app.")
            return
        }
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            private fun text(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            override fun onPartialResults(partialResults: Bundle?) { text(partialResults).takeIf { it.isNotEmpty() }?.let(onPartial) }
            override fun onResults(results: Bundle?) {
                val t = text(results)
                cancel()
                if (t.isEmpty()) fail(if (urdu) "میں سمجھ نہیں سکی۔" else "I didn't catch that.") else onResult(t)
            }
            override fun onError(error: Int) {
                cancel()
                fail(
                    when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> if (urdu) "مائیکروفون کی اجازت چاہیے۔" else "Microphone permission is needed."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            if (urdu) "آواز پہچاننے کے لیے انٹرنیٹ چاہیے۔" else "Speech recognition needs internet. Download offline speech in Google voice settings."
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> if (urdu) "مجھے کچھ سنائی نہیں دیا۔" else "I didn't hear anything."
                        SpeechRecognizer.ERROR_AUDIO -> if (urdu) "مائیک میں مسئلہ ہے۔ شاید کوئی اور ایپ استعمال کر رہی ہے۔" else "Microphone problem. Another app may be using it."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> if (urdu) "دوبارہ کوشش کریں۔" else "The recognizer is busy. Try again."
                        12, 13 -> if (urdu) "یہ زبان آواز پہچاننے کے لیے انسٹال نہیں۔" else "This language isn't installed for speech recognition."
                        else -> "Speech recognition failed (code $error)."
                    }
                )
            }
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val tag = if (urdu) "ur-PK" else "en-US"
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
        )
    }

    fun cancel() {
        recognizer?.let { runCatching { it.cancel(); it.destroy() } }
        recognizer = null
    }
}

class Speaker(context: Context) {
    private var ready = false
    private var onDone: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { ready = it == TextToSpeech.SUCCESS }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finish()
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) = finish()
        })
    }

    private fun finish() {
        main.post { val next = onDone; onDone = null; next?.invoke() }
    }

    var onMissingVoice: (() -> Unit)? = null

    fun speak(text: String, rate: Float, pitch: Float, done: () -> Unit) {
        if (!ready) { done(); return }
        val urdu = text.any { it in '\u0600'..'\u06FF' }
        val locale = if (urdu) Locale("ur", "PK") else Locale.US
        if (tts.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) { onMissingVoice?.invoke(); done(); return }
        tts.language = locale
        tts.setSpeechRate(rate)
        tts.setPitch(pitch)
        onDone = done
        if (tts.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "nova") != TextToSpeech.SUCCESS) finish()
    }

    fun stop() {
        onDone = null
        tts.stop()
    }
}

/** Routes the microphone to Bluetooth earbuds while Nova is listening. */
class BluetoothAudio(context: Context) {
    private val am = context.getSystemService(AudioManager::class.java)
    private var previousMode: Int? = null

    private val _changes = MutableStateFlow(0)
    /** Increases whenever an audio device connects or disconnects. */
    val changes: StateFlow<Int> = _changes

    init {
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                if (added.any { isBluetooth(it) }) _changes.value++
            }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                if (removed.any { isBluetooth(it) }) _changes.value++
            }
        }, Handler(Looper.getMainLooper()))
    }

    private fun isHeadsetMic(type: Int) = type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
        (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_BLE_HEADSET)

    private fun isBluetooth(d: AudioDeviceInfo) = isHeadsetMic(d.type) || d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP

    private fun headset() = am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { isHeadsetMic(it.type) }

    /** Some Bluetooth devices only play sound and have no microphone. */
    fun hasMic() = headset() != null

    fun connectedName(): String? = headset()?.productName?.toString()
        ?: am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { isBluetooth(it) }?.productName?.toString()

    /** Returns true if routing started (the link needs a moment before audio flows). */
    @Suppress("DEPRECATION")
    fun startMic(): Boolean {
        if (headset() == null) return false
        val started = runCatching {
            if (previousMode == null) previousMode = am.mode
            am.mode = AudioManager.MODE_IN_COMMUNICATION
            if (Build.VERSION.SDK_INT >= 31) {
                val device = am.availableCommunicationDevices.firstOrNull { isHeadsetMic(it.type) }
                device != null && am.setCommunicationDevice(device)
            } else {
                am.startBluetoothSco()
                am.isBluetoothScoOn = true
                true
            }
        }.getOrDefault(false)
        if (!started) stopMic()
        return started
    }

    @Suppress("DEPRECATION")
    fun stopMic() {
        val mode = previousMode ?: return
        previousMode = null
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else { am.isBluetoothScoOn = false; am.stopBluetoothSco() }
            am.mode = mode
        }
    }
}
