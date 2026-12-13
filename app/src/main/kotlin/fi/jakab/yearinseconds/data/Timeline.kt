package fi.jakab.yearinseconds.data

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import fi.jakab.yearinseconds.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One second of the final video. */
data class TimelineEntry(val date: LocalDate, val selection: Selection?)

/**
 * Every day from 1 January up to the last day that has a selection.
 * Days in between without a selection stay in the list and become black seconds.
 */
fun buildTimeline(year: Int, selections: Map<LocalDate, Selection>): List<TimelineEntry> {
    val last = selections.keys.filter { it.year == year }.maxOrNull() ?: return emptyList()
    val out = ArrayList<TimelineEntry>(last.dayOfYear)
    var day = LocalDate.of(year, 1, 1)
    while (!day.isAfter(last)) {
        out += TimelineEntry(day, selections[day])
        day = day.plusDays(1)
    }
    return out
}

/** The bundled 1 s black clip (with silent audio) used for empty days. */
fun blackClipUri(context: Context): Uri =
    Uri.parse("android.resource://${context.packageName}/${R.raw.black_1s}")

/** The day as a media item: its cut clip, the chosen second of the original, or the black clip. */
fun TimelineEntry.toMediaItem(blackClip: Uri): MediaItem {
    val sel = selection
        ?: return MediaItem.Builder().setUri(blackClip).setMediaId(date.toString()).build()
    // The cut clip is exactly the chosen second: use it whole.
    sel.existingClip()?.let { clip ->
        return MediaItem.Builder().setUri(Uri.fromFile(clip)).setMediaId(date.toString()).build()
    }
    val start = sel.clampedStartMs()
    return MediaItem.Builder()
        .setUri(sel.uri)
        .setMediaId(date.toString())
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(start)
                .setEndPositionMs(start + CLIP_MS)
                .build()
        )
        .build()
}

fun dateFormatter(pattern: String): DateTimeFormatter =
    runCatching { DateTimeFormatter.ofPattern(pattern, Locale.getDefault()) }
        .getOrDefault(DateTimeFormatter.ISO_LOCAL_DATE)
