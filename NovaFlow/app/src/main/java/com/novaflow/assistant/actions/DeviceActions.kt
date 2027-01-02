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
import com.novaflow.assistant.core.ContactMatcher
import com.novaflow.assistant.core.MediaAction
import com.novaflow.assistant.core.VolumeAction

data class Contact(val name: String, val number: String)

/** Every phone action goes through official Android intents and APIs. */
class DeviceActions(private val context: Context) {

    /** Replies follow the preferred language. */
    private fun t(en: String, ur: String) = if (NovaApp.instance.settings.value.urdu) ur else en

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
                t("Opening $what.", "$what کھول رہی ہوں۔")
            } else {
                if (intent.resolveActivity(context.packageManager) == null) return t("No app on this phone can open $what.", "اس فون میں $what کھولنے والی کوئی ایپ نہیں ہے۔")
                val tap = PendingIntent.getActivity(
                    context, what.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                Notifications.show(context, what.hashCode(), t("Tap to open $what", "$what کھولنے کے لیے دبائیں"), t("Android blocks opening apps from the background.", "اینڈرائیڈ پس منظر سے ایپ کھولنے نہیں دیتا۔"), tap)
                t("Tap the notification to open $what.", "$what کھولنے کے لیے نوٹیفکیشن دبائیں۔")
            }
        } catch (e: Exception) {
            t("I couldn't open $what. The app may be missing.", "$what نہیں کھل سکی۔ شاید ایپ موجود نہیں۔")
        }
    }

    private val urduApps = mapOf(
        "واٹس ایپ" to "whatsapp", "یوٹیوب" to "youtube", "کروم" to "chrome", "کیمرہ" to "camera",
        "گیلری" to "gallery", "سیٹنگز" to "settings", "سیٹنگ" to "settings", "کیلکولیٹر" to "calculator",
        "واٹس اپ" to "whatsapp", "واٹسایپ" to "whatsapp", "یو ٹیوب" to "youtube", "ٹک ٹاک" to "tiktok",
        "ٹکٹاک" to "tiktok", "tik tok" to "tiktok", "you tube" to "youtube", "what's app" to "whatsapp",
        "فیس بک" to "facebook", "فیسبک" to "facebook", "انسٹاگرام" to "instagram", "سنیپ چیٹ" to "snapchat",
        "ٹیلی گرام" to "telegram", "میسنجر" to "messenger", "جی میل" to "gmail", "گوگل" to "google",
        "میپس" to "maps", "پلے سٹور" to "play store", "پلے اسٹور" to "play store", "نیٹ فلکس" to "netflix",
        "کیمرا" to "camera", "فوٹوز" to "photos", "ترتیبات" to "settings",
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
        val name = urduApps[spoken.removeSuffix(" ایپ")] ?: urduApps[spoken] ?: spoken.removeSuffix(" ایپ")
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
            ?: return false to t("$name is not installed on this phone.", "$spoken اس فون میں انسٹال نہیں ہے۔")
        val intent = context.packageManager.getLaunchIntentForPackage(match.second)
            ?: return false to t("${match.first} can't be opened.", "${match.first} نہیں کھل سکتی۔")
        return true to start(intent, match.first)
    }

    fun flashlight(on: Boolean): Pair<Boolean, String> = try {
        val cm = context.getSystemService(CameraManager::class.java)
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (id == null) false to t("This phone has no flashlight.", "اس فون میں فلیش لائٹ نہیں ہے۔")
        else { cm.setTorchMode(id, on); true to t("Flashlight ${if (on) "on" else "off"}.", "فلیش لائٹ ${if (on) "آن" else "آف"} کر دی۔") }
    } catch (e: Exception) {
        false to t("I couldn't control the flashlight. The camera may be in use.", "فلیش لائٹ نہیں چل سکی۔ شاید کیمرہ استعمال میں ہے۔")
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
        val opened = result.startsWith("Opening") || result.endsWith("کھول رہی ہوں۔")
        return if (hour != null && opened) "%02d:%02d".format(hour, minute).let { t("Alarm requested for $it.", "$it کا الارم لگا رہی ہوں۔") } else result
    }

    fun timer(minutes: Int, label: String): String {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, minutes * 60)
            .putExtra(AlarmClock.EXTRA_MESSAGE, label)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        val result = start(intent, "the timer")
        val opened = result.startsWith("Opening") || result.endsWith("کھول رہی ہوں۔")
        return if (opened) t("$label: $minutes minute timer.", "$minutes منٹ کا ٹائمر۔") else result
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
        return t("Sent ${action.name.lowercase()} to your media player.", "میوزک پلیئر کو کمانڈ بھیج دی۔")
    }

    fun volume(action: VolumeAction): Pair<Boolean, String> = try {
        val am = context.getSystemService(AudioManager::class.java)
        val direction = when (action) {
            VolumeAction.UP -> AudioManager.ADJUST_RAISE
            VolumeAction.DOWN -> AudioManager.ADJUST_LOWER
            VolumeAction.MUTE -> AudioManager.ADJUST_MUTE
        }
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        true to t("Media volume ${action.name.lowercase()}.", "آواز تبدیل کر دی۔")
    } catch (e: SecurityException) {
        false to t("Android didn't allow the volume change (Do Not Disturb may be on).", "اینڈرائیڈ نے آواز بدلنے نہیں دی۔")
    }

    fun doNotDisturb(on: Boolean): Pair<Boolean, String> {
        val nm = context.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) {
            start(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "Do Not Disturb access")
            return false to t("Allow Do Not Disturb access for Nova Flow, then try again.", "نووا کو ڈو ناٹ ڈسٹرب کی اجازت دیں، پھر دوبارہ کہیں۔")
        }
        nm.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return true to t("Do Not Disturb ${if (on) "on" else "off"}.", "ڈو ناٹ ڈسٹرب ${if (on) "آن" else "آف"} کر دیا۔")
    }

    /**
     * Requires READ_CONTACTS; the caller checks it first. The second value is true only when exactly
     * one number matches a whole word of the saved name, so no guess is ever treated as certain.
     */
    fun findContacts(spoken: String): Pair<List<Contact>, Boolean> {
        val columns = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val all = mutableListOf<Contact>()
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, columns, null, null, null)?.use {
            while (it.moveToNext()) all += Contact(it.getString(0) ?: continue, it.getString(1) ?: continue)
        }
        val aliases = ContactMatcher.aliases(spoken)
        fun unique(list: List<Contact>) = list.distinctBy { it.number.filter(Char::isDigit).takeLast(10) }
        val exact = unique(all.filter { c -> aliases.any { ContactMatcher.exact(it, c.name) } })
        if (exact.isNotEmpty()) return exact.take(5) to (exact.size == 1)
        var loose = all.filter { c -> aliases.any { it.length >= 3 && c.name.contains(it, true) } }
        if (loose.isEmpty()) loose = all.filter { c -> aliases.any { ContactMatcher.soundsLike(it, c.name) } }
        return unique(loose).take(5) to false
    }

    fun hasWhatsApp() = installedApps().any { it.second == "com.whatsapp" || it.second == "com.whatsapp.w4b" }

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
        if (NovaApp.instance.settings.value.urdu) {
            return "بیٹری $pct فیصد ہے، ${if (plugged) "چارج ہو رہی ہے" else "چارج نہیں ہو رہی"}۔ درجہ حرارت $temp ڈگری۔" +
                if (pct <= 20 && !plugged) " جلدی چارج کر لیں۔" else ""
        }
        return "Battery $pct%, ${if (plugged) "charging" else "not charging"}. Temperature $temp°C, $volts V, health $health. $tip"
    }
}
