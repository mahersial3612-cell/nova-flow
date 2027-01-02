package com.novaflow.assistant.actions

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

enum class SmsResult { SENT, FAILED, UNKNOWN }

/** Direct calls and SMS. Only ever invoked after the user has confirmed. */
object Telephony {

    fun isPhoneLocked(context: Context) = context.getSystemService(KeyguardManager::class.java).isDeviceLocked

    /** Needs CALL_PHONE. TelecomManager works from the background and with the screen off. */
    @SuppressLint("MissingPermission")
    fun call(context: Context, number: String): Boolean = runCatching {
        context.getSystemService(TelecomManager::class.java)
            .placeCall(Uri.fromParts("tel", number, null), Bundle())
    }.isSuccess

    /** Needs SEND_SMS. Reports SENT only when Android confirms every part left the phone. */
    suspend fun sendSms(context: Context, number: String, text: String): SmsResult {
        val app = context.applicationContext
        val action = "com.novaflow.assistant.SMS_SENT." + UUID.randomUUID()
        val done = CompletableDeferred<Boolean>()
        var receiver: BroadcastReceiver? = null
        return try {
            val manager = if (Build.VERSION.SDK_INT >= 31) app.getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()
            val parts = manager.divideMessage(text)
            var remaining = parts.size
            var allOk = true
            val listener = object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) {
                    if (resultCode != Activity.RESULT_OK) allOk = false
                    if (--remaining == 0) done.complete(allOk)
                }
            }
            receiver = listener
            ContextCompat.registerReceiver(app, listener, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
            val intents = ArrayList<PendingIntent>()
            repeat(parts.size) { i ->
                intents += PendingIntent.getBroadcast(app, i, Intent(action).setPackage(app.packageName), PendingIntent.FLAG_IMMUTABLE)
            }
            manager.sendMultipartTextMessage(number, null, parts, intents, null)
            when (withTimeoutOrNull(30_000) { done.await() }) {
                true -> SmsResult.SENT
                false -> SmsResult.FAILED
                null -> SmsResult.UNKNOWN
            }
        } catch (e: Exception) {
            SmsResult.FAILED
        } finally {
            receiver?.let { runCatching { app.unregisterReceiver(it) } }
        }
    }
}
