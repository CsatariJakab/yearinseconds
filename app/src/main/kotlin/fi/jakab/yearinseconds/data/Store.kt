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

/** Persists everything the user chose to a single JSON file in app-private storage. */
class Store(context: Context) {
    private val file = File(context.filesDir, "state.json")
    private val tmp = File(context.filesDir, "state.json.tmp")
    private val lock = Mutex()

    suspend fun load(): PersistedState? = lock.withLock {
        withContext(Dispatchers.IO) {
            runCatching { if (file.exists()) StateJson.decode(file.readText()) else null }.getOrNull()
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
                if (!tmp.renameTo(file)) {
                    file.delete()
                    tmp.renameTo(file)
                }
            }
        }
    }
}

internal object StateJson {

    fun encode(s: PersistedState): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("year", s.year)
        root.put("settings", JSONObject().apply {
            put("showDate", s.settings.showDate)
            put("datePattern", s.settings.datePattern)
            put("corner", s.settings.corner.name)
            put("orientation", s.settings.orientation.name)
            put("keepAudio", s.settings.keepAudio)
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
        )
        val years = HashMap<Int, YearData>()
        val yearsJson = root.optJSONObject("years") ?: JSONObject()
        for (yearKey in yearsJson.keys()) {
            val year = yearKey.toIntOrNull() ?: continue
            val y = yearsJson.getJSONObject(yearKey)

            val selections = HashMap<LocalDate, Selection>()
            val selJson = y.optJSONObject("selections") ?: JSONObject()
            for (dateKey in selJson.keys()) {
                val date = parseDate(dateKey) ?: continue
                val o = selJson.getJSONObject(dateKey)
                selections[date] = Selection(
                    uri = o.getString("uri"),
                    name = o.optString("name", "video"),
                    startMs = o.optLong("startMs", 0L),
                    durationMs = o.optLong("durationMs", 0L),
                )
            }

            val picked = HashMap<LocalDate, List<VideoRef>>()
            val pickedJson = y.optJSONObject("picked") ?: JSONObject()
            for (dateKey in pickedJson.keys()) {
                val date = parseDate(dateKey) ?: continue
                val arr = pickedJson.getJSONArray(dateKey)
                picked[date] = (0 until arr.length()).map { videoFromJson(arr.getJSONObject(it)) }
            }
            years[year] = YearData(selections, picked)
        }
        return PersistedState(
            year = root.optInt("year", LocalDate.now().year),
            settings = settings,
            years = years,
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

    private fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s) }.getOrNull()

    private inline fun <reified E : Enum<E>> enumOr(name: String?, fallback: E): E =
        enumValues<E>().firstOrNull { it.name == name } ?: fallback
}
