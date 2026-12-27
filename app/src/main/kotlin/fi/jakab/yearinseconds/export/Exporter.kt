package fi.jakab.yearinseconds.export

import android.content.Context
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.AbsoluteSizeSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import androidx.annotation.OptIn
import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextOverlay
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import fi.jakab.yearinseconds.data.Corner
import fi.jakab.yearinseconds.data.DATE_MARGIN_FRACTION
import fi.jakab.yearinseconds.data.DATE_TEXT_FRACTION
import fi.jakab.yearinseconds.data.OutputSettings
import fi.jakab.yearinseconds.data.Selection
import fi.jakab.yearinseconds.data.dateFormatter
import fi.jakab.yearinseconds.data.originalItem
import java.io.File
import java.time.LocalDate
import kotlin.math.min
import kotlin.math.roundToInt

/** Where a day's moment comes from in the export. */
sealed interface ExportSource {
    /** The stored clip: already cut, cropped and volume-adjusted. */
    data class Clip(val file: File) : ExportSource

    /** The original video, when no up-to-date clip is stored: cut, crop and volume applied here. */
    data class Original(val selection: Selection) : ExportSource
}

data class ExportItem(val date: LocalDate, val source: ExportSource)

/**
 * Builds the year video with Media3 Transformer: one sequence of the filled days' moments, each
 * scaled into the output frame and optionally stamped with its date. Must be used from the main thread.
 */
@OptIn(UnstableApi::class)
class Exporter(private val context: Context) {

    private var transformer: Transformer? = null

    val isRunning: Boolean get() = transformer != null

    fun start(
        days: List<ExportItem>,
        settings: OutputSettings,
        output: File,
        onDone: (Result<File>) -> Unit,
    ) {
        check(transformer == null) { "Export already running" }
        output.delete()

        val width = settings.orientation.width
        val height = settings.orientation.height
        val formatter = dateFormatter(settings.datePattern)

        val items = days.map { day ->
            val effects = mutableListOf<Effect>()
            val audio = mutableListOf<androidx.media3.common.audio.AudioProcessor>()
            val mediaItem = when (val src = day.source) {
                is ExportSource.Clip -> MediaItem.fromUri(Uri.fromFile(src.file))
                is ExportSource.Original -> {
                    cropEffect(src.selection.crop)?.let { effects += it }
                    volumeProcessor(src.selection.volume)?.let { audio += it }
                    originalItem(src.selection, settings.defaultLengthMs)
                }
            }
            effects += Presentation.createForWidthAndHeight(width, height, Presentation.LAYOUT_SCALE_TO_FIT)
            if (settings.showDate) {
                val label = dateOverlay(day.date.format(formatter), settings.corner, width, height)
                effects += OverlayEffect(listOf<TextureOverlay>(label))
            }
            EditedMediaItem.Builder(mediaItem)
                .setRemoveAudio(!settings.keepAudio)
                .setEffects(Effects(audio, effects))
                .build()
        }

        val composition = Composition.Builder(EditedMediaItemSequence(items))
            // Phones often record HDR; mixing HDR and SDR clips needs everything in SDR.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            // Some clips (and screen recordings) have no audio track: fill those with silence.
            .experimentalSetForceAudioTrack(settings.keepAudio)
            .build()

        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    transformer = null
                    onDone(Result.success(output))
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    transformer = null
                    output.delete()
                    onDone(Result.failure(exportException))
                }
            })
            .build()
        transformer = t
        t.start(composition, output.absolutePath)
    }

    /** 0-100, or null while Transformer can't tell yet. */
    fun progress(): Int? {
        val t = transformer ?: return null
        val holder = ProgressHolder()
        return if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) holder.progress else null
    }

    fun cancel() {
        transformer?.cancel()
        transformer = null
    }

    private fun dateOverlay(text: String, corner: Corner, width: Int, height: Int): TextOverlay {
        val shorter = min(width, height)
        // Non-breaking spaces pad the background; StaticLayout drops trailing normal spaces from the width.
        val span = SpannableString(" $text ")
        listOf(
            AbsoluteSizeSpan((shorter * DATE_TEXT_FRACTION).roundToInt()),
            ForegroundColorSpan(Color.WHITE),
            BackgroundColorSpan(0x66000000),
        ).forEach { span.setSpan(it, 0, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }

        // Anchors are in normalised device coordinates: x -1 left .. 1 right, y -1 bottom .. 1 top.
        val side = if (corner == Corner.BOTTOM_LEFT) -1f else 1f
        val marginPx = shorter * DATE_MARGIN_FRACTION
        val settings = OverlaySettings.Builder()
            .setOverlayFrameAnchor(side, -1f)
            .setBackgroundFrameAnchor(
                side * (1f - 2f * marginPx / width),
                -(1f - 2f * marginPx / height),
            )
            .build()
        return TextOverlay.createStaticTextOverlay(span, settings)
    }
}
