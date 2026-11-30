package it.sveglialoop.alarm

import android.content.Context
import it.sveglialoop.calendar.CalendarSync
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.location.GeofenceManager
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import it.sveglialoop.model.Recurrence
import java.time.LocalDateTime
import java.time.LocalTime

/** Tutte le operazioni sulle sveglie: salvataggio, calendario e programmazione restano allineati. */
object AlarmActions {

    /** Per la sveglia classica senza giorni sceglie oggi o domani in base all'orario. */
    private fun normalize(alarm: Alarm): Alarm {
        if (alarm.type == AlarmType.CLASSIC && alarm.days.isEmpty()) {
            val now = LocalDateTime.now()
            val todayAt = now.toLocalDate().atTime(LocalTime.of(alarm.hour, alarm.minute))
            val date = if (todayAt.isAfter(now)) now.toLocalDate() else now.toLocalDate().plusDays(1)
            return alarm.copy(date = date)
        }
        return alarm
    }

    fun save(context: Context, input: Alarm): Alarm {
        AlarmRepository.init(context)
        var alarm = normalize(input).copy(snoozeUntil = null)
        val old = alarm.id.takeIf { it != 0 }?.let { AlarmRepository.get(it) }
        old?.calendarEventId?.let { CalendarSync.delete(context, it) }
        alarm = alarm.copy(calendarEventId = null)
        if (alarm.syncCalendar && alarm.enabled && alarm.type != AlarmType.LOCATION) {
            val calId = alarm.calendarId ?: CalendarSync.calendars(context).firstOrNull()?.id
            if (calId != null) {
                alarm = alarm.copy(calendarId = calId, calendarEventId = CalendarSync.insert(context, alarm, calId))
            }
        }
        val saved = AlarmRepository.upsert(alarm)
        AlarmScheduler.schedule(context, saved)
        syncGeofence(context, saved)
        return saved
    }

    fun setEnabled(context: Context, id: Int, enabled: Boolean) {
        AlarmRepository.init(context)
        val alarm = AlarmRepository.get(id) ?: return
        save(context, alarm.copy(enabled = enabled))
    }

    fun delete(context: Context, id: Int) {
        AlarmRepository.init(context)
        val alarm = AlarmRepository.get(id) ?: return
        AlarmScheduler.cancel(context, id)
        GeofenceManager.remove(context, id)
        alarm.calendarEventId?.let { CalendarSync.delete(context, it) }
        AlarmRepository.delete(id)
    }

    /** Chiamato quando la sveglia suona: programma subito la prossima occorrenza. */
    fun onFired(context: Context, id: Int) {
        AlarmRepository.init(context)
        val alarm = AlarmRepository.get(id) ?: return
        val now = System.currentTimeMillis()
        var updated = alarm.copy(snoozeUntil = alarm.snoozeUntil?.takeIf { it > now })
        val keep = if (alarm.type == AlarmType.LOCATION) alarm.locationRepeat || updated.snoozeUntil != null
        else Recurrence.nextTrigger(updated, now) != null
        if (!keep) updated = updated.copy(enabled = false)
        AlarmRepository.upsert(updated)
        AlarmScheduler.schedule(context, updated)
        if (alarm.type == AlarmType.LOCATION && !alarm.locationRepeat) GeofenceManager.remove(context, id)
    }

    /** "Riaziona domani": suona di nuovo domani alla stessa ora. Ritorna l'istante programmato. */
    fun ringAgainTomorrow(context: Context, id: Int, triggerAt: Long): Long? {
        AlarmRepository.init(context)
        val alarm = AlarmRepository.get(id) ?: return null
        val now = System.currentTimeMillis()
        val base = if (triggerAt > 0) triggerAt else now
        val tomorrow = Recurrence.tomorrowSameTime(base, now)
        val updated = alarm.copy(enabled = true, snoozeUntil = tomorrow)
        AlarmRepository.upsert(updated)
        return AlarmScheduler.schedule(context, updated)
    }

    private fun syncGeofence(context: Context, alarm: Alarm) {
        if (alarm.type == AlarmType.LOCATION && alarm.enabled) GeofenceManager.register(context, alarm)
        else GeofenceManager.remove(context, alarm.id)
    }

    /** Dopo riavvio, cambio ora o aggiornamento dell'app. */
    fun rescheduleAll(context: Context) {
        AlarmRepository.init(context)
        val now = System.currentTimeMillis()
        AlarmRepository.all().forEach { alarm ->
            if (alarm.type == AlarmType.LOCATION) {
                AlarmScheduler.schedule(context, alarm)
                syncGeofence(context, alarm)
            } else if (alarm.enabled && Recurrence.nextTrigger(alarm, now) == null) {
                AlarmRepository.upsert(alarm.copy(enabled = false, snoozeUntil = null))
            } else {
                AlarmScheduler.schedule(context, alarm)
            }
        }
    }
}
