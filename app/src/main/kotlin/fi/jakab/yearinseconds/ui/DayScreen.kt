@file:OptIn(ExperimentalMaterial3Api::class)

package fi.jakab.yearinseconds.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import fi.jakab.yearinseconds.data.CLIP_MS
import fi.jakab.yearinseconds.data.Source
import fi.jakab.yearinseconds.data.VideoRef
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

private val TITLE_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.getDefault())

/** Pick which video and which second represents [date]. Every change is saved immediately. */
@AndroidOptIn(UnstableApi::class)
@Composable
fun DayScreen(
    vm: AppViewModel,
    date: LocalDate,
    onBack: () -> Unit,
    onNavigate: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    val candidates = vm.candidates(date)
    val selection = vm.selections[date]
    val activeUri = selection?.uri

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris -> vm.addPicked(date, uris) }
    val otherApps = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris -> vm.addPicked(date, uris) }

    // Local slider state so dragging is smooth; committed to the view model when released.
    var startMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    val currentDate by rememberUpdatedState(date)
    val currentUri by rememberUpdatedState(activeUri)

    val player = remember {
        ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_OFF }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val d = player.duration
                if (playbackState == Player.STATE_READY && d != C.TIME_UNSET && d > 0) {
                    durationMs = d
                    currentUri?.let { vm.updateDuration(currentDate, it, d) }
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Load the selected video and jump to its chosen second.
    LaunchedEffect(date, activeUri) {
        if (activeUri == null || selection == null) {
            player.stop()
            player.clearMediaItems()
            return@LaunchedEffect
        }
        durationMs = selection.durationMs
        startMs = selection.clampedStartMs()
        player.setMediaItem(MediaItem.fromUri(activeUri))
        player.prepare()
        player.seekTo(startMs)
        player.play()
    }

    // Loop the chosen second.
    LaunchedEffect(player) {
        while (true) {
            if (!dragging && currentUri != null) {
                val pastEnd = player.isPlaying && player.currentPosition >= startMs + CLIP_MS
                if (pastEnd || player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(startMs)
                    player.play()
                }
            }
            delay(30)
        }
    }

    fun commit(ms: Long) {
        startMs = ms
        vm.setStart(date, ms)
        player.seekTo(ms)
        player.play()
    }

    val maxStart = (durationMs - CLIP_MS).coerceAtLeast(0L)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(date.format(TITLE_FORMAT)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { onNavigate(date.minusDays(1)) },
                        enabled = date.dayOfYear > 1,
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day") }
                    IconButton(
                        onClick = { onNavigate(date.plusDays(1)) },
                        enabled = date.plusDays(1).year == date.year,
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (activeUri != null) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                this.player = player
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        if (candidates.isEmpty()) "No videos for this day yet" else "Tap a video below to use it for this day",
                        color = Color.White,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            if (selection != null) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(
                        "Second starts at ${formatSeconds(startMs)} of ${if (durationMs > 0) formatSeconds(durationMs) else "?"}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Slider(
                        value = startMs.toFloat().coerceIn(0f, maxStart.toFloat()),
                        onValueChange = { v ->
                            dragging = true
                            player.pause()
                            // Snap to 0.1 s.
                            startMs = (v / 100f).roundToLong() * 100L
                            player.seekTo(startMs)
                        },
                        onValueChangeFinished = {
                            dragging = false
                            commit(startMs.coerceIn(0L, maxStart))
                        },
                        valueRange = 0f..maxStart.toFloat().coerceAtLeast(1f),
                        enabled = maxStart > 0,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(-1000L to "−1 s", -100L to "−0.1 s", 100L to "+0.1 s", 1000L to "+1 s").forEach { (delta, label) ->
                            OutlinedButton(
                                onClick = { commit((startMs + delta).coerceIn(0L, maxStart)) },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text(label) }
                        }
                    }
                    TextButton(onClick = { vm.clear(date) }) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Leave this day empty")
                    }
                }
            }

            Text(
                if (candidates.isEmpty()) "Videos" else "Videos (${candidates.size})",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
            if (candidates.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(candidates, key = { it.uri }) { video ->
                        CandidateTile(
                            video = video,
                            selected = video.uri == activeUri,
                            onClick = { if (video.uri != activeUri) vm.select(date, video) },
                            onRemove = if (video.source == Source.PICKED) {
                                { vm.removePicked(date, video.uri) }
                            } else null,
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("From Photos")
                }
                FilledTonalButton(onClick = { otherApps.launch("video/*") }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Other apps")
                }
            }
            Text(
                "Videos added here are used for this day, whatever their recording date.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CandidateTile(
    video: VideoRef,
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(Modifier.width(110.dp)) {
        Box(
            Modifier
                .size(110.dp)
                .clip(shape)
                .background(Color.Black)
                .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, shape)
                .clickable(onClick = onClick),
        ) {
            VideoThumb(video.uri, 1000L, Modifier.fillMaxSize())
            if (video.durationMs > 0) {
                Text(
                    formatSeconds(video.durationMs),
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color(0x99000000), RoundedCornerShape(3.dp))
                        .padding(horizontal = 3.dp),
                )
            }
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.align(Alignment.TopEnd).size(32.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Remove",
                        tint = Color.White,
                        modifier = Modifier.background(Color(0x99000000), RoundedCornerShape(50)),
                    )
                }
            }
        }
        Text(
            video.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
