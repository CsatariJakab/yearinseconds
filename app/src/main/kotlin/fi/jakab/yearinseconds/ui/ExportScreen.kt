@file:OptIn(ExperimentalMaterial3Api::class)

package fi.jakab.yearinseconds.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import fi.jakab.yearinseconds.data.buildTimeline
import fi.jakab.yearinseconds.data.dateFormatter
import fi.jakab.yearinseconds.data.emptyDaysUpToLast
import fi.jakab.yearinseconds.data.formatLength
import fi.jakab.yearinseconds.data.totalMs

@Composable
fun ExportScreen(vm: AppViewModel, onBack: () -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val state = vm.exportState
    val running = state is ExportState.Running
    val timeline = buildTimeline(vm.year, vm.selections)
    val emptyDays = emptyDaysUpToLast(vm.year, vm.selections)
    val totalMs = timeline.totalMs(vm.settings.defaultLengthMs)
    val settings = vm.settings

    // Transformer only runs while the app is alive; keep the screen on meanwhile.
    val view = LocalView.current
    DisposableEffect(running) {
        view.keepScreenOn = running
        onDispose { view.keepScreenOn = false }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Export ${vm.year}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (timeline.isEmpty()) {
                        Text("No days filled yet.")
                    } else {
                        val first = timeline.first().date
                        val last = timeline.last().date
                        Text("${first.format(dateFormatter("d MMM"))} – ${last.format(dateFormatter("d MMM yyyy"))}",
                            style = MaterialTheme.typography.titleMedium)
                        Text("${timeline.size} days, ${formatLength(totalMs)} long")
                        if (emptyDays > 0) {
                            Text(
                                "Not every day is filled: $emptyDays day${if (emptyDays == 1) "" else "s"} " +
                                    "up to ${last.format(dateFormatter("d MMM"))} ${if (emptyDays == 1) "has" else "have"} " +
                                    "no video and ${if (emptyDays == 1) "is" else "are"} skipped.",
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    Text(settings.orientation.label + if (settings.keepAudio) ", with sound" else ", muted")
                    Text(
                        if (settings.showDate) "Date: ${settings.corner.label.lowercase()}, e.g. " +
                            timeline.firstOrNull()?.date?.format(dateFormatter(settings.datePattern)).orEmpty()
                        else "No date label"
                    )
                    TextButton(onClick = onSettings, enabled = !running) { Text("Change settings") }
                }
            }

            when (state) {
                ExportState.Idle -> StartButton(enabled = timeline.isNotEmpty()) { vm.startExport() }

                is ExportState.Running -> {
                    val p = state.progress
                    Text(
                        when {
                            p == null -> "Preparing…"
                            p >= 100 -> "Saving to the gallery…"
                            else -> "Exporting… $p%"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (p == null || p >= 100) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { p / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        "Keep the app open until it finishes. A full year takes a few minutes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { vm.cancelExport() }) { Text("Cancel") }
                }

                is ExportState.Done -> {
                    Text("Saved to Movies/YearInSeconds", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { openVideo(context, state.uri) }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Text("Play")
                        }
                        Button(onClick = { shareVideo(context, state.uri) }) {
                            Icon(Icons.Filled.Share, contentDescription = null)
                            Text(" Share")
                        }
                    }
                    TextButton(onClick = { vm.resetExport() }) { Text("Export again") }
                }

                is ExportState.Failed -> {
                    Text("Export failed", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    Text(state.error, style = MaterialTheme.typography.bodyMedium)
                    StartButton(enabled = timeline.isNotEmpty(), label = "Try again") { vm.startExport() }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StartButton(enabled: Boolean, label: String = "Create video", onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(label) }
}


private fun openVideo(context: Context, uri: Uri) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "video/mp4")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No video player found", Toast.LENGTH_SHORT).show()
    }
}

private fun shareVideo(context: Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("video/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share video"))
}
