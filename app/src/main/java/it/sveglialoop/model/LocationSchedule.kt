package it.sveglialoop.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/** Calcolo di giorni, fascia oraria e controlli delle sveglie a luogo (logica pura, testabile). */
object LocationSchedule {
    fun isAllDay(a: Alarm) = a.windowStart <= 0 && a.windowEnd >= 1440

    fun dayMatches(a: Alarm, d: LocalDate): Boolean = when (a.locDayRule) {
        LocDayRule.ALWAYS -> true
        LocDayRule.WEEKDAYS -> d.dayOfWeek in a.days
        LocDayRule.MONTH_DAYS -> {
            // Giorni attivi del mese di d e dei mesi accanto (il "più vicino" può cambiare mese).
            val ym = YearMonth.from(d)
            listOf(ym.minusMonths(1), ym, ym.plusMonths(1)).any { m ->
                // il 31 (o 30, 29) nei mesi più corti vale l'ultimo giorno del mese
                a.locMonthDays.any { Recurrence.monthlyDate(m, it, false, a.nearestWeekday) == d } ||
                    (a.lastDayOfMonth && Recurrence.monthlyDate(m, 31, true, a.nearestWeekday) == d)
            }
        }
        LocDayRule.DATE -> Recurrence.effectiveDate(a) == d
    }

    private fun minuteOf(t: LocalTime) = t.hour * 60 + t.minute

    /** È dentro la fascia attiva? (fine inclusa, salvo "fino a mezzanotte"). */
    fun isActive(a: Alarm, dt: LocalDateTime): Boolean {
        if (!dayMatches(a, dt.toLocalDate())) return false
        val m = minuteOf(dt.toLocalTime())
        return m >= a.windowStart && (if (a.windowEnd >= 1440) m < 1440 else m <= a.windowEnd)
    }

    /** Orari dei controlli programmati in un giorno attivo. */
    fun checkTimes(a: Alarm, intervalMinutes: Int): List<LocalTime> {
        val end = if (a.windowEnd >= 1440) 1439 else a.windowEnd
        if (intervalMinutes <= 0) return listOf(LocalTime.of(a.windowStart / 60, a.windowStart % 60))
        return (a.windowStart..end step intervalMinutes).map { LocalTime.of(it / 60, it % 60) }
    }

    /** Prossimo controllo programmato dopo [after], o null. */
    fun nextCheck(a: Alarm, after: LocalDateTime, maxDays: Int = 1200): LocalDateTime? {
        if (a.locCheck != LocCheck.INTERVAL) return null
        val times = checkTimes(a, a.intervalMinutes)
        var d = after.toLocalDate()
        if (a.locDayRule == LocDayRule.DATE) {
            val date = Recurrence.effectiveDate(a) ?: return null
            if (date.isBefore(d)) return null
            d = date
        }
        repeat(maxDays) {
            if (dayMatches(a, d)) {
                times.map { d.atTime(it) }.firstOrNull { it.isAfter(after) }?.let { return it }
            }
            if (a.locDayRule == LocDayRule.DATE) return null
            d = d.plusDays(1)
        }
        return null
    }

    /** Il controllo all'orario [at] è il primo della giornata? */
    fun isFirstCheckOfDay(a: Alarm, at: LocalDateTime): Boolean =
        checkTimes(a, a.intervalMinutes).firstOrNull()?.let { at.toLocalTime() <= it } ?: false

    /**
     * Decide se suonare. [arrived] = sei entrato ora nella zona (o è il primo controllo del giorno).
     * [lastFireDate] = giorno dell'ultima volta che è suonata.
     */
    fun shouldRing(a: Alarm, inside: Boolean, arrived: Boolean, today: LocalDate, lastFireDate: LocalDate?): Boolean {
        if (!inside) return false
        return when (a.locRepeat) {
            LocRepeat.ONCE -> true
            LocRepeat.EVERY_ARRIVAL -> arrived
            LocRepeat.ONCE_PER_DAY -> lastFireDate != today
            LocRepeat.EVERY_CHECK -> true
        }
    }
}
