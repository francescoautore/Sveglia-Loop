package it.sveglialoop.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

object Recurrence {

    /** Prossimo istante (epoch millis) in cui la sveglia deve suonare dopo [nowMillis], o null. */
    fun nextTrigger(alarm: Alarm, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDateTime()
        val rule = nextRuleOccurrence(alarm, now)?.atZone(zone)?.toInstant()?.toEpochMilli()
        val snooze = alarm.snoozeUntil?.takeIf { it > nowMillis }
        return listOfNotNull(rule, snooze).minOrNull()
    }

    /** Prossima occorrenza secondo la regola della sveglia, strettamente dopo [after]. */
    fun nextRuleOccurrence(alarm: Alarm, after: LocalDateTime): LocalDateTime? {
        val time = LocalTime.of(alarm.hour, alarm.minute)
        return when (alarm.type) {
            AlarmType.CLASSIC ->
                if (alarm.days.isEmpty()) {
                    alarm.date?.atTime(time)?.takeIf { it.isAfter(after) }
                } else {
                    (0L..7L).asSequence()
                        .map { after.toLocalDate().plusDays(it).atTime(time) }
                        .firstOrNull { it.dayOfWeek in alarm.days && it.isAfter(after) }
                }

            AlarmType.DATE -> alarm.date?.atTime(time)?.takeIf { it.isAfter(after) }

            AlarmType.MONTHLY -> {
                val start = alarm.date ?: return null
                nextMonthly(start, alarm.intervalMonths, alarm.dayOfMonth, time, after)
            }

            AlarmType.LOCATION -> null // suona quando entri nella zona, non a un orario
        }
    }

    /** Giorno dell'occorrenza mensile in [ym]: se il mese è più corto si usa l'ultimo giorno. */
    fun monthlyDay(ym: YearMonth, dayOfMonth: Int): LocalDate =
        ym.atDay(dayOfMonth.coerceIn(1, 31).coerceAtMost(ym.lengthOfMonth()))

    fun nextMonthly(
        start: LocalDate,
        intervalMonths: Int,
        dayOfMonth: Int,
        time: LocalTime,
        after: LocalDateTime,
    ): LocalDateTime? {
        val n = intervalMonths.coerceAtLeast(1).toLong()
        val startYm = YearMonth.from(start)
        val diff = ChronoUnit.MONTHS.between(startYm, YearMonth.from(after))
        var k = maxOf(0L, diff / n - 1)
        repeat(6) {
            val ym = startYm.plusMonths(k * n)
            val dt = monthlyDay(ym, dayOfMonth).atTime(time)
            if (!dt.toLocalDate().isBefore(start) && dt.isAfter(after)) return dt
            k++
        }
        return null
    }

    /** Prossime [count] occorrenze (anteprima nell'editor). */
    fun upcoming(alarm: Alarm, from: LocalDateTime, count: Int): List<LocalDateTime> {
        val out = mutableListOf<LocalDateTime>()
        var cursor = from
        while (out.size < count) {
            val next = nextRuleOccurrence(alarm, cursor) ?: break
            out += next
            cursor = next
        }
        return out
    }

    /** Prima occorrenza da mostrare sul calendario. */
    fun firstOccurrence(alarm: Alarm, now: LocalDateTime): LocalDateTime? =
        when (alarm.type) {
            AlarmType.MONTHLY -> alarm.date?.let { nextRuleOccurrence(alarm, it.atStartOfDay().minusSeconds(1)) }
            AlarmType.DATE -> alarm.date?.atTime(alarm.hour, alarm.minute)
            AlarmType.LOCATION -> null
            AlarmType.CLASSIC ->
                if (alarm.days.isEmpty()) alarm.date?.atTime(alarm.hour, alarm.minute)
                else nextRuleOccurrence(alarm, now)
        }

    /** Regola di ricorrenza RFC 5545 per Google Calendar, null se l'evento è singolo. */
    fun rrule(alarm: Alarm): String? = when {
        alarm.type == AlarmType.MONTHLY -> {
            val d = alarm.dayOfMonth.coerceIn(1, 31)
            val byDay = if (d <= 28) "BYMONTHDAY=$d"
            // es. giorno 31: "l'ultimo tra 28,29,30,31" = 31 o fine mese, come fa l'app
            else "BYMONTHDAY=${(28..d).joinToString(",")};BYSETPOS=-1"
            "FREQ=MONTHLY;INTERVAL=${alarm.intervalMonths.coerceAtLeast(1)};$byDay"
        }
        alarm.type == AlarmType.CLASSIC && alarm.days.isNotEmpty() ->
            "FREQ=WEEKLY;BYDAY=" + alarm.days.sorted().joinToString(",") { it.icalCode() }
        else -> null
    }

    private fun DayOfWeek.icalCode() = when (this) {
        DayOfWeek.MONDAY -> "MO"
        DayOfWeek.TUESDAY -> "TU"
        DayOfWeek.WEDNESDAY -> "WE"
        DayOfWeek.THURSDAY -> "TH"
        DayOfWeek.FRIDAY -> "FR"
        DayOfWeek.SATURDAY -> "SA"
        DayOfWeek.SUNDAY -> "SU"
    }

    /** Stessa ora del giorno dopo [triggerMillis], sempre nel futuro rispetto a [nowMillis]. */
    fun tomorrowSameTime(triggerMillis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        var t = Instant.ofEpochMilli(triggerMillis).atZone(zone).plusDays(1)
        while (t.toInstant().toEpochMilli() <= nowMillis) t = t.plusDays(1)
        return t.toInstant().toEpochMilli()
    }
}
