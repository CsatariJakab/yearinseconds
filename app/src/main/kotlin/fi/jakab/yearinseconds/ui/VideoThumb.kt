package fi.jakab.yearinseconds.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.request.videoFrameMillis

/** A still frame of [uri] at [frameMs]. */
@Composable
fun VideoThumb(uri: String, frameMs: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val request = remember(uri, frameMs) {
        ImageRequest.Builder(context)
            .data(Uri.parse(uri))
            .videoFrameMillis(frameMs)
            .decoderFactory(VideoFrameDecoder.Factory())
            .crossfade(true)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
    )
}

fun formatSeconds(ms: Long): String = String.format(java.util.Locale.US, "%.1f s", ms / 1000.0)
