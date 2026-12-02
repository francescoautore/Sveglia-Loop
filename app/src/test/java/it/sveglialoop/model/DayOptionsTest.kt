package it.sveglialoop.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

class DayOptionsTest {

    @Test
    fun nearestMonday() {
        // 14/12/2026 è lunedì
        assertEquals(LocalDate.of(2026, 12, 14), Recurrence.nearestWeekday(LocalDate.of(2026, 12, 14), DayOfWeek.MONDAY))
        // 14/01/2027 è giovedì -> lunedì 11 (3 giorni prima) o 18 (4 dopo): 11
        assertEquals(LocalDate.of(2027, 1, 11), Recurrence.nearestWeekday(LocalDate.of(2027, 1, 14), DayOfWeek.MONDAY))
        // 14/02/2027 è domenica -> lunedì 15
        assertEquals(LocalDate.of(2027, 2, 15), Recurrence.nearestWeekday(LocalDate.of(2027, 2, 14), DayOfWeek.MONDAY))
    }

    @Test
    fun monthlyOn14NearestMonday() {
        val a = Alarm(
            type = AlarmType.MONTHLY, hour = 8, minute = 0, date = LocalDate.of(2026, 12, 1),
            intervalMonths = 1, dayOfMonth = 14, nearestWeekday = DayOfWeek.MONDAY,
        )
        val dates = Recurrence.upcoming(a, LocalDateTime.of(2026, 12, 1, 0, 0), 3).map { it.toLocalDate() }
        assertEquals(listOf(LocalDate.of(2026, 12, 14), LocalDate.of(2027, 1, 11), LocalDate.of(2027, 2, 15)), dates)
        assertEquals("FREQ=MONTHLY;INTERVAL=1;BYDAY=MO;BYMONTHDAY=11,12,13,14,15,16,17", Recurrence.rrule(a))
    }

    @Test
    fun monthlyLastDay() {
        val a = Alarm(
            type = AlarmType.MONTHLY, hour = 8, minute = 0, date = LocalDate.of(2027, 1, 1),
            intervalMonths = 1, lastDayOfMonth = true,
        )
        val dates = Recurrence.upcoming(a, LocalDateTime.of(2027, 1, 1, 0, 0), 3).map { it.toLocalDate() }
        assertEquals(listOf(LocalDate.of(2027, 1, 31), LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31)), dates)
        assertEquals("FREQ=MONTHLY;INTERVAL=1;BYMONTHDAY=-1", Recurrence.rrule(a))
        // ultimo giorno + venerdì: nessuna regola esatta -> eventi singoli
        assertNull(Recurrence.rrule(a.copy(nearestWeekday = DayOfWeek.FRIDAY)))
    }

    @Test
    fun dateWithOptions() {
        val a = Alarm(type = AlarmType.DATE, hour = 9, minute = 0, date = LocalDate.of(2028, 3, 14), nearestWeekday = DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2028, 3, 13), Recurrence.effectiveDate(a))
        assertEquals(LocalDate.of(2028, 3, 31), Recurrence.effectiveDate(a.copy(nearestWeekday = null, lastDayOfMonth = true)))
        assertEquals(
            LocalDateTime.of(2028, 3, 13, 9, 0),
            Recurrence.nextRuleOccurrence(a, LocalDateTime.of(2026, 12, 2, 7, 0)),
        )
    }

    @Test
    fun locationMonthDaysWithLastAndWeekday() {
        val a = Alarm(
            type = AlarmType.LOCATION, locDayRule = LocDayRule.MONTH_DAYS,
            locMonthDays = setOf(14), lastDayOfMonth = true, nearestWeekday = DayOfWeek.MONDAY,
        )
        assertTrue(LocationSchedule.dayMatches(a, LocalDate.of(2027, 1, 11)))
        assertFalse(LocationSchedule.dayMatches(a, LocalDate.of(2027, 1, 14)))
        // ultimo giorno di gennaio 2027 = domenica 31 -> lunedì 1 febbraio
        assertTrue(LocationSchedule.dayMatches(a, LocalDate.of(2027, 2, 1)))
    }
}
