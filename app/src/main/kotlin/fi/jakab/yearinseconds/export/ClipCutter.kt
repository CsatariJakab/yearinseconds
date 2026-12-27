package fi.jakab.yearinseconds.export

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import fi.jakab.yearinseconds.data.CropRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Cuts a day's moment out of a video into its own small MP4 (H.264/AAC, HDR tone-mapped to SDR),
 * with the day's crop and volume applied, so preview and export can use it as it is.
 * Keeps the original resolution but caps the bitrate (about 1-2 MB per second).
 * Must be called from the main thread (Transformer requirement).
 */
@OptIn(UnstableApi::class)
class ClipCutter(private val context: Context) {

    suspend fun cut(source: Uri, startMs: Long, lengthMs: Long, crop: CropRect?, volume: Float, output: File) {
        output.parentFile?.mkdirs()
        output.delete()

        val item = MediaItem.Builder()
            .setUri(source)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(startMs + lengthMs)
                    .build()
            )
            .build()
        val edited = EditedMediaItem.Builder(item)
            .setEffects(Effects(listOfNotNull(volumeProcessor(volume)), listOfNotNull<Effect>(cropEffect(crop))))
            .build()
        val composition = Composition.Builder(EditedMediaItemSequence(listOf(edited)))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
        val encoders = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder().setBitrate(VIDEO_BITRATE).build()
            )
            .build()

        suspendCancellableCoroutine<Unit> { cont ->
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoders)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException,
                    ) {
                        output.delete()
                        if (cont.isActive) cont.resumeWithException(exportException)
                    }
                })
                .build()
            cont.invokeOnCancellation {
                Handler(Looper.getMainLooper()).post {
                    transformer.cancel()
                    output.delete()
                }
            }
            transformer.start(composition, output.absolutePath)
        }
    }

    /** Writes a small JPEG of the clip's first frame next to it; returns the file, or null on failure. */
    suspend fun makeThumbnail(clip: File): File? = withContext(Dispatchers.IO) {
        val out = File(clip.path.removeSuffix(".mp4") + ".jpg")
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(clip.path)
            val frame = retriever.getScaledFrameAtTime(
                0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB_SIZE, THUMB_SIZE,
            ) ?: return@withContext null
            out.outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            frame.recycle()
            out
        } catch (_: Exception) {
            out.delete()
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private companion object {
        const val THUMB_SIZE = 320
        const val VIDEO_BITRATE = 10_000_000
    }
}
