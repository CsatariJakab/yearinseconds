package fi.jakab.yearinseconds.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fi.jakab.yearinseconds.data.CropRect
import fi.jakab.yearinseconds.data.MediaRepository
import fi.jakab.yearinseconds.data.OutputSettings
import fi.jakab.yearinseconds.data.PersistedState
import fi.jakab.yearinseconds.data.ReminderSettings
import fi.jakab.yearinseconds.reminder.Reminders
import fi.jakab.yearinseconds.data.Selection
import fi.jakab.yearinseconds.data.Source
import fi.jakab.yearinseconds.data.Store
import fi.jakab.yearinseconds.data.VideoRef
import fi.jakab.yearinseconds.data.YearData
import fi.jakab.yearinseconds.data.buildTimeline
import fi.jakab.yearinseconds.export.ClipCutter
import fi.jakab.yearinseconds.export.ExportItem
import fi.jakab.yearinseconds.export.ExportSource
import fi.jakab.yearinseconds.export.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

sealed interface ExportState {
    data object Idle : ExportState
    /** [progress] is 0-100, or null while checking files / saving / unknown. */
    data class Running(val progress: Int?) : ExportState
    data class Done(val uri: Uri) : ExportState
    data class Failed(val error: String) : ExportState
}

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val store = Store(app)
    val media = MediaRepository(app)
    private val exporter = Exporter(app)
    private val cutter = ClipCutter(app)
    private val cutLock = Mutex()
    private var restoreJob: Job? = null

    var year by mutableIntStateOf(LocalDate.now().year)
        private set
    var settings by mutableStateOf(OutputSettings())
        private set
    var reminder by mutableStateOf(ReminderSettings())
        private set
    private var years by mutableStateOf<Map<Int, YearData>>(emptyMap())

    /** Every video on the phone (all years), by recording day. */
    var deviceVideos by mutableStateOf<Map<LocalDate, List<VideoRef>>>(emptyMap())
        private set
    var hasMediaAccess by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set

    var exportState by mutableStateOf<ExportState>(ExportState.Idle)
        private set

    /** Days whose second is being cut into app storage right now / failed to cut. */
    var cutting by mutableStateOf<Set<LocalDate>>(emptySet())
        private set
    var cutFailed by mutableStateOf<Set<LocalDate>>(emptySet())
        private set

    /** The year the calendar last auto-scrolled for (it jumps to the current month once per year shown). */
    var calendarJumpedYear: Int? = null

    /** One-shot message for a snackbar. */
    var message by mutableStateOf<String?>(null)

    val yearData: YearData get() = years[year] ?: YearData()
    val selections: Map<LocalDate, Selection> get() = yearData.selections

    init {
        viewModelScope.launch {
            store.load()?.let {
                year = it.year
                settings = it.settings
                years = it.years
                reminder = it.reminder
            }
            loaded = true
            // Alarms don't survive a force-stop; re-sync on every start.
            Reminders.schedule(getApplication(), reminder)
            refreshAccess()
            // Store every saved day that has no stored second yet (all years, e.g. saved by
            // an older version), the open year first.
            ensureClips(year)
            years.keys.filter { it != year }.sorted().forEach { ensureClips(it) }
        }
    }

    /**
     * Videos offered on a day's screen: its saved selection, videos added with the photo picker
     * for that day, then the phone's videos recorded that day.
     */
    fun candidates(date: LocalDate): List<VideoRef> {
        val list = yearData.picked[date].orEmpty() + deviceVideos[date].orEmpty()
        val sel = selections[date]
        val withSelection = if (sel != null && list.none { it.uri == sel.uri }) {
            listOf(VideoRef(sel.uri, sel.name, null, sel.durationMs, Source.PICKED)) + list
        } else list
        return withSelection.distinctBy { it.uri }
    }

    fun refreshAccess() {
        hasMediaAccess = media.hasMediaAccess()
        reloadDeviceVideos()
    }

    private fun reloadDeviceVideos() {
        viewModelScope.launch { deviceVideos = media.queryDeviceVideos() }
    }

    /** Turns the daily reminder on/off or changes its time; also records that the user was asked. */
    fun updateReminder(r: ReminderSettings) {
        reminder = r
        persist()
        Reminders.schedule(getApplication(), r)
    }

    /** Shows [target]'s project (e.g. when opening a day from the reminder). */
    fun showYear(target: Int) {
        if (target != year) changeYear(target - year)
    }

    /** Each year is its own project; switching keeps everything of the other years. */
    fun changeYear(delta: Int) {
        year += delta
        persist()
        ensureClips(year)
    }

    /** Days of the current year whose saved selection uses [uri]. */
    fun daysUsing(uri: String): List<LocalDate> =
        selections.filterValues { it.uri == uri }.keys.sorted()

    fun updateSettings(s: OutputSettings) {
        val lengthChanged = s.defaultLengthMs != settings.defaultLengthMs
        settings = s
        persist()
        // Days using the default length need their stored clip re-made. Wait until typing stops.
        if (lengthChanged) {
            restoreJob?.cancel()
            restoreJob = viewModelScope.launch {
                delay(1500)
                ensureClips(year)
                years.keys.filter { it != year }.sorted().forEach { ensureClips(it) }
            }
        }
    }

    /**
     * Stores the day's choices (only the day editor's Save calls this), then stores the moment
     * into app storage in the background. With another video, the old clip goes right away;
     * otherwise it is kept (and used offline) until the new one is ready.
     */
    fun saveDay(
        date: LocalDate,
        uri: String,
        name: String,
        startMs: Long,
        durationMs: Long,
        lengthMs: Long?,
        volume: Float,
        crop: CropRect?,
    ) {
        val old = selections[date]
        val sameVideo = old != null && old.uri == uri
        if (!sameVideo) old?.deleteStoredFiles()
        val selection = Selection(
            uri = uri,
            name = name,
            startMs = startMs,
            durationMs = durationMs,
            clipPath = if (sameVideo) old?.clipPath else null,
            thumbPath = if (sameVideo) old?.thumbPath else null,
            lengthMs = lengthMs,
            volume = volume,
            crop = crop?.takeUnless { it.isFull },
            clipSpec = if (sameVideo) old?.storedSpec() else null,
        )
        mutateYear { data -> data.copy(selections = data.selections + (date to selection)) }
        cutFailed = cutFailed - date
        scheduleCut(year, date)
    }

    fun retryCut(date: LocalDate) {
        cutFailed = cutFailed - date
        scheduleCut(year, date)
    }

    /** A video picked with the photo picker on a day's screen: offered for that day only. */
    fun addPickedToDay(date: LocalDate, uri: Uri, onAdded: (VideoRef) -> Unit) {
        val targetYear = year
        viewModelScope.launch {
            val ref = try {
                media.importPicked(uri)
            } catch (e: Exception) {
                message = "Couldn't open that video: ${e.message ?: e}"
                return@launch
            }
            val data = years[targetYear] ?: YearData()
            val existing = data.picked[date].orEmpty()
            if (existing.none { it.uri == ref.uri }) {
                years = years + (targetYear to data.copy(picked = data.picked + (date to existing + ref)))
                persist()
            }
            onAdded(ref)
        }
    }

    /**
     * Deletes everything saved for [projectYear]: chosen seconds, cut clips, picked-video grants.
     * The original videos are not touched.
     */
    fun deleteProject(projectYear: Int) {
        val data = years[projectYear] ?: return
        data.picked.values.flatten().forEach { media.releaseImported(it.uri) }
        data.selections.values.forEach { it.deleteStoredFiles() }
        clipsDir(projectYear).deleteRecursively()
        years = years - projectYear
        cutFailed = emptySet()
        persist()
    }

    fun projectDayCount(projectYear: Int): Int = years[projectYear]?.selections?.size ?: 0

    /** Queues every saved day of [forYear] whose clip is missing, out of date, or has no thumbnail. */
    private fun ensureClips(forYear: Int) {
        val defaultLength = settings.defaultLengthMs
        years[forYear]?.selections?.forEach { (date, sel) ->
            if (!sel.clipIsCurrent(defaultLength) || sel.existingThumb() == null) scheduleCut(forYear, date)
        }
    }

    /** Cuts are queued and run one at a time on the main thread (Transformer requirement). */
    private fun scheduleCut(forYear: Int, date: LocalDate) {
        viewModelScope.launch {
            cutLock.withLock {
                val sel = years[forYear]?.selections?.get(date) ?: return@withLock
                val defaultLength = settings.defaultLengthMs
                val spec = sel.spec(defaultLength)
                val existing = sel.existingClip()
                if (existing != null && sel.clipIsCurrent(defaultLength)) {
                    // Clip is up to date; only the thumbnail may be missing.
                    if (sel.existingThumb() == null) {
                        val thumb = cutter.makeThumbnail(existing) ?: return@withLock
                        val data = years[forYear] ?: return@withLock
                        val now = data.selections[date] ?: return@withLock
                        if (now.clipPath == sel.clipPath) {
                            years = years + (forYear to data.copy(selections = data.selections + (date to now.copy(
                                thumbPath = thumb.absolutePath,
                                clipSpec = now.storedSpec(),
                            ))))
                            persist()
                        }
                    }
                    return@withLock
                }
                cutting = cutting + date
                val out = File(clipsDir(forYear), "${date}_${System.currentTimeMillis()}.mp4")
                val length = sel.effectiveLengthMs(defaultLength)
                val result = runCatching {
                    cutter.cut(Uri.parse(sel.uri), sel.clampedStartMs(length), length, sel.crop, sel.volume, out)
                }
                cutting = cutting - date
                val data = years[forYear]
                val latest = data?.selections?.get(date)
                if (result.isSuccess && data != null && latest != null && latest.spec(settings.defaultLengthMs) == spec) {
                    val thumb = cutter.makeThumbnail(out)
                    // The new clip replaces the old one.
                    if (latest.clipPath != out.absolutePath) latest.deleteStoredFiles()
                    years = years + (forYear to data.copy(selections = data.selections + (date to latest.copy(
                        clipPath = out.absolutePath,
                        thumbPath = thumb?.absolutePath,
                        clipSpec = spec,
                    ))))
                    persist()
                } else {
                    out.delete()
                    if (result.isFailure && forYear == year) cutFailed = cutFailed + date
                    // Choices changed while cutting: cut again for the new ones.
                    if (result.isSuccess && latest != null) scheduleCut(forYear, date)
                }
            }
        }
    }

    private fun Selection.deleteStoredFiles() {
        clipPath?.let { File(it).delete() }
        thumbPath?.let { File(it).delete() }
    }

    private fun clipsDir(forYear: Int) = File(getApplication<Application>().filesDir, "clips/$forYear")

    /** Called when a player learns the real duration of the selected video. */
    fun updateDuration(date: LocalDate, uri: String, durationMs: Long) {
        val sel = selections[date] ?: return
        if (sel.uri != uri || sel.durationMs == durationMs || durationMs <= 0) return
        mutateYear { data -> data.copy(selections = data.selections + (date to sel.copy(durationMs = durationMs))) }
    }

    fun clear(date: LocalDate) {
        selections[date]?.deleteStoredFiles()
        cutFailed = cutFailed - date
        mutateYear { data -> data.copy(selections = data.selections - date) }
    }

    fun removePicked(date: LocalDate, uri: String) {
        mutateYear { data ->
            val remaining = data.picked[date].orEmpty().filterNot { it.uri == uri }
            val picked = if (remaining.isEmpty()) data.picked - date else data.picked + (date to remaining)
            val selections = if (data.selections[date]?.uri == uri) data.selections - date else data.selections
            data.copy(picked = picked, selections = selections)
        }
        media.releaseImported(uri)
    }

    fun startExport() {
        if (exportState is ExportState.Running) return
        val exportYear = year
        val timeline = buildTimeline(exportYear, selections)
        if (timeline.isEmpty()) return
        val exportSettings = settings
        exportState = ExportState.Running(null)

        viewModelScope.launch {
            // Per day: the stored clip if it matches the current choices, else the original
            // (cut/crop/volume applied during export), else an older stored clip if that's all there is.
            val defaultLength = exportSettings.defaultLengthMs
            val resolved = withContext(Dispatchers.IO) {
                timeline.map { e ->
                    val sel = e.selection
                    val clip = sel.existingClip()
                    e.date to when {
                        clip != null && sel.clipIsCurrent(defaultLength) -> ExportSource.Clip(clip)
                        media.canOpen(sel.uri) -> ExportSource.Original(sel)
                        clip != null -> ExportSource.Clip(clip)
                        else -> null
                    }
                }
            }
            val unreadable = resolved.filter { it.second == null }.map { it.first }
            val days = resolved.mapNotNull { (date, src) -> src?.let { ExportItem(date, it) } }
            if (exportState != ExportState.Running(null)) return@launch // cancelled meanwhile
            if (unreadable.isNotEmpty()) {
                exportState = ExportState.Failed(
                    "The video for these days can no longer be opened: " +
                        unreadable.joinToString() + ". Pick another video for them or leave them empty."
                )
                return@launch
            }

            val output = File(getApplication<Application>().cacheDir, "export.mp4")
            val name = "YearInSeconds_${exportYear}_" +
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".mp4"
            try {
                exporter.start(days, exportSettings, output) { result ->
                    result.onSuccess { file ->
                        viewModelScope.launch {
                            exportState = try {
                                ExportState.Done(media.publishToGallery(file, name))
                            } catch (e: Exception) {
                                ExportState.Failed("Saving to the gallery failed: ${e.message ?: e}")
                            }
                        }
                    }.onFailure { e ->
                        exportState = ExportState.Failed(describe(e))
                    }
                }
            } catch (e: Exception) {
                exportState = ExportState.Failed(describe(e))
                return@launch
            }
            while (exporter.isRunning) {
                exportState = ExportState.Running(exporter.progress())
                delay(500)
            }
        }
    }

    fun cancelExport() {
        exporter.cancel()
        exportState = ExportState.Idle
    }

    fun resetExport() {
        if (exportState !is ExportState.Running) exportState = ExportState.Idle
    }

    override fun onCleared() {
        exporter.cancel()
    }

    private fun describe(e: Throwable): String {
        val cause = e.cause?.message?.let { " ($it)" } ?: ""
        return (e.message ?: e.toString()) + cause
    }

    private fun mutateYear(block: (YearData) -> YearData) {
        years = years + (year to block(yearData))
        persist()
    }

    private fun persist() {
        if (!loaded) return
        val snapshot = PersistedState(year, settings, years, reminder)
        viewModelScope.launch { store.save(snapshot) }
    }
}
