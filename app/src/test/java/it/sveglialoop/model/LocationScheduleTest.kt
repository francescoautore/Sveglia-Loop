package it.sveglialoop.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime

class LocationScheduleTest {
    private val base = Alarm(
        type = AlarmType.LOCATION, lat = 45.0, lng = 9.0,
        locCheck = LocCheck.INTERVAL, windowStart = 8 * 60, windowEnd = 12 * 60, intervalMinutes = 30,
    )

    @Test
    fun intervalWithinWindow() {
        // lunedì 30/11/2026 alle 9:10 -> 9:30
        assertEquals(LocalDateTime.of(2026, 11, 30, 9, 30), LocationSchedule.nextCheck(base, LocalDateTime.of(2026, 11, 30, 9, 10)))
        // dopo le 12 -> domani alle 8
        assertEquals(LocalDateTime.of(2026, 12, 1, 8, 0), LocationSchedule.nextCheck(base, LocalDateTime.of(2026, 11, 30, 12, 0)))
        // fine inclusa
        assertEquals(LocalDateTime.of(2026, 11, 30, 12, 0), LocationSchedule.nextCheck(base, LocalDateTime.of(2026, 11, 30, 11, 45)))
    }

    @Test
    fun weekdaysOnly() {
        val a = base.copy(locDayRule = LocDayRule.WEEKDAYS, days = setOf(DayOfWeek.SATURDAY))
        assertEquals(LocalDateTime.of(2026, 12, 5, 8, 0), LocationSchedule.nextCheck(a, LocalDateTime.of(2026, 11, 30, 13, 0)))
    }

    @Test
    fun monthDaysWithShortMonth() {
        val a = base.copy(locDayRule = LocDayRule.MONTH_DAYS, locMonthDays = setOf(31))
        assertEquals(LocalDateTime.of(2027, 2, 28, 8, 0), LocationSchedule.nextCheck(a, LocalDateTime.of(2027, 2, 1, 0, 0)))
    }

    @Test
    fun specificDateFarAhead() {
        val a = base.copy(locDayRule = LocDayRule.DATE, date = LocalDate.of(2028, 6, 1), intervalMinutes = 0)
        assertEquals(LocalDateTime.of(2028, 6, 1, 8, 0), LocationSchedule.nextCheck(a, LocalDateTime.of(2026, 11, 30, 9, 0)))
        assertNull(LocationSchedule.nextCheck(a, LocalDateTime.of(2028, 6, 1, 8, 0)))
    }

    @Test
    fun navigatorChecksEveryTenMinutesInsideWindow() {
        val now = LocalDateTime.of(2026, 11, 30, 9, 1)
        assertEquals(now.plusMinutes(10), LocationSchedule.nextAnyCheck(base, now, navigating = true))
        assertEquals(LocalDateTime.of(2026, 11, 30, 9, 30), LocationSchedule.nextAnyCheck(base, now, navigating = false))
        // fuori fascia il navigatore non anticipa
        val late = LocalDateTime.of(2026, 11, 30, 18, 0)
        assertEquals(LocalDateTime.of(2026, 12, 1, 8, 0), LocationSchedule.nextAnyCheck(base, late, navigating = true))
        // modalità "appena arrivo": solo controlli col navigatore
        val geo = base.copy(locCheck = LocCheck.GEOFENCE)
        assertNull(LocationSchedule.nextAnyCheck(geo, now, navigating = false))
        assertEquals(now.plusMinutes(10), LocationSchedule.nextAnyCheck(geo, now, navigating = true))
    }

    @Test
    fun repeatRules() {
        val today = LocalDate.of(2026, 11, 30)
        assertTrue(LocationSchedule.shouldRing(base.copy(locRepeat = LocRepeat.EVERY_ARRIVAL), true, true, today, null))
        assertFalse(LocationSchedule.shouldRing(base.copy(locRepeat = LocRepeat.EVERY_ARRIVAL), true, false, today, null))
        assertFalse(LocationSchedule.shouldRing(base.copy(locRepeat = LocRepeat.ONCE_PER_DAY), true, true, today, today))
        assertTrue(LocationSchedule.shouldRing(base.copy(locRepeat = LocRepeat.EVERY_CHECK), true, false, today, today))
        assertFalse(LocationSchedule.shouldRing(base, false, true, today, null))
    }
}
