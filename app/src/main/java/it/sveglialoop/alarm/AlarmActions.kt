package it.sveglialoop.alarm

import android.content.Context
import it.sveglialoop.calendar.CalendarSync
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.location.GeofenceManager
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import it.sveglialoop.model.LocCheck
import it.sveglialoop.model.LocRepeat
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
        // Sveglia a luogo appena salvata/attivata: se sei già nella zona deve poter suonare.
        if (alarm.type == AlarmType.LOCATION) alarm = alarm.copy(locInside = false, locError = null)
        val old = alarm.id.takeIf { it != 0 }?.let { AlarmRepository.get(it) }
        old?.let { o -> (listOfNotNull(o.calendarEventId) + o.calendarExtraIds).forEach { CalendarSync.delete(context, it) } }
        alarm = alarm.copy(calendarEventId = null, calendarExtraIds = emptyList())
        if (alarm.syncCalendar && alarm.enabled && alarm.type != AlarmType.LOCATION) {
            val calId = alarm.calendarId ?: CalendarSync.calendars(context).firstOrNull()?.id
            if (calId != null) {
                val ids = CalendarSync.insert(context, alarm, calId)
                alarm = alarm.copy(calendarId = calId, calendarEventId = ids.firstOrNull(), calendarExtraIds = ids.drop(1))
            }
        }
        val saved = AlarmRepository.upsert(alarm)
        AlarmScheduler.schedule(context, saved)
        syncLocation(context, saved)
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
        AlarmScheduler.cancelCheck(context, id)
        (listOfNotNull(alarm.calendarEventId) + alarm.calendarExtraIds).forEach { CalendarSync.delete(context, it) }
        AlarmRepository.delete(id)
    }

    /** Chiamato quando la sveglia suona: programma subito la prossima occorrenza. */
    fun onFired(context: Context, id: Int) {
        AlarmRepository.init(context)
        val alarm = AlarmRepository.get(id) ?: return
        val now = System.currentTimeMillis()
        var updated = alarm.copy(snoozeUntil = alarm.snoozeUntil?.takeIf { it > now })
        val keep = if (alarm.type == AlarmType.LOCATION) alarm.locRepeat != LocRepeat.ONCE || updated.snoozeUntil != null
        else Recurrence.nextTrigger(updated, now) != null
        if (!keep) updated = updated.copy(enabled = false)
        AlarmRepository.upsert(updated)
        AlarmScheduler.schedule(context, updated)
        if (alarm.type == AlarmType.LOCATION && !updated.enabled) syncLocation(context, updated)
    }

    /** "Rinvia a domani": suona di nuovo domani alla stessa ora. Ritorna l'istante programmato. */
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

    /** Registra la zona (modo "appena arrivo") e/o programma i controlli a intervalli. */
    fun syncLocation(context: Context, alarm: Alarm) {
        val active = alarm.type == AlarmType.LOCATION && alarm.enabled
        if (active && alarm.locCheck == LocCheck.GEOFENCE) GeofenceManager.register(context, alarm)
        else GeofenceManager.remove(context, alarm.id)
        if (active) AlarmScheduler.scheduleCheck(context, alarm) else AlarmScheduler.cancelCheck(context, alarm.id)
    }

    /** Dopo riavvio, cambio ora o aggiornamento dell'app. */
    fun rescheduleAll(context: Context) {
        AlarmRepository.init(context)
        val now = System.currentTimeMillis()
        AlarmRepository.all().forEach { alarm ->
            if (alarm.type == AlarmType.LOCATION) {
                AlarmScheduler.schedule(context, alarm)
                syncLocation(context, alarm)
            } else if (alarm.enabled && Recurrence.nextTrigger(alarm, now) == null) {
                AlarmRepository.upsert(alarm.copy(enabled = false, snoozeUntil = null))
            } else {
                AlarmScheduler.schedule(context, alarm)
            }
        }
    }
}
