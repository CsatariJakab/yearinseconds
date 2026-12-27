package fi.jakab.yearinseconds.reminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fi.jakab.yearinseconds.MainActivity
import fi.jakab.yearinseconds.R
import fi.jakab.yearinseconds.data.PersistedState
import fi.jakab.yearinseconds.data.ReminderSettings
import fi.jakab.yearinseconds.data.StateJson
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The daily reminder: an inexact alarm at the chosen time (Android may deliver it a little late to
 * save battery, or not while the phone is off), which shows a notification only if today has no
 * video yet, then schedules the next day.
 */
object Reminders {

    const val ACTION_REMIND = "fi.jakab.yearinseconds.action.REMIND"
    const val EXTRA_OPEN_DATE = "fi.jakab.yearinseconds.extra.OPEN_DATE"
    private const val CHANNEL_ID = "daily_reminder"
    private const val NOTIFICATION_ID = 1

    /** Schedules the next reminder, or cancels it when turned off. */
    fun schedule(context: Context, settings: ReminderSettings) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmIntent(context)
        alarms.cancel(pending)
        if (!settings.enabled) return
        val at = nextTriggerMillis(ZonedDateTime.now(), settings.minutesOfDay)
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
    }

    /** The next time of day [minutesOfDay] after [now] (today if still ahead, else tomorrow). */
    fun nextTriggerMillis(now: ZonedDateTime, minutesOfDay: Int): Long {
        var at = now.toLocalDate().atTime(minutesOfDay / 60, minutesOfDay % 60).atZone(now.zone)
        // A little slack so a reminder delivered right on time schedules tomorrow, not today again.
        if (!at.isAfter(now.plusSeconds(30))) at = at.plusDays(1)
        return at.toInstant().toEpochMilli()
    }

    /** Reads the saved state directly (the receiver may run without the app's UI). */
    fun readState(context: Context): PersistedState? {
        for (name in listOf("state.json", "state.json.bak")) {
            val f = File(context.filesDir, name)
            if (!f.exists()) continue
            runCatching { return StateJson.decode(f.readText()) }
        }
        return null
    }

    /** Shows the notification if [today] has no video saved. */
    @SuppressLint("MissingPermission") // checked in canNotify()
    fun notifyIfDayEmpty(context: Context, state: PersistedState, today: LocalDate = LocalDate.now(ZoneId.systemDefault())) {
        val filled = state.years[today.year]?.selections?.containsKey(today) == true
        if (filled || !canNotify(context)) return
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN_DATE, today.toString())
        val content = PendingIntent.getActivity(
            context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val dateText = today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Add today's moment")
            .setContentText("Nothing saved for $dateText yet. Tap to choose a video.")
            .setContentIntent(content)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    /** False when the user blocked notifications for the app (or hasn't allowed them on Android 13+). */
    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A reminder on days you haven't added a video yet"
            }
        )
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_REMIND),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
