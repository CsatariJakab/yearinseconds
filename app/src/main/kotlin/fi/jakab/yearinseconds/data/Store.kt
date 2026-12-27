package fi.jakab.yearinseconds.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Persists everything the user chose to a single JSON file in app-private storage
 * (`files/state.json`), keeping the previous version as `state.json.bak`.
 * A file that can't be read is never overwritten: it is copied aside first.
 */
class Store(context: Context) {
    private val dir = context.filesDir
    private val file = File(dir, "state.json")
    private val backup = File(dir, "state.json.bak")
    private val tmp = File(dir, "state.json.tmp")
    private val lock = Mutex()

    suspend fun load(): PersistedState? = lock.withLock {
        withContext(Dispatchers.IO) {
            for (source in listOf(file, backup)) {
                if (!source.exists()) continue
                try {
                    return@withContext StateJson.decode(source.readText())
                } catch (_: Exception) {
                    runCatching { source.copyTo(File(dir, "${source.name}.unreadable-${System.currentTimeMillis()}")) }
                }
            }
            null
        }
    }

    /**
     * The lock is taken before switching threads: callers launch saves in order on the main
     * thread, and the fair mutex keeps that order, so an older snapshot never overwrites a newer one.
     */
    suspend fun save(state: PersistedState) {
        lock.withLock {
            withContext(Dispatchers.IO) {
                tmp.writeText(StateJson.encode(state))
                if (file.exists()) {
                    backup.delete()
                    file.renameTo(backup)
                }
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }
}

/**
 * The save format. COMPATIBILITY RULES (every older save must keep loading):
 * - Only add fields, always optional, with a default that means "not there yet".
 * - Never rename or remove a field, never change what a value means; if that is ever
 *   unavoidable, bump [VERSION] and convert older versions in [decode].
 * - One unreadable entry is skipped instead of failing the whole file.
 *
 * Version 1 (app 0.1–0.5):
 * - 0.4 added the optional selection fields clipPath and thumbPath; selections without them get
 *   their clip cut on the next start.
 * - 0.5 added selection fields lengthMs, volume, crop, clipSpec and setting defaultLengthMs.
 * - 0.6 added the optional "reminder" object (missing = off and not asked yet, so the prompt
 *   appears once).
 *   Missing = 1 s default, original volume, whole frame; a 0.4 clip without clipSpec counts as
 *   made with exactly those, so it is kept as it is.
 */
internal object StateJson {

    const val VERSION = 1

    fun encode(s: PersistedState): String {
        val root = JSONObject()
        root.put("version", VERSION)
        root.put("year", s.year)
        root.put("settings", JSONObject().apply {
            put("showDate", s.settings.showDate)
            put("datePattern", s.settings.datePattern)
            put("corner", s.settings.corner.name)
            put("orientation", s.settings.orientation.name)
            put("keepAudio", s.settings.keepAudio)
            put("defaultLengthMs", s.settings.defaultLengthMs)
        })
        val years = JSONObject()
        for ((year, data) in s.years) {
            val selections = JSONObject()
            for ((date, sel) in data.selections) {
                selections.put(date.toString(), JSONObject().apply {
                    put("uri", sel.uri)
                    put("name", sel.name)
                    put("startMs", sel.startMs)
                    put("durationMs", sel.durationMs)
                    if (sel.clipPath != null) put("clipPath", sel.clipPath)
                    if (sel.thumbPath != null) put("thumbPath", sel.thumbPath)
                    if (sel.lengthMs != null) put("lengthMs", sel.lengthMs)
                    if (sel.volume != 1f) put("volume", sel.volume.toDouble())
                    sel.crop?.let { c ->
                        put("crop", JSONObject().apply {
                            put("left", c.left.toDouble())
                            put("top", c.top.toDouble())
                            put("right", c.right.toDouble())
                            put("bottom", c.bottom.toDouble())
                        })
                    }
                    if (sel.clipSpec != null) put("clipSpec", sel.clipSpec)
                })
            }
            val picked = JSONObject()
            for ((date, list) in data.picked) {
                val arr = JSONArray()
                list.forEach { arr.put(videoToJson(it)) }
                picked.put(date.toString(), arr)
            }
            years.put(year.toString(), JSONObject().apply {
                put("selections", selections)
                put("picked", picked)
            })
        }
        root.put("years", years)
        root.put("reminder", JSONObject().apply {
            put("enabled", s.reminder.enabled)
            put("minutesOfDay", s.reminder.minutesOfDay)
            put("asked", s.reminder.asked)
        })
        return root.toString()
    }

    fun decode(text: String): PersistedState {
        val root = JSONObject(text)
        val defaults = OutputSettings()
        val s = root.optJSONObject("settings")
        val settings = if (s == null) defaults else OutputSettings(
            showDate = s.optBoolean("showDate", defaults.showDate),
            datePattern = s.optString("datePattern", defaults.datePattern),
            corner = enumOr(s.optString("corner"), defaults.corner),
            orientation = enumOr(s.optString("orientation"), defaults.orientation),
            keepAudio = s.optBoolean("keepAudio", defaults.keepAudio),
            defaultLengthMs = s.optLong("defaultLengthMs", defaults.defaultLengthMs)
                .coerceIn(MIN_LENGTH_MS, MAX_LENGTH_MS),
        )
        val years = HashMap<Int, YearData>()
        val yearsJson = root.optJSONObject("years") ?: JSONObject()
        for (yearKey in yearsJson.keys()) {
            val year = yearKey.toIntOrNull() ?: continue
            val y = yearsJson.optJSONObject(yearKey) ?: continue

            val selections = HashMap<LocalDate, Selection>()
            val selJson = y.optJSONObject("selections") ?: JSONObject()
            for (dateKey in selJson.keys()) {
                val date = parseDate(dateKey) ?: continue
                selections[date] = runCatching {
                    val o = selJson.getJSONObject(dateKey)
                    Selection(
                        uri = o.getString("uri"),
                        name = o.optString("name", "video"),
                        startMs = o.optLong("startMs", 0L),
                        durationMs = o.optLong("durationMs", 0L),
                        clipPath = if (o.has("clipPath")) o.getString("clipPath") else null,
                        thumbPath = if (o.has("thumbPath")) o.getString("thumbPath") else null,
                        lengthMs = if (o.has("lengthMs")) o.getLong("lengthMs").coerceIn(MIN_LENGTH_MS, MAX_LENGTH_MS) else null,
                        volume = o.optDouble("volume", 1.0).toFloat().coerceIn(0f, MAX_VOLUME),
                        crop = o.optJSONObject("crop")?.let { cropFromJson(it) },
                        clipSpec = if (o.has("clipSpec")) o.getString("clipSpec") else null,
                    )
                }.getOrNull() ?: continue
            }

            val picked = HashMap<LocalDate, List<VideoRef>>()
            val pickedJson = y.optJSONObject("picked") ?: JSONObject()
            for (dateKey in pickedJson.keys()) {
                val date = parseDate(dateKey) ?: continue
                val arr = pickedJson.optJSONArray(dateKey) ?: continue
                picked[date] = (0 until arr.length()).mapNotNull { i ->
                    runCatching { videoFromJson(arr.getJSONObject(i)) }.getOrNull()
                }
            }
            years[year] = YearData(selections, picked)
        }
        val r = root.optJSONObject("reminder")
        val reminderDefaults = ReminderSettings()
        val reminder = if (r == null) reminderDefaults else ReminderSettings(
            enabled = r.optBoolean("enabled", reminderDefaults.enabled),
            minutesOfDay = r.optInt("minutesOfDay", reminderDefaults.minutesOfDay).coerceIn(0, 24 * 60 - 1),
            asked = r.optBoolean("asked", reminderDefaults.asked),
        )
        return PersistedState(
            year = root.optInt("year", LocalDate.now().year),
            settings = settings,
            years = years,
            reminder = reminder,
        )
    }

    private fun videoToJson(v: VideoRef) = JSONObject().apply {
        put("uri", v.uri)
        put("name", v.name)
        if (v.takenAtMs != null) put("takenAtMs", v.takenAtMs)
        put("durationMs", v.durationMs)
        put("source", v.source.name)
    }

    private fun videoFromJson(o: JSONObject) = VideoRef(
        uri = o.getString("uri"),
        name = o.optString("name", "video"),
        takenAtMs = if (o.has("takenAtMs")) o.getLong("takenAtMs") else null,
        durationMs = o.optLong("durationMs", 0L),
        source = enumOr(o.optString("source"), Source.PICKED),
    )

    /** An invalid crop is dropped (whole frame) rather than failing the day. */
    private fun cropFromJson(o: JSONObject): CropRect? = runCatching {
        val c = CropRect(
            o.getDouble("left").toFloat(), o.getDouble("top").toFloat(),
            o.getDouble("right").toFloat(), o.getDouble("bottom").toFloat(),
        )
        c.takeIf { it.left >= 0f && it.top >= 0f && it.right <= 1f && it.bottom <= 1f && it.width > 0f && it.height > 0f }
    }.getOrNull()

    private fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s) }.getOrNull()

    private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: fallback
}
