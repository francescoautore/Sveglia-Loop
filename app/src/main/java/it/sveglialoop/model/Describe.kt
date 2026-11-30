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
        AlarmType.DATE -> "Il " + (alarm.date?.format(dateFmt) ?: "?")
        AlarmType.MONTHLY -> {
            val every = if (alarm.intervalMonths <= 1) "Ogni mese" else "Ogni ${alarm.intervalMonths} mesi"
            val from = alarm.date?.let { " (dal ${it.format(dateFmt)})" } ?: ""
            "$every il giorno ${alarm.dayOfMonth}$from"
        }
        AlarmType.LOCATION -> {
            val place = alarm.placeName ?: "luogo non scelto"
            val mode = if (alarm.locationRepeat) "ogni volta" else "solo la prima volta"
            "Entro ${radius(alarm.radiusMeters)} da $place · $mode"
        }
    }

    fun radius(meters: Int): String =
        if (meters < 1000) "$meters m"
        else (meters / 1000.0).let { km -> if (km % 1.0 == 0.0) "${km.toInt()} km" else "%.1f km".format(loc, km) }
}
