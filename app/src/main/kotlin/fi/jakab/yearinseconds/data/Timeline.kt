package fi.jakab.yearinseconds.data

import android.net.Uri
import androidx.media3.common.MediaItem
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One day of the final video. */
data class TimelineEntry(val date: LocalDate, val selection: Selection)

/** The filled days of [year], in date order. Empty days are left out of the video. */
fun buildTimeline(year: Int, selections: Map<LocalDate, Selection>): List<TimelineEntry> =
    selections.filterKeys { it.year == year }
        .toSortedMap()
        .map { (date, sel) -> TimelineEntry(date, sel) }

/** Days without a video between 1 January and the last filled day (they are skipped). */
fun emptyDaysUpToLast(year: Int, selections: Map<LocalDate, Selection>): Int {
    val filled = selections.keys.filter { it.year == year }
    val last = filled.maxOrNull() ?: return 0
    return last.dayOfYear - filled.size
}

/** Total length of the video in milliseconds. */
fun List<TimelineEntry>.totalMs(defaultLengthMs: Long): Long =
    sumOf { it.selection.effectiveLengthMs(defaultLengthMs) }

/**
 * The day for the preview player: its stored clip (already cut, cropped and volume-adjusted),
 * else the chosen part of the original.
 */
fun TimelineEntry.toPreviewItem(defaultLengthMs: Long): MediaItem {
    selection.existingClip()?.let { clip ->
        return MediaItem.Builder().setUri(Uri.fromFile(clip)).setMediaId(date.toString()).build()
    }
    return originalItem(selection, defaultLengthMs, date.toString())
}

/** The chosen part of the original video as a clipped media item. */
fun originalItem(sel: Selection, defaultLengthMs: Long, mediaId: String = ""): MediaItem {
    val length = sel.effectiveLengthMs(defaultLengthMs)
    val start = sel.clampedStartMs(length)
    return MediaItem.Builder()
        .setUri(sel.uri)
        .setMediaId(mediaId)
        .setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(start)
                .setEndPositionMs(start + length)
                .build()
        )
        .build()
}

fun dateFormatter(pattern: String): DateTimeFormatter =
    runCatching { DateTimeFormatter.ofPattern(pattern, Locale.getDefault()) }
        .getOrDefault(DateTimeFormatter.ISO_LOCAL_DATE)

fun formatLength(ms: Long): String {
    val totalSeconds = (ms + 500) / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
