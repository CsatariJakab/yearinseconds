package fi.jakab.yearinseconds.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import fi.jakab.yearinseconds.reminder.Reminders
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

fun formatTimeOfDay(minutes: Int): String =
    LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

fun pickTimeOfDay(context: Context, minutes: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(hour * 60 + minute) },
        minutes / 60,
        minutes % 60,
        DateFormat.is24HourFormat(context),
    ).show()
}

/** Asks for the notification permission on Android 13+ (no-op below), then calls [onDone]. */
@Composable
fun rememberNotificationPermission(onDone: () -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onDone() }
    return {
        if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else onDone()
    }
}

/** Shown once (after installing or updating): turn the daily reminder on, and at what time? */
@Composable
fun ReminderPrompt(vm: AppViewModel) {
    val context = LocalContext.current
    var minutes by remember { mutableIntStateOf(vm.reminder.minutesOfDay) }
    val askPermission = rememberNotificationPermission {
        vm.updateReminder(vm.reminder.copy(enabled = true, minutesOfDay = minutes, asked = true))
    }
    AlertDialog(
        onDismissRequest = {}, // answer one of the buttons, so it isn't lost by a stray tap
        title = { Text("Daily reminder?") },
        text = {
            Column {
                Text(
                    "Get a notification each day you haven't added a video yet. It comes around the time " +
                        "you choose, when the phone is on (Android may deliver it a little late to save battery)."
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Remind me at ${formatTimeOfDay(minutes)}", modifier = Modifier.weight(1f))
                    TextButton(onClick = { pickTimeOfDay(context, minutes) { minutes = it } }) { Text("Change") }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "You can turn it on or off and change the time any time in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = askPermission) { Text("Turn on") } },
        dismissButton = {
            TextButton(onClick = { vm.updateReminder(vm.reminder.copy(enabled = false, asked = true)) }) {
                Text("No thanks")
            }
        },
    )
}

/** Settings block: on/off, time, and a hint when Android blocks the notification. */
@Composable
fun ReminderSettingsSection(vm: AppViewModel) {
    val context = LocalContext.current
    val r = vm.reminder
    // Re-read when the user comes back from the system settings.
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    val blocked = remember(r, refresh) { r.enabled && !Reminders.canNotify(context) }
    val askPermission = rememberNotificationPermission {
        vm.updateReminder(vm.reminder.copy(enabled = true, asked = true))
        refresh++
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Daily reminder", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(
            checked = r.enabled,
            onCheckedChange = { on ->
                if (on) askPermission() else vm.updateReminder(r.copy(enabled = false, asked = true))
            },
        )
    }
    if (r.enabled) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("At ${formatTimeOfDay(r.minutesOfDay)}", modifier = Modifier.weight(1f))
            OutlinedButton(onClick = {
                pickTimeOfDay(context, r.minutesOfDay) { vm.updateReminder(vm.reminder.copy(minutesOfDay = it)) }
            }) { Text("Change time") }
        }
    }
    Text(
        "Only on days without a video. Comes around that time when the phone is on; Android may " +
            "deliver it a little late to save battery.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
    if (blocked) {
        Text(
            "Notifications are turned off for this app, so the reminder can't show.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        TextButton(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }) { Text("Open notification settings") }
    }
}
