package fi.jakab.yearinseconds

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import kotlinx.coroutines.Dispatchers

class YearApplication : Application(), ImageLoaderFactory {

    /**
     * Video thumbnails (day screen, phone video browser) each decode a frame with the phone's
     * hardware decoders. Only a few of those exist; running many at once can leave them all
     * stuck and every player in the app black. Decode at most two frames at a time.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .decoderDispatcher(Dispatchers.IO.limitedParallelism(2))
            .build()
}
