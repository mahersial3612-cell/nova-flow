package com.novaflow.assistant.voice

import android.content.Context
import android.content.Intent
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
                if (t.isEmpty()) fail("I didn't catch that.") else onResult(t)
            }
            override fun onError(error: Int) {
                cancel()
                fail(
                    when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech recognition needs internet. Download offline speech in Google voice settings."
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't hear anything."
                        SpeechRecognizer.ERROR_AUDIO -> "Microphone problem. Another app may be using it."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The recognizer is busy. Try again."
                        12, 13 -> "This language isn't installed for speech recognition."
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

    fun speak(text: String, rate: Float, pitch: Float, done: () -> Unit) {
        if (!ready) { done(); return }
        val urdu = text.any { it in '\u0600'..'\u06FF' }
        val locale = if (urdu) Locale("ur", "PK") else Locale.US
        if (tts.isLanguageAvailable(locale) < TextToSpeech.LANG_AVAILABLE) { done(); return }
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

/** Routes the microphone to Bluetooth earbuds only while Nova is listening. */
class BluetoothAudio(context: Context) {
    private val am = context.getSystemService(AudioManager::class.java)

    private fun headset(): AudioDeviceInfo? = am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    }

    fun connectedName(): String? = headset()?.productName?.toString()
        ?: am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }?.productName?.toString()

    /** Returns true if routing started (the link needs a moment before audio flows). */
    @Suppress("DEPRECATION")
    fun startMic(): Boolean {
        if (headset() == null) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= 31) {
                val device = am.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                } ?: return false
                am.setCommunicationDevice(device)
            } else {
                am.startBluetoothSco()
                am.isBluetoothScoOn = true
                true
            }
        }.getOrDefault(false)
    }

    @Suppress("DEPRECATION")
    fun stopMic() {
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
            else if (am.isBluetoothScoOn) { am.isBluetoothScoOn = false; am.stopBluetoothSco() }
        }
    }
}
