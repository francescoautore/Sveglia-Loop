package it.sveglialoop.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecurrenceTest {
    private val zone = ZoneId.of("Europe/Rome")

    private fun millis(dt: LocalDateTime) = dt.atZone(zone).toInstant().toEpochMilli()

    @Test
    fun dateAlarmYearsAhead() {
        val a = Alarm(type = AlarmType.DATE, hour = 8, minute = 15, date = LocalDate.of(2029, 3, 10))
        val now = LocalDateTime.of(2026, 11, 30, 9, 0)
        assertEquals(LocalDateTime.of(2029, 3, 10, 8, 15), Recurrence.nextRuleOccurrence(a, now))
        assertNull(Recurrence.nextRuleOccurrence(a, LocalDateTime.of(2029, 3, 10, 8, 15)))
    }

    @Test
    fun weeklyClassic() {
        val a = Alarm(hour = 7, minute = 0, days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        // lunedì 30/11/2026 alle 7:30 -> venerdì 4/12
        val next = Recurrence.nextRuleOccurrence(a, LocalDateTime.of(2026, 11, 30, 7, 30))
        assertEquals(LocalDateTime.of(2026, 12, 4, 7, 0), next)
        // lunedì alle 6:00 -> stesso lunedì
        assertEquals(
            LocalDateTime.of(2026, 11, 30, 7, 0),
            Recurrence.nextRuleOccurrence(a, LocalDateTime.of(2026, 11, 30, 6, 0)),
        )
    }

    @Test
    fun everyThreeMonthsOnThe15th() {
        val a = Alarm(
            type = AlarmType.MONTHLY, hour = 9, minute = 0,
            date = LocalDate.of(2026, 12, 1), intervalMonths = 3, dayOfMonth = 15,
        )
        val list = Recurrence.upcoming(a, LocalDateTime.of(2026, 11, 30, 0, 0), 4)
        assertEquals(
            listOf(
                LocalDateTime.of(2026, 12, 15, 9, 0),
                LocalDateTime.of(2027, 3, 15, 9, 0),
                LocalDateTime.of(2027, 6, 15, 9, 0),
                LocalDateTime.of(2027, 9, 15, 9, 0),
            ),
            list,
        )
        // molto più avanti nel tempo
        assertEquals(
            LocalDateTime.of(2030, 12, 15, 9, 0),
            Recurrence.nextRuleOccurrence(a, LocalDateTime.of(2030, 9, 15, 9, 0)),
        )
    }

    @Test
    fun monthlySkipsDayBeforeStart() {
        // inizio il 20 dicembre, giorno 15: la prima è a gennaio (intervallo 1)
        val a = Alarm(
            type = AlarmType.MONTHLY, hour = 7, minute = 0,
            date = LocalDate.of(2026, 12, 20), intervalMonths = 1, dayOfMonth = 15,
        )
        assertEquals(
            LocalDateTime.of(2027, 1, 15, 7, 0),
            Recurrence.nextRuleOccurrence(a, LocalDateTime.of(2026, 11, 1, 0, 0)),
        )
    }

    @Test
    fun monthlyDay31UsesLastDay() {
        val a = Alarm(
            type = AlarmType.MONTHLY, hour = 7, minute = 0,
            date = LocalDate.of(2027, 1, 1), intervalMonths = 1, dayOfMonth = 31,
        )
        val list = Recurrence.upcoming(a, LocalDateTime.of(2027, 1, 1, 0, 0), 3)
        assertEquals(LocalDate.of(2027, 1, 31), list[0].toLocalDate())
        assertEquals(LocalDate.of(2027, 2, 28), list[1].toLocalDate())
        assertEquals(LocalDate.of(2027, 3, 31), list[2].toLocalDate())
        assertEquals("FREQ=MONTHLY;INTERVAL=1;BYMONTHDAY=28,29,30,31;BYSETPOS=-1", Recurrence.rrule(a))
    }

    @Test
    fun snoozeTomorrowWins() {
        val a = Alarm(type = AlarmType.DATE, hour = 7, minute = 0, date = LocalDate.of(2026, 11, 30))
        val rang = millis(LocalDateTime.of(2026, 11, 30, 7, 0))
        val tomorrow = Recurrence.tomorrowSameTime(rang, rang + 60_000, zone)
        assertEquals(millis(LocalDateTime.of(2026, 12, 1, 7, 0)), tomorrow)
        val snoozed = a.copy(snoozeUntil = tomorrow)
        assertEquals(tomorrow, Recurrence.nextTrigger(snoozed, rang + 60_000, zone))
    }

    @Test
    fun weeklyRrule() {
        val a = Alarm(days = setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY))
        assertEquals("FREQ=WEEKLY;BYDAY=MO,FR", Recurrence.rrule(a))
    }

    @Test
    fun locationAlarmHasNoTimeTriggerButSnoozeWorks() {
        val a = Alarm(type = AlarmType.LOCATION, lat = 45.46, lng = 9.19, radiusMeters = 2000)
        val now = millis(LocalDateTime.of(2026, 11, 30, 8, 0))
        assertNull(Recurrence.nextTrigger(a, now, zone))
        assertEquals(now + 1000, Recurrence.nextTrigger(a.copy(snoozeUntil = now + 1000), now, zone))
        assertNull(Recurrence.rrule(a))
        assertEquals("2 km", Describe.radius(2000))
        assertEquals("1,5 km", Describe.radius(1500))
        assertEquals("500 m", Describe.radius(500))
    }
}
