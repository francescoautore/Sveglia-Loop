package it.sveglialoop.calendar

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Reminders
import android.util.Log
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.Describe
import it.sveglialoop.model.Recurrence
import java.time.LocalDateTime
import java.time.ZoneId

data class CalendarInfo(val id: Long, val name: String, val account: String, val isGoogle: Boolean)

/**
 * Scrive le sveglie come eventi nel calendario del telefono. Se si sceglie un calendario
 * dell'account Google, Android lo sincronizza automaticamente con Google Calendar.
 */
object CalendarSync {
    private const val TAG = "CalendarSync"

    fun hasPermission(context: Context): Boolean =
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR).all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }

    fun calendars(context: Context): List<CalendarInfo> {
        if (!hasPermission(context)) return emptyList()
        val out = mutableListOf<Pair<CalendarInfo, Boolean>>()
        val projection = arrayOf(
            Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME,
            Calendars.ACCOUNT_TYPE, Calendars.IS_PRIMARY,
        )
        try {
            context.contentResolver.query(
                Calendars.CONTENT_URI, projection,
                "${Calendars.CALENDAR_ACCESS_LEVEL} >= ? AND ${Calendars.VISIBLE} = 1",
                arrayOf(Calendars.CAL_ACCESS_CONTRIBUTOR.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val info = CalendarInfo(
                        id = c.getLong(0),
                        name = c.getString(1) ?: "Calendario",
                        account = c.getString(2) ?: "",
                        isGoogle = c.getString(3) == "com.google",
                    )
                    out += info to (c.getInt(4) == 1)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Lettura calendari fallita", e)
        }
        // Prima il calendario principale di Google, poi gli altri Google, poi il resto.
        return out.sortedWith(compareByDescending<Pair<CalendarInfo, Boolean>> { it.first.isGoogle && it.second }
            .thenByDescending { it.first.isGoogle })
            .map { it.first }
    }

    /** Quante date creare quando la ricorrenza non si può scrivere come regola. */
    private const val SERIES_COUNT = 24

    /**
     * Crea l'evento (ricorrente se possibile) e ne restituisce gli id. Se la ricorrenza non è
     * esprimibile come regola (es. "il lunedì più vicino al 31"), crea le prossime 24 date.
     */
    fun insert(context: Context, alarm: Alarm, calendarId: Long): List<Long> {
        if (!hasPermission(context)) return emptyList()
        val zone = ZoneId.systemDefault()
        val first = Recurrence.firstOccurrence(alarm, LocalDateTime.now(zone)) ?: return emptyList()
        val rrule = Recurrence.rrule(alarm)
        if (rrule != null || !alarm.isRepeating) {
            return listOfNotNull(insertOne(context, alarm, calendarId, first.atZone(zone).toInstant().toEpochMilli(), rrule))
        }
        return Recurrence.upcoming(alarm, first.minusSeconds(1), SERIES_COUNT).mapNotNull {
            insertOne(context, alarm, calendarId, it.atZone(zone).toInstant().toEpochMilli(), null)
        }
    }

    private fun insertOne(context: Context, alarm: Alarm, calendarId: Long, start: Long, rrule: String?): Long? {
        val values = ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, "⏰ " + alarm.label.ifBlank { "Sveglia" })
            put(
                Events.DESCRIPTION,
                listOf(alarm.notes.trim(), Describe.rule(alarm) + " alle " + Describe.time(alarm), "Creata da Sveglia Loop")
                    .filter { it.isNotEmpty() }.joinToString("\n\n"),
            )
            put(Events.DTSTART, start)
            put(Events.EVENT_TIMEZONE, ZoneId.systemDefault().id)
            put(Events.HAS_ALARM, 1)
            if (rrule != null) {
                put(Events.RRULE, rrule)
                put(Events.DURATION, "PT15M")
            } else {
                put(Events.DTEND, start + 15 * 60_000L)
            }
        }
        return try {
            val uri = context.contentResolver.insert(Events.CONTENT_URI, values) ?: return null
            val eventId = ContentUris.parseId(uri)
            context.contentResolver.insert(Reminders.CONTENT_URI, ContentValues().apply {
                put(Reminders.EVENT_ID, eventId)
                put(Reminders.METHOD, Reminders.METHOD_ALERT)
                put(Reminders.MINUTES, 0)
            })
            eventId
        } catch (e: Exception) {
            Log.w(TAG, "Creazione evento fallita", e)
            null
        }
    }

    fun delete(context: Context, eventId: Long) {
        if (!hasPermission(context)) return
        try {
            context.contentResolver.delete(ContentUris.withAppendedId(Events.CONTENT_URI, eventId), null, null)
        } catch (e: Exception) {
            Log.w(TAG, "Eliminazione evento fallita", e)
        }
    }
}
