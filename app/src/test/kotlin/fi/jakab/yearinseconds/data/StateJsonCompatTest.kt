package fi.jakab.yearinseconds.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Saves written by older versions must keep loading. Add a fixture here for every format change. */
class StateJsonCompatTest {

    /** Exactly what 0.2/0.3 wrote: no clipPath/thumbPath; a 0.2 picker URI and a 0.2 copied file. */
    private val v03Save = """
        {"version":1,"year":2026,
         "settings":{"showDate":true,"datePattern":"d.M.yyyy","corner":"BOTTOM_RIGHT","orientation":"PORTRAIT","keepAudio":true},
         "years":{"2026":{
           "selections":{
             "2026-01-03":{"uri":"content://media/picker/0/com.android.providers.media.photopicker/media/1000000123","name":"PXL_1.mp4","startMs":2300,"durationMs":15000},
             "2026-03-14":{"uri":"content://media/external/video/media/42","name":"VID_2.mp4","startMs":0,"durationMs":0},
             "2026-04-01":{"uri":"file:///data/user/0/fi.jakab.yearinseconds/files/imported/abc.mp4","name":"x.mp4","startMs":500,"durationMs":3000}
           },
           "picked":{
             "2026-01-03":[{"uri":"content://media/picker/0/com.android.providers.media.photopicker/media/1000000123","name":"PXL_1.mp4","takenAtMs":1767430000000,"durationMs":15000,"source":"PICKED"}]
           }}}}
    """.trimIndent()

    @Test
    fun loadsVersion03Save() {
        val state = StateJson.decode(v03Save)
        assertEquals(2026, state.year)
        assertEquals(Corner.BOTTOM_RIGHT, state.settings.corner)

        val year = state.years.getValue(2026)
        assertEquals(3, year.selections.size)
        val jan3 = year.selections.getValue(LocalDate.of(2026, 1, 3))
        assertEquals(2300L, jan3.startMs)
        assertNull(jan3.clipPath)
        assertNull(jan3.thumbPath)
        assertEquals(1, year.picked.getValue(LocalDate.of(2026, 1, 3)).size)
    }

    @Test
    fun unknownDurationKeepsStoredStart() {
        val sel = Selection("u", "n", startMs = 4200, durationMs = 0)
        assertEquals(4200L, sel.clampedStartMs())
    }

    @Test
    fun roundTripKeepsNewFields() {
        val state = StateJson.decode(v03Save)
        val date = LocalDate.of(2026, 3, 14)
        val year = state.years.getValue(2026)
        val withClip = state.copy(years = mapOf(2026 to year.copy(
            selections = year.selections + (date to year.selections.getValue(date).copy(clipPath = "/c.mp4", thumbPath = "/c.jpg"))
        )))
        val again = StateJson.decode(StateJson.encode(withClip))
        val sel = again.years.getValue(2026).selections.getValue(date)
        assertEquals("/c.mp4", sel.clipPath)
        assertEquals("/c.jpg", sel.thumbPath)
    }

    @Test
    fun brokenEntryIsSkippedNotFatal() {
        val broken = v03Save.replace("\"startMs\":0,\"durationMs\":0}", "\"startMs\":0,\"durationMs\":0},\"2026-05-05\":{\"name\":\"no uri\"}")
        val year = StateJson.decode(broken).years.getValue(2026)
        assertEquals(3, year.selections.size)
    }
}
