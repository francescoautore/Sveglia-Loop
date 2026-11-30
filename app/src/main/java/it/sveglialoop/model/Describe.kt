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
    }
}
