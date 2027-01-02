package com.novaflow.assistant.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

data class Settings(
    val loaded: Boolean = false,
    val urdu: Boolean = true,
    val personality: String = "Friendly",
    val detailed: Boolean = false,
    val speakReplies: Boolean = true,
    val speechRate: Float = 1f,
    val pitch: Float = 1f,
    val continuous: Boolean = false,
    val wakeEnabled: Boolean = false,
    val memoryEnabled: Boolean = true,
    val saveHistory: Boolean = true,
    val backendUrl: String = "",
    val backendTokenEncrypted: String = "",
    val notificationApps: Set<String> = emptySet(),
    val notificationAi: Boolean = false,
    val lockEnabled: Boolean = false,
    val pinHash: String = "",
    val biometric: Boolean = false,
    val emergencyName: String = "",
    val emergencyNumber: String = "",
    val emergencyMessage: String = "I need help. Please contact me.",
    val emergencyLocation: Boolean = true,
    val documents: Set<String> = emptySet(),
    val wakeSensitive: Boolean = false,
    val earbudWake: Boolean = false,
    val lockedPhoneCalls: Boolean = false,
)

private val Context.dataStore by preferencesDataStore("nova_settings")

class SettingsStore(private val context: Context, scope: CoroutineScope) {
    private object K {
        val urdu = booleanPreferencesKey("urdu")
        val personality = stringPreferencesKey("personality")
        val detailed = booleanPreferencesKey("detailed")
        val speak = booleanPreferencesKey("speak")
        val rate = floatPreferencesKey("rate")
        val pitch = floatPreferencesKey("pitch")
        val continuous = booleanPreferencesKey("continuous")
        val wake = booleanPreferencesKey("wake")
        val memory = booleanPreferencesKey("memory")
        val history = booleanPreferencesKey("history")
        val url = stringPreferencesKey("url")
        val token = stringPreferencesKey("token")
        val notifApps = stringSetPreferencesKey("notif_apps")
        val notifAi = booleanPreferencesKey("notif_ai")
        val lock = booleanPreferencesKey("lock")
        val pin = stringPreferencesKey("pin")
        val biometric = booleanPreferencesKey("biometric")
        val eName = stringPreferencesKey("e_name")
        val eNumber = stringPreferencesKey("e_number")
        val eMessage = stringPreferencesKey("e_message")
        val eLocation = booleanPreferencesKey("e_location")
        val docs = stringSetPreferencesKey("docs")
        val sensitive = booleanPreferencesKey("wake_sensitive")
        val earbudWake = booleanPreferencesKey("earbud_wake")
        val lockedCalls = booleanPreferencesKey("locked_calls")
        val urduDefault = booleanPreferencesKey("urdu_default_applied")
    }

    private val _state = MutableStateFlow(Settings())
    val state: StateFlow<Settings> = _state
    val value get() = _state.value

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            loaded = true,
            urdu = p[K.urdu] ?: d.urdu,
            personality = p[K.personality] ?: d.personality,
            detailed = p[K.detailed] ?: d.detailed,
            speakReplies = p[K.speak] ?: d.speakReplies,
            speechRate = p[K.rate] ?: d.speechRate,
            pitch = p[K.pitch] ?: d.pitch,
            continuous = p[K.continuous] ?: d.continuous,
            wakeEnabled = p[K.wake] ?: d.wakeEnabled,
            memoryEnabled = p[K.memory] ?: d.memoryEnabled,
            saveHistory = p[K.history] ?: d.saveHistory,
            backendUrl = p[K.url] ?: d.backendUrl,
            backendTokenEncrypted = p[K.token] ?: d.backendTokenEncrypted,
            notificationApps = p[K.notifApps] ?: d.notificationApps,
            notificationAi = p[K.notifAi] ?: d.notificationAi,
            lockEnabled = p[K.lock] ?: d.lockEnabled,
            pinHash = p[K.pin] ?: d.pinHash,
            biometric = p[K.biometric] ?: d.biometric,
            emergencyName = p[K.eName] ?: d.emergencyName,
            emergencyNumber = p[K.eNumber] ?: d.emergencyNumber,
            emergencyMessage = p[K.eMessage] ?: d.emergencyMessage,
            emergencyLocation = p[K.eLocation] ?: d.emergencyLocation,
            documents = p[K.docs] ?: d.documents,
            wakeSensitive = p[K.sensitive] ?: d.wakeSensitive,
            earbudWake = p[K.earbudWake] ?: d.earbudWake,
            lockedPhoneCalls = p[K.lockedCalls] ?: d.lockedPhoneCalls,
        )
    }

    private val flow = context.dataStore.data.map { read(it) }

    init {
        scope.launch {
            applyUrduDefault()
            flow.collect { _state.value = it }
        }
    }

    /** Version 1.1 makes Urdu the default once, including for people upgrading. */
    private suspend fun applyUrduDefault() {
        context.dataStore.edit { p ->
            if (p[K.urduDefault] != true) { p[K.urdu] = true; p[K.urduDefault] = true }
        }
    }

    suspend fun awaitLoaded(): Settings {
        applyUrduDefault()
        return flow.first()
    }

    suspend fun update(change: (Settings) -> Settings) {
        context.dataStore.edit { p ->
            // Read inside the edit transaction so quick consecutive updates don't overwrite each other.
            val s = change(read(p))
            p[K.urdu] = s.urdu; p[K.personality] = s.personality; p[K.detailed] = s.detailed
            p[K.speak] = s.speakReplies; p[K.rate] = s.speechRate; p[K.pitch] = s.pitch
            p[K.continuous] = s.continuous; p[K.wake] = s.wakeEnabled; p[K.memory] = s.memoryEnabled
            p[K.history] = s.saveHistory; p[K.url] = s.backendUrl; p[K.token] = s.backendTokenEncrypted
            p[K.notifApps] = s.notificationApps; p[K.notifAi] = s.notificationAi; p[K.lock] = s.lockEnabled
            p[K.pin] = s.pinHash; p[K.biometric] = s.biometric; p[K.eName] = s.emergencyName
            p[K.eNumber] = s.emergencyNumber; p[K.eMessage] = s.emergencyMessage
            p[K.eLocation] = s.emergencyLocation; p[K.docs] = s.documents
            p[K.sensitive] = s.wakeSensitive; p[K.earbudWake] = s.earbudWake; p[K.lockedCalls] = s.lockedPhoneCalls
        }
    }
}

/** Encrypts secrets with a key that never leaves the Android Keystore. */
object Crypto {
    private const val ALIAS = "nova_secret"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray()), Base64.NO_WRAP)
    }

    fun decrypt(data: String): String = runCatching {
        val bytes = Base64.decode(data, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
        String(c.doFinal(bytes, 12, bytes.size - 12))
    }.getOrDefault("")

    /** PIN is stored only as a salted, slow hash: "salt:hash". */
    fun hashPin(pin: String, salt: ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }): String {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        val hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return Base64.encodeToString(salt, Base64.NO_WRAP) + ":" + Base64.encodeToString(hash, Base64.NO_WRAP)
    }

    fun checkPin(pin: String, stored: String): Boolean {
        val salt = stored.substringBefore(':', "")
        return salt.isNotEmpty() && hashPin(pin, Base64.decode(salt, Base64.NO_WRAP)) == stored
    }
}
