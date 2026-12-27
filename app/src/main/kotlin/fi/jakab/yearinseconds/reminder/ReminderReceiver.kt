package fi.jakab.yearinseconds.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** The alarm went off: notify if today is still empty, then schedule tomorrow. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Reminders.ACTION_REMIND) return
        val pending = goAsync()
        Thread {
            try {
                val state = Reminders.readState(context)
                val reminder = state?.reminder
                if (state != null && reminder != null && reminder.enabled) {
                    Reminders.notifyIfDayEmpty(context, state)
                    Reminders.schedule(context, reminder)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}

/** Alarms are cleared by a reboot and by an app update (and clock changes move them): re-schedule. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> Unit
            else -> return
        }
        val pending = goAsync()
        Thread {
            try {
                Reminders.readState(context)?.reminder?.let { Reminders.schedule(context, it) }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
