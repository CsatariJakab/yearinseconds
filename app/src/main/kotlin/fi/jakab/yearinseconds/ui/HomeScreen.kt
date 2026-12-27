@file:OptIn(ExperimentalMaterial3Api::class)

package fi.jakab.yearinseconds.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import fi.jakab.yearinseconds.data.Selection
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HomeScreen(
    vm: AppViewModel,
    calendarState: LazyGridState,
    onOpenDay: (LocalDate) -> Unit,
    onPreview: () -> Unit,
    onExport: () -> Unit,
    onSettings: () -> Unit,
) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        val text = vm.message ?: return@LaunchedEffect
        snackbar.showSnackbar(text)
        vm.message = null
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshAccess() }

    LaunchedEffect(Unit) { vm.refreshAccess() }

    val year = vm.year
    val selections = vm.selections
    val filled = selections.keys.count { it.year == year }
    val daysInYear = LocalDate.of(year, 1, 1).lengthOfYear()

    // Jump to the current month once per year shown (the current year), else to January.
    LaunchedEffect(year, vm.loaded) {
        if (!vm.loaded || vm.calendarJumpedYear == year) return@LaunchedEffect
        vm.calendarJumpedYear = year
        val today = LocalDate.now()
        calendarState.scrollToItem(monthHeaderIndex(year, if (today.year == year) today.monthValue else 1))
    }

    // Asked once after installing or updating; the answer can be changed in Settings.
    if (vm.loaded && !vm.reminder.asked) ReminderPrompt(vm)

    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete the $year project?") },
            text = {
                Text(
                    "This deletes the ${vm.projectDayCount(year)} chosen seconds of $year and the clips " +
                        "stored for them. Your original videos are not touched. This can't be undone."
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.deleteProject(year); confirmDelete = false }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Year in Seconds") },
                actions = {
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Delete $year project…") },
                            enabled = vm.projectDayCount(year) > 0,
                            onClick = { menuOpen = false; confirmDelete = true },
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { vm.changeYear(-1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous year")
                }
                Text("$year", style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = { vm.changeYear(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next year")
                }
                Spacer(Modifier.weight(1f))
                Text("$filled / $daysInYear days", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.width(8.dp))
            }

            if (!vm.hasMediaAccess) {
                Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Allow access to the videos on this phone. The app only uses videos stored on the phone, so they also play offline.")
                        Spacer(Modifier.size(8.dp))
                        Button(onClick = { permissionLauncher.launch(vm.media.requiredPermissions) }) {
                            Text("Allow access")
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(onClick = onPreview, enabled = filled > 0, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Preview")
                }
                Button(onClick = onExport, enabled = filled > 0, modifier = Modifier.weight(1f)) {
                    Text("Export video")
                }
            }
            CalendarGrid(vm, year, selections, calendarState, onOpenDay)
        }
    }
}

@Composable
private fun CalendarGrid(
    vm: AppViewModel,
    year: Int,
    selections: Map<LocalDate, Selection>,
    state: LazyGridState,
    onOpenDay: (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    val weekdays = listOf("M", "T", "W", "T", "F", "S", "S")
    LazyVerticalGrid(
        columns = GridCells.Fixed(7),
        state = state,
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        for (month in 1..12) {
            val first = LocalDate.of(year, month, 1)
            item(key = "header-$month", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(top = 12.dp, bottom = 2.dp)) {
                    Text(
                        first.month.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            items(7, key = { "weekday-$month-$it" }) { i ->
                Text(
                    weekdays[i],
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            val offset = first.dayOfWeek.value - 1 // Monday first
            items(offset, key = { "empty-$month-$it" }) { Spacer(Modifier.aspectRatio(1f)) }
            items(first.lengthOfMonth(), key = { "day-$month-$it" }) { i ->
                val date = first.plusDays(i.toLong())
                DayCell(
                    date = date,
                    selection = selections[date],
                    candidateCount = vm.candidates(date).size,
                    isToday = date == today,
                    onClick = { onOpenDay(date) },
                )
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    selection: Selection?,
    candidateCount: Int,
    isToday: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        selection != null -> Color.Black
        candidateCount > 0 -> colors.secondaryContainer
        else -> colors.surfaceVariant
    }
    var modifier = Modifier
        .aspectRatio(1f)
        .clip(RoundedCornerShape(6.dp))
        .background(background)
    if (isToday) modifier = modifier.border(2.dp, colors.primary, RoundedCornerShape(6.dp))
    Box(modifier.clickable(onClick = onClick)) {
        // Only a stored JPEG is shown here: decoding frames from many full-size videos at once
        // can use up the phone's video decoders and leave every player in the app black.
        val thumb = selection?.existingThumb()
        if (thumb != null) {
            AsyncImage(
                model = thumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            "${date.dayOfMonth}",
            style = MaterialTheme.typography.labelSmall,
            color = if (selection != null) Color.White else colors.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(2.dp)
                .background(
                    if (selection != null) Color(0x80000000) else Color.Transparent,
                    RoundedCornerShape(3.dp),
                )
                .padding(horizontal = 3.dp),
        )
        if (selection == null && candidateCount > 0) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .size(6.dp)
                    .background(colors.primary, CircleShape),
            )
        }
    }
}

/** Index of a month's header in the calendar grid (header + 7 weekday labels + offset + days per month). */
private fun monthHeaderIndex(year: Int, month: Int): Int =
    (1 until month).sumOf { m ->
        val first = LocalDate.of(year, m, 1)
        1 + 7 + (first.dayOfWeek.value - 1) + first.lengthOfMonth()
    }
