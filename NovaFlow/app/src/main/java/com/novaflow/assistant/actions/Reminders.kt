package com.novaflow.assistant.actions

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.novaflow.assistant.MainActivity
import com.novaflow.assistant.NovaApp
import com.novaflow.assistant.R
import com.novaflow.assistant.data.NovaDatabase
import com.novaflow.assistant.data.Task
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

object Notifications {
    const val REMINDERS = "reminders"
    const val SERVICE = "service"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(REMINDERS, "Reminders and alerts", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(SERVICE, "Wake word listening", NotificationManager.IMPORTANCE_LOW))
    }

    @SuppressLint("MissingPermission")
    fun show(context: Context, id: Int, title: String, text: String, tap: PendingIntent? = null) {
        val open = tap ?: PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, REMINDERS)
            .setSmallIcon(R.drawable.ic_mic)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        val manager = NotificationManagerCompat.from(context)
        if (manager.areNotificationsEnabled()) runCatching { manager.notify(id, n) }
    }
}

object Reminders {
    private fun pending(context: Context, id: Long) = PendingIntent.getBroadcast(
        context, id.toInt(), Intent(context, ReminderReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(context: Context, task: Task) {
        val at = task.dueAt ?: return
        if (task.done || at <= System.currentTimeMillis()) return
        val am = context.getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, task.id))
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending(context, task.id))
        }
    }

    fun cancel(context: Context, task: Task) {
        context.getSystemService(AlarmManager::class.java).cancel(pending(context, task.id))
        if (task.latitude != null) LocationServices.getGeofencingClient(context).removeGeofences(listOf(task.id.toString()))
    }

    /** Needs fine location and "Allow all the time"; the caller checks both. */
    @SuppressLint("MissingPermission")
    fun addGeofence(context: Context, task: Task, onResult: (String) -> Unit) {
        val lat = task.latitude ?: return
        val lon = task.longitude ?: return
        val fence = Geofence.Builder()
            .setRequestId(task.id.toString())
            .setCircularRegion(lat, lon, 150f)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
            .build()
        val request = GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(fence).build()
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, GeofenceReceiver::class.java),
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        LocationServices.getGeofencingClient(context).addGeofences(request, intent)
            .addOnSuccessListener { onResult("Location reminder saved. It fires when you come back within 150 m.") }
            .addOnFailureListener { onResult("Couldn't set the location reminder. Turn on Location and Google Location Accuracy.") }
    }

    suspend fun rescheduleAll(context: Context) {
        NovaDatabase.get(context).dao().openTasks().forEach {
            var task = it
            val now = System.currentTimeMillis()
            var due = task.dueAt
            if (task.daily && due != null) {
                while (due <= now) due += TimeUnit.DAYS.toMillis(1)
                task = task.copy(dueAt = due)
                NovaDatabase.get(context).dao().update(task)
            }
            schedule(context, task)
            if (task.latitude != null) addGeofence(context, task) {}
        }
    }
}

private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val result = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try { block() } finally { result.finish() }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = async {
        val dao = NovaDatabase.get(context).dao()
        val task = dao.task(intent.getLongExtra("id", -1))
        if (task != null && !task.done) {
            Notifications.show(context, task.id.toInt(), "Reminder", task.title)
            if (task.daily && task.dueAt != null) {
                val next = task.copy(dueAt = task.dueAt + TimeUnit.DAYS.toMillis(1))
                dao.update(next)
                Reminders.schedule(context, next)
            }
        }
    }
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        val ids = event.triggeringGeofences.orEmpty().mapNotNull { it.requestId.toLongOrNull() }
        async {
            ids.forEach { id ->
                val task = NovaDatabase.get(context).dao().task(id)
                if (task != null && !task.done) Notifications.show(context, id.toInt(), "You're here", task.title)
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            async {
                Reminders.rescheduleAll(context)
                // Android forbids starting the microphone at boot, so ask for one tap.
                if (NovaApp.instance.settings.awaitLoaded().wakeEnabled) {
                    Notifications.show(context, 9003, "Turn on \"Hey Nova\"", "Tap once to resume listening.")
                }
            }
        }
    }
}

/** Android doesn't let apps listen for "battery low" while closed, so WorkManager checks periodically. */
class BatteryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val bm = applicationContext.getSystemService(BatteryManager::class.java)
        val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (pct in 1..20 && !bm.isCharging) {
            Notifications.show(applicationContext, 9001, "Low battery: $pct%", "Charge your phone soon.")
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "battery", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BatteryWorker>(30, TimeUnit.MINUTES).build(),
            )
        }
    }
}
