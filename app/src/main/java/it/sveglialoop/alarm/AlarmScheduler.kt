package it.sveglialoop.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import it.sveglialoop.location.LocationCheckReceiver
import it.sveglialoop.location.DrivingDetector
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import it.sveglialoop.model.LocationSchedule
import java.time.LocalDateTime
import java.time.ZoneId
import it.sveglialoop.model.Recurrence
import it.sveglialoop.ui.MainActivity

/** Programma le sveglie con AlarmManager.setAlarmClock: suonano anche in risparmio energetico. */
object AlarmScheduler {
    const val ACTION_FIRE = "it.sveglialoop.FIRE"
    const val EXTRA_ID = "alarm_id"
    const val EXTRA_AT = "trigger_at"

    private fun manager(context: Context) = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager(context).canScheduleExactAlarms()

    private fun firePending(context: Context, id: Int, at: Long): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java)
            .setAction(ACTION_FIRE)
            .setData(Uri.parse("sveglialoop://alarm/$id"))
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_AT, at)
        return PendingIntent.getBroadcast(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Ritorna l'istante programmato, o null se la sveglia non suonerà più. */
    fun schedule(context: Context, alarm: Alarm): Long? {
        cancel(context, alarm.id)
        if (!alarm.enabled) return null
        val at = Recurrence.nextTrigger(alarm, System.currentTimeMillis()) ?: return null
        val am = manager(context)
        val op = firePending(context, alarm.id, at)
        try {
            if (canScheduleExact(context)) {
                val show = PendingIntent.getActivity(
                    context, alarm.id, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), op)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        }
        return at
    }

    fun cancel(context: Context, id: Int) {
        manager(context).cancel(firePending(context, id, 0))
    }

    // ---- Controlli della posizione (sveglie a luogo) ----

    const val ACTION_CHECK = "it.sveglialoop.CHECK_LOCATION"

    private fun checkPending(context: Context, id: Int, at: Long): PendingIntent {
        val intent = Intent(context, LocationCheckReceiver::class.java)
            .setAction(ACTION_CHECK)
            .setData(Uri.parse("sveglialoop://check/$id"))
            .putExtra(EXTRA_ID, id)
            .putExtra(EXTRA_AT, at)
        return PendingIntent.getBroadcast(
            context, 100_000 + id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Programma il prossimo controllo della posizione; ritorna l'istante o null. */
    fun scheduleCheck(context: Context, alarm: Alarm): Long? {
        cancelCheck(context, alarm.id)
        if (!alarm.enabled || alarm.type != AlarmType.LOCATION) return null
        val zone = ZoneId.systemDefault()
        val next = LocationSchedule.nextAnyCheck(alarm, LocalDateTime.now(zone), DrivingDetector.isDriving(context))
            ?: return null
        val at = next.atZone(zone).toInstant().toEpochMilli()
        val op = checkPending(context, alarm.id, at)
        val am = manager(context)
        try {
            if (canScheduleExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        }
        return at
    }

    fun cancelCheck(context: Context, id: Int) {
        manager(context).cancel(checkPending(context, id, 0))
    }
}
