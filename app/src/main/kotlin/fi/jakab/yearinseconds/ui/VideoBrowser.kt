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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fi.jakab.yearinseconds.data.VideoRef
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private sealed interface BrowserItem {
    data class Header(val date: LocalDate, val count: Int) : BrowserItem
    data class Video(val ref: VideoRef) : BrowserItem
}

private val HEADER_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.getDefault())
private val SHORT_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

/**
 * Every video on the phone, oldest first, grouped by recording day. Opens scrolled to [forDate]
 * (or the nearest later day with videos). Any video can be picked, whatever its date.
 */
@Composable
fun VideoBrowser(
    vm: AppViewModel,
    forDate: LocalDate,
    currentUri: String?,
    onPick: (VideoRef) -> Unit,
    onClose: () -> Unit,
) {
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { vm.refreshAccess() }
    // Pick up videos downloaded since the last scan.
    LaunchedEffect(Unit) { vm.refreshAccess() }

    val videos = vm.deviceVideos
    val entries = remember(videos) {
        videos.keys.sorted().flatMap { day ->
            val list = videos.getValue(day)
            listOf<BrowserItem>(BrowserItem.Header(day, list.size)) + list.map { BrowserItem.Video(it) }
        }
    }
    val targetIndex = remember(entries, forDate) {
        val i = entries.indexOfFirst { it is BrowserItem.Header && !it.date.isBefore(forDate) }
        if (i >= 0) i else entries.indexOfLast { it is BrowserItem.Header }.coerceAtLeast(0)
    }

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    var scrolledToTarget by remember { mutableStateOf(false) }
    LaunchedEffect(entries) {
        if (entries.isNotEmpty() && !scrolledToTarget) {
            gridState.scrollToItem(targetIndex)
            scrolledToTarget = true
        }
    }

    val zone = ZoneId.systemDefault()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Videos on this phone")
                        Text(
                            "Choosing for ${forDate.format(HEADER_FORMAT)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { scope.launch { gridState.scrollToItem(targetIndex) } },
                        enabled = entries.isNotEmpty(),
                    ) { Icon(Icons.Filled.DateRange, contentDescription = "Jump to this day") }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                !vm.hasMediaAccess -> CenteredMessage(
                    "Allow access to the videos on this phone to browse them.",
                    button = "Allow access",
                    onClick = { permissionLauncher.launch(vm.media.requiredPermissions) },
                )
                entries.isEmpty() -> CenteredMessage(
                    "No videos found on this phone. Videos that are only in Google Photos " +
                        "need to be downloaded first (open the video, ⋮ → Download).",
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    state = gridState,
                    contentPadding = PaddingValues(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(
                        entries,
                        key = {
                            when (it) {
                                is BrowserItem.Header -> "h-${it.date}"
                                is BrowserItem.Video -> "v-${it.ref.uri}"
                            }
                        },
                        span = {
                            if (it is BrowserItem.Header) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                        },
                    ) { item ->
                        when (item) {
                            is BrowserItem.Header -> DayHeader(item, isTarget = item.date == forDate)
                            is BrowserItem.Video -> {
                                val used = vm.daysUsing(item.ref.uri).filter { it != forDate }
                                val time = item.ref.takenAtMs?.let {
                                    Instant.ofEpochMilli(it).atZone(zone).format(TIME_FORMAT)
                                }
                                BrowserTile(
                                    video = item.ref,
                                    time = time,
                                    usedOn = used.firstOrNull()?.format(SHORT_FORMAT),
                                    selected = item.ref.uri == currentUri,
                                    onClick = { onPick(item.ref) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(header: BrowserItem.Header, isTarget: Boolean) {
    val colors = MaterialTheme.colorScheme
    Text(
        header.date.format(HEADER_FORMAT) + " · ${header.count}" + if (isTarget) "  ← this day" else "",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = if (isTarget) FontWeight.Bold else FontWeight.Normal,
        color = if (isTarget) colors.primary else colors.onSurface,
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
    )
}

@Composable
private fun BrowserTile(
    video: VideoRef,
    time: String?,
    usedOn: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(Color.Black)
            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, shape)
            .clickable(onClick = onClick),
    ) {
        VideoThumb(video.uri, 1000L, Modifier.fillMaxSize())
        if (time != null) Badge(time, Modifier.align(Alignment.TopStart))
        if (usedOn != null) Badge("Used $usedOn", Modifier.align(Alignment.BottomStart))
        if (video.durationMs > 0) Badge(formatSeconds(video.durationMs), Modifier.align(Alignment.BottomEnd))
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier) {
    Text(
        text,
        color = Color.White,
        style = MaterialTheme.typography.labelSmall,
        modifier = modifier
            .padding(3.dp)
            .background(Color(0x99000000), RoundedCornerShape(3.dp))
            .padding(horizontal = 3.dp),
    )
}

@Composable
private fun CenteredMessage(text: String, button: String? = null, onClick: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, textAlign = TextAlign.Center)
        if (button != null) {
            Spacer(Modifier.size(12.dp))
            Button(onClick = onClick) { Text(button) }
        }
    }
}
