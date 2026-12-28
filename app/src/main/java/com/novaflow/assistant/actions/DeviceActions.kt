package com.novaflow.assistant.actions

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.novaflow.assistant.NovaApp
import com.novaflow.assistant.core.MediaAction
import com.novaflow.assistant.core.VolumeAction

data class Contact(val name: String, val number: String)

/** Every phone action goes through official Android intents and APIs. */
class DeviceActions(private val context: Context) {

    fun has(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /**
     * Android blocks apps from opening screens while in the background. If Nova isn't on screen and
     * lacks "Display over other apps", we post a notification the user taps instead.
     */
    fun start(intent: Intent, what: String): String {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            if (NovaApp.inForeground || Settings.canDrawOverlays(context)) {
                context.startActivity(intent)
                "Opening $what."
            } else {
                if (intent.resolveActivity(context.packageManager) == null) return "No app on this phone can open $what."
                val tap = PendingIntent.getActivity(
                    context, what.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                Notifications.show(context, what.hashCode(), "Tap to open $what", "Android blocks opening apps from the background.", tap)
                "Tap the notification to open $what."
            }
        } catch (e: Exception) {
            "I couldn't open $what. The app may be missing."
        }
    }

    private val urduApps = mapOf(
        "واٹس ایپ" to "whatsapp", "یوٹیوب" to "youtube", "کروم" to "chrome", "کیمرہ" to "camera",
        "گیلری" to "gallery", "سیٹنگز" to "settings", "کیلکولیٹر" to "calculator",
    )

    fun installedApps(): List<Pair<String, String>> {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return context.packageManager.queryIntentActivities(launcher, 0)
            .map { it.loadLabel(context.packageManager).toString() to it.activityInfo.packageName }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }

    fun openApp(spoken: String): Pair<Boolean, String> {
        val name = urduApps[spoken] ?: spoken
        val special = when (name) {
            "camera" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
            "gallery", "photos" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY)
            "settings" -> Intent(Settings.ACTION_SETTINGS)
            "calculator" -> Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR)
            else -> null
        }
        if (special != null && special.resolveActivity(context.packageManager) != null) return true to start(special, name)
        val apps = installedApps()
        val match = apps.firstOrNull { it.first.equals(name, true) }
            ?: apps.firstOrNull { it.first.startsWith(name, true) }
            ?: apps.firstOrNull { it.first.contains(name, true) }
            ?: return false to "I couldn't find an app called $name on this phone."
        val intent = context.packageManager.getLaunchIntentForPackage(match.second)
            ?: return false to "${match.first} can't be opened."
        return true to start(intent, match.first)
    }

    fun flashlight(on: Boolean): Pair<Boolean, String> = try {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) false to "This phone has no flashlight."
        else { cm.setTorchMode(id, on); true to "Flashlight ${if (on) "on" else "off"}." }
    } catch (e: Exception) {
        false to "I couldn't control the flashlight. The camera may be in use."
    }

    fun setAlarm(hour: Int?, minute: Int): String {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
        if (hour != null) {
            intent.putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "Nova")
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        val result = start(intent, "the Clock app")
        return if (hour != null && result.startsWith("Opening")) "Alarm requested for %02d:%02d.".format(hour, minute) else result
    }

    fun timer(minutes: Int, label: String): String {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        val result = start(intent, "the timer")
        return if (result.startsWith("Opening")) "$label: $minutes minute timer." else result
    }

    fun playMusic(query: String): String {
        val intent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            .putExtra(SearchManager.QUERY, query)
        if (intent.resolveActivity(context.packageManager) != null) {
            return start(intent, if (query.isEmpty()) "your music app" else "music for $query")
        }
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(query.ifEmpty { "music" })))
        return start(web, "YouTube Music")
    }

    fun media(action: MediaAction): String {
        val code = when (action) {
            MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
            MediaAction.PAUSE -> KeyEvent.KEYCODE_MEDIA_PAUSE
            MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val am = context.getSystemService(AudioManager::class.java)
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0))
        return "Sent ${action.name.lowercase()} to your media player."
    }

    fun volume(action: VolumeAction): Pair<Boolean, String> = try {
        val am = context.getSystemService(AudioManager::class.java)
        val direction = when (action) {
            VolumeAction.UP -> AudioManager.ADJUST_RAISE
            VolumeAction.DOWN -> AudioManager.ADJUST_LOWER
            VolumeAction.MUTE -> AudioManager.ADJUST_MUTE
        }
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        true to "Media volume ${action.name.lowercase()}."
    } catch (e: SecurityException) {
        false to "Android didn't allow the volume change (Do Not Disturb may be on)."
    }

    fun doNotDisturb(on: Boolean): Pair<Boolean, String> {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "Do Not Disturb access")
            return false to "Allow Do Not Disturb access for Nova Flow, then try again."
        }
        nm.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return true to "Do Not Disturb ${if (on) "on" else "off"}."
    }

    /** Requires READ_CONTACTS; the caller checks it first. */
    fun findContacts(name: String): List<Contact> {
        val uri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(name))
        val columns = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val found = mutableListOf<Contact>()
        context.contentResolver.query(uri, columns, null, null, null)?.use {
            while (it.moveToNext()) found += Contact(it.getString(0) ?: name, it.getString(1) ?: continue)
        }
        return found.distinctBy { it.number.filter(Char::isDigit).takeLast(10) }.take(5)
    }

    /** Opens the dialer with the number filled in. The user presses the call button. */
    fun dial(c: Contact) = start(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(c.number))), "the dialer for ${c.name}")

    /** Opens WhatsApp with the text filled in. The user presses send inside WhatsApp. */
    fun whatsApp(c: Contact?, message: String): String {
        var digits = c?.number.orEmpty().filter { it.isDigit() || it == '+' }
        // Local Pakistani numbers (03xx...) need the country code for wa.me links.
        digits = when {
            digits.startsWith("+") -> digits.drop(1)
            digits.startsWith("00") -> digits.drop(2)
            digits.startsWith("0") -> "92" + digits.drop(1)
            else -> digits
        }
        val url = "https://wa.me/$digits?text=" + Uri.encode(message)
        return start(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "WhatsApp")
    }

    fun sms(number: String, body: String) = start(
        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", body),
        "your messaging app",
    )

    fun webSearch(q: String) =
        start(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))), "a web search")

    fun nearby(place: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(place))), "nearby $place")

    fun navigate(dest: String) = start(
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(dest))),
        "directions to $dest",
    )

    fun battery(): String {
        val bm = context.getSystemService(BatteryManager::class.java)
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = (sticky?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val temp = (sticky?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val volts = (sticky?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0) / 1000.0
        val health = when (sticky?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheating"
            BatteryManager.BATTERY_HEALTH_COLD -> "cold"
            BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
            else -> "unknown"
        }
        val saver = context.getSystemService(PowerManager::class.java).isPowerSaveMode
        val tip = when {
            temp >= 42 -> "The phone is hot. Unplug it and close heavy apps."
            pct <= 20 && !plugged -> "Charge soon, or turn on Battery Saver."
            saver -> "Battery Saver is on; wake word may be restricted."
            else -> "For longer battery life, lower brightness and turn off wake word when not needed."
        }
        return "Battery $pct%, ${if (plugged) "charging" else "not charging"}. Temperature $temp°C, $volts V, health $health. $tip"
    }
}
