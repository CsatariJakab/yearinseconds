package fi.jakab.yearinseconds.reminder

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderTimeTest {

    private val zone = ZoneId.of("Europe/Helsinki")
    private fun at(text: String) = ZonedDateTime.of(java.time.LocalDateTime.parse(text), zone)
    private fun local(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime().toString()

    @Test
    fun laterTodayIfStillAhead() {
        assertEquals("2026-12-27T20:00", local(Reminders.nextTriggerMillis(at("2026-12-27T08:15"), 20 * 60)))
    }

    @Test
    fun tomorrowIfAlreadyPassed() {
        assertEquals("2026-12-28T20:00", local(Reminders.nextTriggerMillis(at("2026-12-27T21:00"), 20 * 60)))
    }

    @Test
    fun deliveredOnTimeSchedulesTomorrow() {
        assertEquals("2026-12-28T20:00", local(Reminders.nextTriggerMillis(at("2026-12-27T20:00:05"), 20 * 60)))
    }

    @Test
    fun keepsLocalTimeAcrossDaylightSavingChange() {
        // Finland moves clocks forward on 29 March 2026.
        assertEquals("2026-03-29T20:00", local(Reminders.nextTriggerMillis(at("2026-03-28T21:00"), 20 * 60)))
    }
}
