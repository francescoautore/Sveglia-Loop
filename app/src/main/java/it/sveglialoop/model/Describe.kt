package it.sveglialoop.model

import java.time.DayOfWeek
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object Describe {
    private val loc = Locale.ITALIAN
    val dateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", loc)
    val longFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", loc)

    fun dayShort(d: DayOfWeek): String = d.getDisplayName(TextStyle.SHORT, loc)

    fun time(alarm: Alarm) = "%02d:%02d".format(alarm.hour, alarm.minute)

    fun rule(alarm: Alarm): String = when (alarm.type) {
        AlarmType.CLASSIC -> when (alarm.days.size) {
            0 -> "Una volta"
            7 -> "Ogni giorno"
            else -> alarm.days.sorted().joinToString(", ") { dayShort(it) }
        }
        AlarmType.DATE -> dateText(alarm)
        AlarmType.MONTHLY -> {
            val every = if (alarm.intervalMonths <= 1) "Ogni mese" else "Ogni ${alarm.intervalMonths} mesi"
            val from = alarm.date?.let { " (dal ${it.format(dateFmt)})" } ?: ""
            val day = if (alarm.lastDayOfMonth) "l'ultimo giorno" else "il giorno ${alarm.dayOfMonth}"
            "$every $day${nearest(alarm)}$from"
        }
        AlarmType.LOCATION -> {
            val place = alarm.placeName ?: "luogo non scelto"
            listOf(
                "Entro ${radius(alarm.radiusMeters)} da $place",
                locDays(alarm),
                window(alarm),
                if (alarm.locCheck == LocCheck.GEOFENCE) "appena arrivi" else interval(alarm.intervalMinutes),
                repeat(alarm.locRepeat),
            ).filter { it.isNotEmpty() }.joinToString(" · ")
        }
    }

    fun dayLong(d: DayOfWeek): String = d.getDisplayName(TextStyle.FULL, loc)

    /** ", il lunedì più vicino" oppure "". */
    fun nearest(a: Alarm) = a.nearestWeekday?.let { ", il ${dayLong(it)} più vicino" } ?: ""

    private val monthYear: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", loc)

    /** Data di una sveglia DATE (o luogo con data), con le opzioni e la data effettiva. */
    fun dateText(a: Alarm): String {
        val d = a.date ?: return "Data da scegliere"
        val base = if (a.lastDayOfMonth) "Ultimo giorno di ${d.format(monthYear)}" else "Il ${d.format(dateFmt)}"
        if (!a.lastDayOfMonth && a.nearestWeekday == null) return base
        val eff = Recurrence.effectiveDate(a)?.format(dateFmt) ?: "?"
        return if (a.nearestWeekday == null) "$base ($eff)" else "$base${nearest(a)}: $eff"
    }

    fun minutes(m: Int) = if (m >= 1440) "24:00" else "%02d:%02d".format(m / 60, m % 60)

    fun window(a: Alarm) = if (LocationSchedule.isAllDay(a)) "tutto il giorno" else "${minutes(a.windowStart)}–${minutes(a.windowEnd)}"

    fun locDays(a: Alarm): String = when (a.locDayRule) {
        LocDayRule.ALWAYS -> "ogni giorno"
        LocDayRule.WEEKDAYS -> if (a.days.size == 7) "ogni giorno" else a.days.sorted().joinToString(", ") { dayShort(it) }
        LocDayRule.MONTH_DAYS ->
            "giorni " + (a.locMonthDays.sorted().map { "$it" } + listOfNotNull(if (a.lastDayOfMonth) "ultimo" else null))
                .joinToString(", ") + " del mese" + nearest(a)
        LocDayRule.DATE -> dateText(a).replaceFirstChar { it.lowercase() }
    }

    fun interval(m: Int): String = when {
        m <= 0 -> "un controllo a inizio fascia"
        m < 60 -> "controllo ogni $m min"
        m % 60 == 0 -> if (m == 60) "controllo ogni ora" else "controllo ogni ${m / 60} ore"
        else -> "controllo ogni ${m / 60} h ${m % 60} min"
    }

    fun repeat(r: LocRepeat) = when (r) {
        LocRepeat.ONCE -> "solo la prima volta"
        LocRepeat.EVERY_ARRIVAL -> "ogni volta che arrivi"
        LocRepeat.ONCE_PER_DAY -> "una volta al giorno"
        LocRepeat.EVERY_CHECK -> "a ogni controllo"
    }

    fun radius(meters: Int): String =
        if (meters < 1000) "$meters m"
        else (meters / 1000.0).let { km -> if (km % 1.0 == 0.0) "${km.toInt()} km" else "%.1f km".format(loc, km) }
}
