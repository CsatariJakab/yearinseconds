package fi.jakab.yearinseconds.data

import java.io.File
import java.time.LocalDate

/** Length of the clip taken from each day. */
const val CLIP_MS = 1000L

/** Date label text height, as a fraction of the video's shorter side (preview and export). */
const val DATE_TEXT_FRACTION = 0.05f

/** Gap between the date label and the video edges, as a fraction of the shorter side. */
const val DATE_MARGIN_FRACTION = 0.035f

enum class Source { DEVICE, PICKED }

/** A video that can be used for a day. */
data class VideoRef(
    val uri: String,
    val name: String,
    /** Epoch millis when recorded, null if unknown. */
    val takenAtMs: Long?,
    /** 0 if unknown; corrected once a player has loaded the file. */
    val durationMs: Long,
    val source: Source,
)

/** The chosen second for a day. */
data class Selection(
    val uri: String,
    val name: String,
    val startMs: Long,
    val durationMs: Long,
    /**
     * The chosen second cut out into app storage (absolute path), so preview and export
     * work offline and don't depend on the original. Null until cut.
     */
    val clipPath: String? = null,
    /** Small JPEG of the clip's first frame, for the calendar (no video decoding there). */
    val thumbPath: String? = null,
) {
    /** Start position that still leaves a full second before the end of the video. */
    fun clampedStartMs(): Long = when {
        durationMs <= 0 -> startMs.coerceAtLeast(0) // duration unknown: trust the stored start
        durationMs <= CLIP_MS -> 0L
        else -> startMs.coerceIn(0, durationMs - CLIP_MS)
    }

    /** The cut clip, if it exists on disk. */
    fun existingClip(): File? = clipPath?.let { File(it) }?.takeIf { it.exists() }

    fun existingThumb(): File? = thumbPath?.let { File(it) }?.takeIf { it.exists() }
}

enum class Corner(val label: String) {
    BOTTOM_LEFT("Bottom left"),
    BOTTOM_RIGHT("Bottom right"),
}

enum class Orientation(val width: Int, val height: Int, val label: String) {
    PORTRAIT(1080, 1920, "Portrait 1080×1920"),
    LANDSCAPE(1920, 1080, "Landscape 1920×1080"),
}

val DATE_PATTERNS = listOf(
    "d.M.yyyy",
    "dd.MM.yyyy",
    "yyyy-MM-dd",
    "d MMM yyyy",
    "d MMMM yyyy",
    "EEE d MMM",
    "d MMM",
)

data class OutputSettings(
    val showDate: Boolean = true,
    val datePattern: String = DATE_PATTERNS.first(),
    val corner: Corner = Corner.BOTTOM_RIGHT,
    val orientation: Orientation = Orientation.PORTRAIT,
    val keepAudio: Boolean = true,
)

data class YearData(
    val selections: Map<LocalDate, Selection> = emptyMap(),
    /** Videos added through the photo picker / other apps, per day. */
    val picked: Map<LocalDate, List<VideoRef>> = emptyMap(),
)

data class PersistedState(
    val year: Int,
    val settings: OutputSettings,
    val years: Map<Int, YearData>,
)
