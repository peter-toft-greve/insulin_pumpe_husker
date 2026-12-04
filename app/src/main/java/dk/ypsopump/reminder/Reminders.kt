package dk.ypsopump.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Den daglige påmindelse: en alarm på det valgte klokkeslæt viser én notifikation (som popup)
 * med de dele, der er overskredet eller skal skiftes inden for det næste døgn, og planlægger
 * derefter næste dags alarm. Der kommer ingen beskeder på andre tidspunkter.
 */
object Reminders {
    private const val TAG = "Reminders"
    private const val CHANNEL_ID = "reminders"
    private const val NOTIFICATION_ID = 1
    private const val REQUEST_ALARM = 1
    private const val REQUEST_OPEN = 2
    const val ACTION_REMIND = "dk.ypsopump.reminder.action.REMIND"

    /** Android 13+ kræver tilladelse til at vise notifikationer. */
    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /**
     * Om alarmen kan komme præcist på klokkeslættet. Uden tilladelsen »Alarmer og påmindelser«
     * (Android 12+) bruges en upræcis alarm, som Android kan udskyde op til en time.
     */
    fun canAlarmExactly(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    /** Planlægger næste påmindelse, eller fjerner alarm og notifikation, når påmindelsen er slået fra. */
    fun schedule(context: Context, settings: ReminderSettings) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val alarm = alarmIntent(context)
        if (!settings.enabled) {
            alarms.cancel(alarm)
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
            return
        }
        val at = nextReminderAt(Instant.now(), settings.time).toEpochMilli()
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
            }
        } catch (e: SecurityException) {
            // Tilladelsen til præcise alarmer kan være trukket tilbage siden tjekket.
            Log.w(TAG, "Præcis alarm ikke tilladt; bruger en upræcis alarm", e)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm)
        }
    }

    /** Viser påmindelsen om [parts] som popup, eller fjerner den, når listen er tom. */
    fun show(context: Context, parts: List<PartState>, now: Instant) {
        post(context, parts, now, silent = false)
    }

    /**
     * Opdaterer påmindelsen, hvis den stadig står i notifikationerne, fx efter et tryk på
     * »Skift«: den fjernes, når intet mangler at blive skiftet, og ellers opdateres den uden lyd.
     */
    fun refresh(context: Context, parts: List<PartState>, now: Instant) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.activeNotifications.none { it.id == NOTIFICATION_ID }) return
        post(context, parts, now, silent = true)
    }

    private fun post(context: Context, parts: List<PartState>, now: Instant, silent: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (parts.isEmpty()) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(manager)
        val title = if (parts.size == 1) {
            "Husk at skifte ${parts.single().type.noun}"
        } else {
            "Husk at skifte ${parts.size} dele"
        }
        val text = if (parts.size == 1) {
            reminderWhen(parts.single(), now).replaceFirstChar { it.uppercase(DANISH) }
        } else {
            parts.joinToString("\n") { reminderLine(it, now) }
        }
        val open = PendingIntent.getActivity(
            context,
            REQUEST_OPEN,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.lineSequence().first())
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(silent)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    /** Høj vigtighed, så påmindelsen vises som popup øverst på skærmen. */
    private fun ensureChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "Påmindelser om skift", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Én besked om dagen på det klokkeslæt, du har valgt i appen."
        }
        manager.createNotificationChannel(channel)
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_ALARM,
        Intent(context, ReminderAlarmReceiver::class.java).setAction(ACTION_REMIND),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Telefonens indstillinger for appens notifikationer, til når tilladelsen er afvist. */
    fun notificationSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    /** Telefonens side for »Alarmer og påmindelser« (Android 12+), eller null på ældre Android. */
    fun exactAlarmSettingsIntent(context: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
        } else {
            null
        }
}

/** Kører på påmindelsens klokkeslæt: viser påmindelsen og planlægger den næste. */
class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Reminders.ACTION_REMIND) return
        val app = context.applicationContext
        runAsync {
            val state = ReminderRepository(app).state.first()
            if (state.reminder.enabled) {
                val now = Instant.now()
                Reminders.show(app, partsToRemind(state.parts, now), now)
            }
            Reminders.schedule(app, state.reminder)
        }
    }
}

/**
 * Android glemmer alarmer ved genstart, og et ændret klokkeslæt eller en ny tidszone flytter
 * påmindelsen. Planlæg den derfor igen ved de hændelser.
 */
class ReminderRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in RESCHEDULE_ACTIONS) return
        val app = context.applicationContext
        runAsync { Reminders.schedule(app, ReminderRepository(app).state.first().reminder) }
    }

    private companion object {
        val RESCHEDULE_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            // AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (Android 12+).
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
        )
    }
}

/** Kører [block] uden for hovedtråden og holder receiveren i live, til den er færdig. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try {
            block()
        } catch (e: Exception) {
            Log.w("Reminders", "Påmindelsen kunne ikke behandles", e)
        } finally {
            pending.finish()
        }
    }
}
