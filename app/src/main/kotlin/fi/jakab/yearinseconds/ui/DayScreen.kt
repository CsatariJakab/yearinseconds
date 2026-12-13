@file:OptIn(ExperimentalMaterial3Api::class)

package fi.jakab.yearinseconds.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.key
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
import androidx.media3.common.PlaybackException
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

/**
 * Pick which video and which second represents [date]. Changes are a draft until Save;
 * leaving with unsaved changes asks first. Each day gets fresh state (and player).
 */
@Composable
fun DayScreen(
    vm: AppViewModel,
    date: LocalDate,
    onBack: () -> Unit,
    onNavigate: (LocalDate) -> Unit,
) {
    key(date) { DayEditor(vm, date, onBack, onNavigate) }
}

@AndroidOptIn(UnstableApi::class)
@Composable
private fun DayEditor(
    vm: AppViewModel,
    date: LocalDate,
    onBack: () -> Unit,
    onNavigate: (LocalDate) -> Unit,
) {
    val context = LocalContext.current
    val saved = vm.selections[date]
    // A video picked in the browser from another day isn't among this day's videos; show it anyway.
    var browsedVideo by remember { mutableStateOf<VideoRef?>(null) }
    var browsing by remember { mutableStateOf(false) }
    val dayVideos = vm.candidates(date)
    val candidates = browsedVideo
        ?.takeIf { b -> dayVideos.none { it.uri == b.uri } }
        ?.let { dayVideos + it }
        ?: dayVideos

    // Draft, initialised from what is saved.
    var draftUri by remember { mutableStateOf(saved?.uri) }
    var startMs by remember { mutableLongStateOf(saved?.startMs ?: 0L) }
    var durationMs by remember { mutableLongStateOf(saved?.durationMs ?: 0L) }
    var dragging by remember { mutableStateOf(false) }
    var pendingLeave by remember { mutableStateOf<(() -> Unit)?>(null) }
    var playerError by remember { mutableStateOf<String?>(null) }

    val draftVideo = candidates.firstOrNull { it.uri == draftUri }
    val dirty = draftUri != saved?.uri || (draftUri != null && startMs != saved?.startMs)
    val maxStart = (durationMs - CLIP_MS).coerceAtLeast(0L)

    val player = remember {
        ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_OFF }
    }
    val currentUri by rememberUpdatedState(draftUri)

    fun chooseVideo(video: VideoRef) {
        val s = saved
        if (s != null && s.uri == video.uri) {
            startMs = s.startMs
            durationMs = if (s.durationMs > 0) s.durationMs else video.durationMs
        } else {
            startMs = 0L
            durationMs = video.durationMs
        }
        draftUri = video.uri
    }

    fun save() {
        val uri = draftUri
        if (uri == null) {
            vm.clear(date)
        } else {
            val name = draftVideo?.name ?: saved?.name ?: "video"
            vm.saveDay(date, uri, name, startMs, durationMs)
        }
    }

    fun discard() {
        draftUri = saved?.uri
        startMs = saved?.startMs ?: 0L
        durationMs = saved?.durationMs ?: 0L
        player.seekTo(startMs)
    }

    /** Runs [action] now, or after asking when there are unsaved changes. */
    fun leave(action: () -> Unit) {
        if (dirty) pendingLeave = action else action()
    }

    fun seekAndLoop(ms: Long) {
        startMs = ms
        player.seekTo(ms)
        player.play()
    }

    BackHandler(enabled = dirty) { pendingLeave = onBack }
    // Registered later, so it wins while the browser is open.
    BackHandler(enabled = browsing) { browsing = false }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) vm.addPickedToDay(date, uri) { chooseVideo(it) } }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val d = player.duration
                if (playbackState == Player.STATE_READY && d != C.TIME_UNSET && d > 0) {
                    durationMs = d
                    currentUri?.let { vm.updateDuration(date, it, d) }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                playerError = error.errorCodeName + (error.cause?.message?.let { ": $it" } ?: "")
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    // Load the draft video and jump to its second.
    LaunchedEffect(draftUri) {
        playerError = null
        val uri = draftUri
        if (uri == null) {
            player.stop()
            player.clearMediaItems()
            return@LaunchedEffect
        }
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.seekTo(startMs)
        player.play()
    }

    // Loop the chosen second.
    LaunchedEffect(player) {
        while (true) {
            if (!dragging && !browsing && currentUri != null) {
                val pastEnd = player.isPlaying && player.currentPosition >= startMs + CLIP_MS
                if (pastEnd || player.playbackState == Player.STATE_ENDED) {
                    player.seekTo(startMs)
                    player.play()
                }
            }
            delay(30)
        }
    }

    // The player keeps its state while the browser covers the editor; just pause it.
    LaunchedEffect(browsing) {
        if (browsing) player.pause() else if (draftUri != null) player.play()
    }

    if (browsing) {
        VideoBrowser(
            vm = vm,
            forDate = date,
            currentUri = draftUri,
            onPick = { video ->
                browsedVideo = video
                chooseVideo(video)
                browsing = false
            },
            onClose = { browsing = false },
        )
        return
    }

    pendingLeave?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingLeave = null },
            title = { Text("Unsaved changes") },
            text = { Text("Save the changes for ${date.format(TITLE_FORMAT)}?") },
            confirmButton = {
                TextButton(onClick = { save(); pendingLeave = null; action() }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { pendingLeave = null; action() }) { Text("Discard") }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(date.format(TITLE_FORMAT)) },
                navigationIcon = {
                    IconButton(onClick = { leave(onBack) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { leave { onNavigate(date.minusDays(1)) } },
                        enabled = date.dayOfYear > 1,
                    ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day") }
                    IconButton(
                        onClick = { leave { onNavigate(date.plusDays(1)) } },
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
                if (draftUri != null) {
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
                        when {
                            saved != null -> "This day will be left empty when you save"
                            candidates.isEmpty() -> "No videos recorded on this day. Browse to use one from another day."
                            else -> "Tap a video below to use it for this day"
                        },
                        color = Color.White,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                playerError?.let {
                    Text(
                        "Can't play this video ($it)",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (draftUri != null) {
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
                            seekAndLoop(startMs.coerceIn(0L, maxStart))
                        },
                        valueRange = 0f..maxStart.toFloat().coerceAtLeast(1f),
                        enabled = maxStart > 0,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(-1000L to "−1 s", -100L to "−0.1 s", 100L to "+0.1 s", 1000L to "+1 s").forEach { (delta, label) ->
                            OutlinedButton(
                                onClick = { seekAndLoop((startMs + delta).coerceIn(0L, maxStart)) },
                                contentPadding = PaddingValues(horizontal = 8.dp),
                                modifier = Modifier.weight(1f),
                            ) { Text(label) }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(onClick = { save() }, enabled = dirty, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                    OutlinedButton(onClick = { discard() }, enabled = dirty, modifier = Modifier.weight(1f)) {
                        Text("Discard changes")
                    }
                }
                val cutFailed = !dirty && date in vm.cutFailed
                Text(
                    when {
                        dirty -> "Unsaved changes"
                        saved == null -> "Nothing saved for this day"
                        date in vm.cutting -> "Saved, storing the second on the phone…"
                        saved.existingClip() != null -> "Saved, the second is stored on the phone"
                        cutFailed -> "Saved, but the second couldn't be stored yet: the original video " +
                            "must be reachable (needs internet if it's only in Google Photos)"
                        else -> "Saved"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        dirty -> MaterialTheme.colorScheme.primary
                        cutFailed -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (cutFailed) {
                    TextButton(onClick = { vm.retryCut(date) }) { Text("Try again") }
                }
                if (draftUri != null) {
                    TextButton(onClick = { draftUri = null }) {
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
                            selected = video.uri == draftUri,
                            onClick = { if (video.uri != draftUri) chooseVideo(video) },
                            // The saved video can't be removed; choose another one or clear the day first.
                            onRemove = if (video.source == Source.PICKED && video.uri != saved?.uri) {
                                {
                                    if (draftUri == video.uri) discard()
                                    vm.removePicked(date, video.uri)
                                }
                            } else null,
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(onClick = { browsing = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.DateRange, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Phone videos")
                }
                FilledTonalButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Google Photos")
                }
            }
            Text(
                "Phone videos opens at this day. Google Photos also shows videos that are only in the " +
                    "cloud. Any video can be used for this day, whatever its date.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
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
