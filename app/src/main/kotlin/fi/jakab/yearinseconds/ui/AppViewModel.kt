package fi.jakab.yearinseconds.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import fi.jakab.yearinseconds.data.MediaRepository
import fi.jakab.yearinseconds.data.OutputSettings
import fi.jakab.yearinseconds.data.PersistedState
import fi.jakab.yearinseconds.data.Selection
import fi.jakab.yearinseconds.data.Source
import fi.jakab.yearinseconds.data.Store
import fi.jakab.yearinseconds.data.VideoRef
import fi.jakab.yearinseconds.data.YearData
import fi.jakab.yearinseconds.data.buildTimeline
import fi.jakab.yearinseconds.export.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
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

    var year by mutableIntStateOf(LocalDate.now().year)
        private set
    var settings by mutableStateOf(OutputSettings())
        private set
    private var years by mutableStateOf<Map<Int, YearData>>(emptyMap())

    var deviceVideos by mutableStateOf<Map<LocalDate, List<VideoRef>>>(emptyMap())
        private set
    var hasMediaAccess by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set

    var exportState by mutableStateOf<ExportState>(ExportState.Idle)
        private set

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
            }
            loaded = true
            refreshAccess()
        }
    }

    /** Videos usable for [date]: the current selection, picked ones, then ones found on the phone. */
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
        val y = year
        viewModelScope.launch {
            val found = media.queryDeviceVideos(y)
            if (y == year) deviceVideos = found
        }
    }

    fun changeYear(delta: Int) {
        year += delta
        deviceVideos = emptyMap()
        reloadDeviceVideos()
        persist()
    }

    fun updateSettings(s: OutputSettings) {
        settings = s
        persist()
    }

    /** Stores the day's chosen video and second. Only the day editor's Save calls this. */
    fun saveDay(date: LocalDate, uri: String, name: String, startMs: Long, durationMs: Long) {
        mutateYear { data ->
            data.copy(selections = data.selections + (date to Selection(uri, name, startMs, durationMs)))
        }
    }

    /** Called when a player learns the real duration of the selected video. */
    fun updateDuration(date: LocalDate, uri: String, durationMs: Long) {
        val sel = selections[date] ?: return
        if (sel.uri != uri || sel.durationMs == durationMs || durationMs <= 0) return
        mutateYear { data -> data.copy(selections = data.selections + (date to sel.copy(durationMs = durationMs))) }
    }

    fun clear(date: LocalDate) {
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

    /**
     * Adds videos from the photo picker or another app.
     * With [forDate] they all go to that day and nothing is selected (the day editor shows the
     * first one as an unsaved choice via [onAdded]). Without it, each goes to the day it was
     * recorded, and days without a selection get it selected from 0 s.
     */
    fun addPicked(forDate: LocalDate?, uris: List<Uri>, onAdded: (List<VideoRef>) -> Unit = {}) {
        if (uris.isEmpty()) return
        val targetYear = year
        viewModelScope.launch {
            busy = true
            var added = 0
            var autoSelected = 0
            var noDate = 0
            var otherYear = 0
            var failed = 0
            val addedRefs = mutableListOf<VideoRef>()
            val zone = ZoneId.systemDefault()
            for (uri in uris) {
                val ref = try {
                    media.importPicked(uri)
                } catch (_: Exception) {
                    failed++
                    continue
                }
                val date = forDate ?: ref.takenAtMs?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
                if (date == null) {
                    noDate++
                    media.releaseImported(ref.uri)
                    continue
                }
                if (date.year != targetYear) {
                    otherYear++
                    media.releaseImported(ref.uri)
                    continue
                }
                val day: LocalDate = date
                val data = years[targetYear] ?: YearData()
                val existing = data.picked[day].orEmpty()
                val picked = if (existing.any { it.uri == ref.uri }) existing else existing + ref
                var selections = data.selections
                if (forDate == null && selections[day] == null) {
                    selections = selections + (day to Selection(ref.uri, ref.name, 0L, ref.durationMs))
                    autoSelected++
                }
                years = years + (targetYear to data.copy(picked = data.picked + (day to picked), selections = selections))
                added++
                addedRefs += ref
            }
            persist()
            busy = false
            onAdded(addedRefs)
            if (forDate != null && failed == 0) return@launch
            message = buildString {
                append("Added $added video${if (added == 1) "" else "s"}")
                if (autoSelected > 0 && forDate == null) append(", $autoSelected day${if (autoSelected == 1) "" else "s"} filled from 0 s")
                if (noDate > 0) append(". $noDate had no recording date, add those from the day's screen")
                if (otherYear > 0) append(". $otherYear were not from $targetYear")
                if (failed > 0) append(". $failed could not be opened")
            }
        }
    }

    fun startExport() {
        if (exportState is ExportState.Running) return
        val exportYear = year
        val timeline = buildTimeline(exportYear, selections)
        if (timeline.isEmpty()) return
        val exportSettings = settings
        exportState = ExportState.Running(null)

        viewModelScope.launch {
            val unreadable = withContext(Dispatchers.IO) {
                timeline.filter { e -> e.selection?.let { !media.canOpen(it.uri) } == true }.map { it.date }
            }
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
                exporter.start(timeline, exportSettings, output) { result ->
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
        val snapshot = PersistedState(year, settings, years)
        viewModelScope.launch { store.save(snapshot) }
    }
}
