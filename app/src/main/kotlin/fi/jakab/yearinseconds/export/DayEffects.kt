package fi.jakab.yearinseconds.export

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
import fi.jakab.yearinseconds.data.CropRect

/** A day's crop as a Media3 effect, or null for the whole frame. */
@OptIn(UnstableApi::class)
fun cropEffect(crop: CropRect?): Crop? {
    if (crop == null || crop.isFull) return null
    // CropRect is 0..1 from the top-left; Crop takes normalised device coordinates (-1..1, y up).
    return Crop(
        /* left = */ crop.left * 2f - 1f,
        /* right = */ crop.right * 2f - 1f,
        /* bottom = */ 1f - crop.bottom * 2f,
        /* top = */ 1f - crop.top * 2f,
    )
}

/** A day's volume change as an audio processor, or null for the original volume. */
@OptIn(UnstableApi::class)
fun volumeProcessor(volume: Float): AudioProcessor? {
    if (volume == 1f) return null
    return ChannelMixingAudioProcessor().apply {
        // Same channel layout in and out, every channel scaled. Cover mono to 7.1.
        for (channels in 1..8) {
            putChannelMixingMatrix(ChannelMixingMatrix.create(channels, channels).scaleBy(volume))
        }
    }
}
