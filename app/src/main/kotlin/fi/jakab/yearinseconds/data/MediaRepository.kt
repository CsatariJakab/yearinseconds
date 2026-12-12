package fi.jakab.yearinseconds.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.BaseColumns
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Everything that touches the phone's media: scanning, saving the result. */
class MediaRepository(private val context: Context) {

    private val resolver = context.contentResolver

    val requiredPermissions: Array<String>
        get() = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    /** True if we can see at least some videos (full or Android 14 partial access). */
    fun hasMediaAccess(): Boolean = requiredPermissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /** All videos on the phone, grouped by the local calendar day they were recorded. */
    suspend fun queryDeviceVideos(): Map<LocalDate, List<VideoRef>> = withContext(Dispatchers.IO) {
        if (!hasMediaAccess()) return@withContext emptyMap()
        val zone = ZoneId.systemDefault()
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            BaseColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.DURATION,
        )
        val result = HashMap<LocalDate, MutableList<VideoRef>>()
        runCatching {
            resolver.query(collection, projection, null, null, null)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(BaseColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val takenCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val modCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                val durCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
                while (c.moveToNext()) {
                    val taken = if (c.isNull(takenCol)) 0L else c.getLong(takenCol)
                    // DATE_TAKEN is millis; DATE_MODIFIED is seconds.
                    val ms = if (taken > 0) taken else c.getLong(modCol) * 1000L
                    if (ms <= 0) continue
                    val date = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
                    val uri = ContentUris.withAppendedId(collection, c.getLong(idCol))
                    result.getOrPut(date) { mutableListOf() } += VideoRef(
                        uri = uri.toString(),
                        name = c.getString(nameCol) ?: "video",
                        takenAtMs = ms,
                        durationMs = if (c.isNull(durCol)) 0L else c.getLong(durCol),
                        source = Source.DEVICE,
                    )
                }
            }
        }
        result.mapValues { (_, list) -> list.sortedBy { it.takenAtMs } }
    }

    /** Videos added by earlier versions through the photo picker: drop the copy or URI grant. */
    fun releaseImported(uri: String) {
        val parsed = Uri.parse(uri)
        if (parsed.scheme == "file") {
            val f = File(parsed.path ?: return)
            if (f.parentFile?.name == IMPORT_DIR) f.delete()
        } else {
            runCatching {
                resolver.releasePersistableUriPermission(parsed, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    /** True if the file behind [uri] can still be opened. */
    fun canOpen(uri: String): Boolean = runCatching {
        resolver.openFileDescriptor(Uri.parse(uri), "r")?.use { true } ?: false
    }.getOrDefault(false)

    /** Copies a finished export into Movies/YearInSeconds so it shows up in the gallery. */
    suspend fun publishToGallery(file: File, displayName: String): Uri = withContext(Dispatchers.IO) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/YearInSeconds")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val target = resolver.insert(collection, values)
            ?: throw IllegalStateException("Could not create the video in the gallery")
        try {
            val out = resolver.openOutputStream(target)
                ?: throw IllegalStateException("Could not write the video to the gallery")
            out.use { o -> file.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(target, values, null, null)
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            throw e
        }
        file.delete()
        target
    }

    companion object {
        /** Where versions before 0.3 copied picked videos. */
        private const val IMPORT_DIR = "imported"
    }
}
