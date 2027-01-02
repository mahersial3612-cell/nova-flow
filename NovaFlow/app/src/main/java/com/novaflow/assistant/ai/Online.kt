package com.novaflow.assistant.ai

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.novaflow.assistant.data.Crypto
import com.novaflow.assistant.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume

class NetworkMonitor(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> = _online

    init {
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                _online.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            override fun onLost(network: Network) { _online.value = false }
        })
    }
}

private fun request(url: String, body: String? = null, token: String? = null): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 15_000
        c.readTimeout = 45_000
        if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = c.responseCode
        val text = (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code >= 400) {
            val detail = runCatching { JSONObject(text).getString("error") }.getOrDefault("")
            error("Server error $code. $detail")
        }
        return text
    } finally {
        c.disconnect()
    }
}

/** Talks to YOUR backend (see /backend). The AI provider key lives only there, never in the app. */
object AiClient {
    fun isConfigured(s: Settings) = s.backendUrl.startsWith("https://") && s.backendTokenEncrypted.isNotEmpty()

    suspend fun chat(s: Settings, system: String, messages: List<Pair<String, String>>): String =
        withContext(Dispatchers.IO) {
            val array = JSONArray()
            messages.forEach { (role, content) -> array.put(JSONObject().put("role", role).put("content", content)) }
            val body = JSONObject().put("system", system).put("messages", array).toString()
            try {
                val reply = request(s.backendUrl, body, Crypto.decrypt(s.backendTokenEncrypted))
                JSONObject(reply).getString("reply").trim()
            } catch (e: java.net.UnknownHostException) {
                error("Backend address not found. Check the URL and your internet.")
            } catch (e: java.net.SocketTimeoutException) {
                error("The backend took too long to answer.")
            } catch (e: org.json.JSONException) {
                error("That address did not answer like a Nova backend. Check that worker.js is deployed there.")
            }
        }
}

/** Free weather service, no API key: open-meteo.com */
object Weather {
    suspend fun forCity(city: String): String = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(city, "UTF-8")
        val results = JSONObject(request("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=1"))
            .optJSONArray("results") ?: return@withContext "I couldn't find a place called $city."
        val place = results.getJSONObject(0)
        forPoint(place.getDouble("latitude"), place.getDouble("longitude"), place.getString("name"))
    }

    suspend fun forPoint(lat: Double, lon: Double, label: String): String = withContext(Dispatchers.IO) {
        val json = JSONObject(
            request("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code")
        ).getJSONObject("current")
        val sky = when (json.getInt("weather_code")) {
            0 -> "clear sky"; 1, 2, 3 -> "partly cloudy"; 45, 48 -> "fog"
            in 51..67, in 80..82 -> "rain"; in 71..77, 85, 86 -> "snow"; in 95..99 -> "thunderstorm"
            else -> "mixed conditions"
        }
        "$label: ${json.getDouble("temperature_2m")}°C, $sky, humidity ${json.getInt("relative_humidity_2m")}%, wind ${json.getDouble("wind_speed_10m")} km/h."
    }
}

/** On-device translation (Google ML Kit). Needs internet only for the first model download. */
object Translator {
    suspend fun translate(text: String, toUrdu: Boolean): Result<String> = suspendCancellableCoroutine { cont ->
        val client = Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(if (toUrdu) TranslateLanguage.ENGLISH else TranslateLanguage.URDU)
                .setTargetLanguage(if (toUrdu) TranslateLanguage.URDU else TranslateLanguage.ENGLISH)
                .build()
        )
        fun done(r: Result<String>) {
            client.close()
            if (cont.isActive) cont.resume(r)
        }
        client.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                client.translate(text)
                    .addOnSuccessListener { done(Result.success(it)) }
                    .addOnFailureListener { done(Result.failure(it)) }
            }
            .addOnFailureListener { done(Result.failure(it)) }
    }
}
