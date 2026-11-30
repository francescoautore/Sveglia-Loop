package it.sveglialoop.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.ContextCompat
import it.sveglialoop.model.Describe
import java.time.Instant
import java.time.ZoneId

/** Riceve l'allarme da AlarmManager e avvia la suoneria. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmScheduler.ACTION_FIRE) return
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, System.currentTimeMillis())
        ContextCompat.startForegroundService(context, AlarmService.ringIntent(context, id, at))
    }
}

/** Riprogramma tutto dopo il riavvio del telefono, un cambio d'ora o un aggiornamento. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmActions.rescheduleAll(context)
    }
}

/** Pulsanti della notifica: "Spegni" e "Rinvia a domani". */
class RingActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, 0)
        when (intent.action) {
            ACTION_DISMISS -> dismiss(context)
            ACTION_TOMORROW -> ringAgainTomorrow(context, id, at)
        }
    }

    companion object {
        const val ACTION_DISMISS = "it.sveglialoop.DISMISS"
        const val ACTION_TOMORROW = "it.sveglialoop.TOMORROW"

        fun dismiss(context: Context) {
            context.stopService(Intent(context, AlarmService::class.java))
        }

        fun ringAgainTomorrow(context: Context, id: Int, at: Long) {
            val next = AlarmActions.ringAgainTomorrow(context, id, at)
            context.stopService(Intent(context, AlarmService::class.java))
            if (next != null) {
                val text = Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).format(Describe.longFmt)
                Toast.makeText(context, "Suonerà di nuovo $text", Toast.LENGTH_LONG).show()
            }
        }
    }
}
