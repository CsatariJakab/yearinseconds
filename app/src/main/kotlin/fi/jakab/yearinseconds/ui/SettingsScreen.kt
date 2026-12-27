@file:OptIn(ExperimentalMaterial3Api::class)

package fi.jakab.yearinseconds.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import fi.jakab.yearinseconds.data.StateJson
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fi.jakab.yearinseconds.data.Corner
import fi.jakab.yearinseconds.data.DATE_PATTERNS
import fi.jakab.yearinseconds.data.Orientation
import fi.jakab.yearinseconds.data.dateFormatter
import java.time.LocalDate

/** Date label, output format and audio. Used by both the preview and the export. */
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s = vm.settings
    val sample = LocalDate.now()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Video settings") },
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
        ) {
            SwitchRow("Show the date on the video", s.showDate) { vm.updateSettings(s.copy(showDate = it)) }

            if (s.showDate) {
                SectionTitle("Date format")
                DATE_PATTERNS.forEach { pattern ->
                    RadioRow(
                        label = sample.format(dateFormatter(pattern)),
                        selected = s.datePattern == pattern,
                        onClick = { vm.updateSettings(s.copy(datePattern = pattern)) },
                    )
                }
                SectionTitle("Corner")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Corner.entries.forEach { corner ->
                        FilterChip(
                            selected = s.corner == corner,
                            onClick = { vm.updateSettings(s.copy(corner = corner)) },
                            label = { Text(corner.label) },
                        )
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            SectionTitle("Default length per day")
            SecondsField(s.defaultLengthMs, { vm.updateSettings(vm.settings.copy(defaultLengthMs = it)) })
            Text(
                "Any length, e.g. 1.5 or 2. Days with their own length keep it, and a day whose video " +
                    "is shorter uses the whole video. Changing this re-stores the affected days in the background.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            SectionTitle("Video shape")
            Orientation.entries.forEach { o ->
                RadioRow(
                    label = o.label,
                    selected = s.orientation == o,
                    onClick = { vm.updateSettings(s.copy(orientation = o)) },
                )
            }
            Text(
                "Clips of the other shape are fitted inside with black bars.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            SwitchRow("Keep the original sound", s.keepAudio) { vm.updateSettings(s.copy(keepAudio = it)) }

            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            SectionTitle("Reminder")
            ReminderSettingsSection(vm)

            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            SectionTitle("About")
            AboutSection()
        }
    }
}

/** App name and the installed version, e.g. "Version 0.6.0 (build 600)". */
@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val info = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    }
    Text("Year in Seconds", style = MaterialTheme.typography.bodyLarge)
    Text(
        "Version ${info?.versionName ?: "?"} (build ${info?.longVersionCode ?: "?"})",
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        "Save format ${StateJson.VERSION}. Your projects stay on this phone.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.size(4.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
