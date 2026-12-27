@file:OptIn(ExperimentalMaterial3Api::class)

package fi.jakab.yearinseconds.ui

import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import fi.jakab.yearinseconds.data.Corner
import fi.jakab.yearinseconds.data.DATE_MARGIN_FRACTION
import fi.jakab.yearinseconds.data.DATE_TEXT_FRACTION
import fi.jakab.yearinseconds.data.OutputSettings
import fi.jakab.yearinseconds.data.buildTimeline
import fi.jakab.yearinseconds.data.dateFormatter
import fi.jakab.yearinseconds.data.emptyDaysUpToLast
import fi.jakab.yearinseconds.data.toPreviewItem
import java.time.LocalDate

/** Plays the video as it will be exported: the filled days in date order. */
@AndroidOptIn(UnstableApi::class)
@Composable
fun PreviewScreen(vm: AppViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = vm.settings
    val timeline = remember { buildTimeline(vm.year, vm.selections) }
    val emptyDays = remember { emptyDaysUpToLast(vm.year, vm.selections) }
    var index by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf<List<LocalDate>>(emptyList()) }

    val player = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(player) {
        player.setMediaItems(timeline.map { it.toPreviewItem(settings.defaultLengthMs) })
        player.prepare()
        player.play()
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                index = player.currentMediaItemIndex
            }

            override fun onPlayerError(error: PlaybackException) {
                // A missing or unreadable file: note the day and carry on with the next one.
                val i = player.currentMediaItemIndex
                timeline.getOrNull(i)?.let { failed = failed + it.date }
                if (i + 1 < player.mediaItemCount) {
                    player.seekTo(i + 1, 0L)
                    player.prepare()
                    player.play()
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    val current = timeline.getOrNull(index)
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Preview")
                        if (current != null) {
                            Text(
                                "Day ${index + 1} of ${timeline.size}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().background(Color.Black)) {
            if (emptyDays > 0) {
                Text(
                    "$emptyDays day${if (emptyDays == 1) "" else "s"} without a video ${if (emptyDays == 1) "is" else "are"} skipped.",
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            if (failed.isNotEmpty()) {
                Text(
                    "Could not play: " + failed.joinToString { it.toString() },
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                )
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val o = settings.orientation
                // The frame has the export's shape, so the date sits where it will in the file.
                Box(Modifier.aspectRatio(o.width.toFloat() / o.height)) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShowMultiWindowTimeBar(true)
                                controllerShowTimeoutMs = 2000
                                this.player = player
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (settings.showDate && current != null) {
                        DateLabel(current.date, settings)
                    }
                }
            }
        }
    }
}

/** Same placement and relative size as the label burned in by the export. */
@Composable
private fun DateLabel(date: LocalDate, settings: OutputSettings) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val shorter = if (maxWidth < maxHeight) maxWidth else maxHeight
        val fontSize = with(LocalDensity.current) { (shorter * DATE_TEXT_FRACTION).toSp() }
        val margin = shorter * DATE_MARGIN_FRACTION
        val alignment = if (settings.corner == Corner.BOTTOM_LEFT) Alignment.BottomStart else Alignment.BottomEnd
        Text(
            date.format(dateFormatter(settings.datePattern)),
            color = Color.White,
            fontSize = fontSize,
            modifier = Modifier
                .align(alignment)
                .padding(margin)
                .background(Color(0x66000000), RoundedCornerShape(2.dp))
                .padding(horizontal = shorter * 0.01f),
        )
    }
}
