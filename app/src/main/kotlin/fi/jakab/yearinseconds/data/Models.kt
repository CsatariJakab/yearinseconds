package fi.jakab.yearinseconds.data

import java.io.File
import java.time.LocalDate
import java.util.Locale
import kotlin.math.min

/** Default length of the clip taken from each day (until changed in settings). */
const val CLIP_MS = 1000L

/** Allowed range for a day's length (default or per day). */
const val MIN_LENGTH_MS = 100L
const val MAX_LENGTH_MS = 60_000L

/** Per-day volume range: 0 = silent, 1 = original, 3 = +200 %. */
const val MAX_VOLUME = 3f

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

/**
 * Part of the frame to keep, in the upright picture's coordinates: 0..1, origin top-left.
 */
data class CropRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top
    val isFull get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f

    fun key(): String = String.format(Locale.US, "%.4f,%.4f,%.4f,%.4f", left, top, right, bottom)

    companion object {
        val FULL = CropRect(0f, 0f, 1f, 1f)
    }
}

/** The chosen moment for a day. */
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
    /** This day's own length; null = the default length from settings. */
    val lengthMs: Long? = null,
    /** 1 = original volume. */
    val volume: Float = 1f,
    /** Null = whole frame. */
    val crop: CropRect? = null,
    /** What the stored clip was made from (see [spec]); null for clips stored by 0.4. */
    val clipSpec: String? = null,
) {
    /** The day's length: its own or the default, but never longer than the video. */
    fun effectiveLengthMs(defaultLengthMs: Long): Long {
        val wanted = lengthMs ?: defaultLengthMs
        return if (durationMs > 0) min(wanted, durationMs) else wanted
    }

    /** Start position that still leaves [lengthMs] before the end of the video. */
    fun clampedStartMs(lengthMs: Long = CLIP_MS): Long = when {
        durationMs <= 0 -> startMs.coerceAtLeast(0) // duration unknown: trust the stored start
        durationMs <= lengthMs -> 0L
        else -> startMs.coerceIn(0, durationMs - lengthMs)
    }

    /** Everything the stored clip depends on. A different spec means the clip must be re-stored. */
    fun spec(defaultLengthMs: Long): String {
        val length = effectiveLengthMs(defaultLengthMs)
        return specOf(uri, clampedStartMs(length), length, crop, volume)
    }

    /** The spec the stored clip was made with. 0.4 clips have none: 1 s, whole frame, original volume. */
    fun storedSpec(): String? =
        clipSpec ?: clipPath?.let { specOf(uri, clampedStartMs(CLIP_MS), CLIP_MS, null, 1f) }

    /** True if the stored clip exists and matches the current choices. */
    fun clipIsCurrent(defaultLengthMs: Long): Boolean =
        existingClip() != null && storedSpec() == spec(defaultLengthMs)

    /** The cut clip, if it exists on disk. */
    fun existingClip(): File? = clipPath?.let { File(it) }?.takeIf { it.exists() }

    fun existingThumb(): File? = thumbPath?.let { File(it) }?.takeIf { it.exists() }

    private companion object {
        fun specOf(uri: String, startMs: Long, lengthMs: Long, crop: CropRect?, volume: Float): String =
            listOf(
                uri,
                startMs.toString(),
                lengthMs.toString(),
                crop?.takeUnless { it.isFull }?.key() ?: "-",
                String.format(Locale.US, "%.2f", volume),
            ).joinToString("|")
    }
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
    /** Length used for days without their own length. */
    val defaultLengthMs: Long = CLIP_MS,
)

data class YearData(
    val selections: Map<LocalDate, Selection> = emptyMap(),
    /** Videos added through the photo picker / other apps, per day. */
    val picked: Map<LocalDate, List<VideoRef>> = emptyMap(),
)

/** Daily "add today's video" notification. */
data class ReminderSettings(
    val enabled: Boolean = false,
    /** Local time of day, in minutes after midnight. */
    val minutesOfDay: Int = 20 * 60,
    /** Whether the user has been asked once (the prompt shown after installing or updating). */
    val asked: Boolean = false,
)

data class PersistedState(
    val year: Int,
    val settings: OutputSettings,
    val years: Map<Int, YearData>,
    val reminder: ReminderSettings = ReminderSettings(),
)
