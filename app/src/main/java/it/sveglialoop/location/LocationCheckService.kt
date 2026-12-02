package it.sveglialoop.location

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import it.sveglialoop.R
import it.sveglialoop.alarm.AlarmScheduler
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.model.LocationSchedule
import java.time.Instant
import java.time.ZoneId

/**
 * Servizio breve in primo piano che legge la posizione per un controllo programmato.
 * In primo piano Android dà una posizione aggiornata (in background spesso no).
 */
class LocationCheckService : Service() {

    companion object {
        private const val CHANNEL_ID = "controlli_posizione"
        private const val NOTIFICATION_ID = 4343
        private const val TIMEOUT_MS = 50_000L

        fun intent(context: Context, id: Int, at: Long) =
            Intent(context, LocationCheckService::class.java)
                .putExtra(AlarmScheduler.EXTRA_ID, id)
                .putExtra(AlarmScheduler.EXTRA_AT, at)
    }

    private val handler = Handler(Looper.getMainLooper())
    private var running = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        AlarmRepository.init(this)
        val id = intent?.getIntExtra(AlarmScheduler.EXTRA_ID, 0) ?: 0
        val at = intent?.getLongExtra(AlarmScheduler.EXTRA_AT, System.currentTimeMillis()) ?: System.currentTimeMillis()
        val alarm = AlarmRepository.get(id)
        if (alarm == null || alarm.lat == null || alarm.lng == null) {
            stopIfIdle()
            return START_NOT_STICKY
        }
        running++
        var done = false
        val timeout = Runnable {
            if (!done) {
                done = true
                AlarmRepository.get(id)?.let {
                    AlarmRepository.upsert(it.copy(lastCheckAt = System.currentTimeMillis(), locError = "Posizione non trovata in tempo"))
                }
                running--
                stopIfIdle()
            }
        }
        handler.postDelayed(timeout, TIMEOUT_MS)
        GeofenceManager.checkLocation(this, highAccuracy = alarm.radiusMeters < 1000) { loc ->
            if (done) return@checkLocation
            done = true
            handler.removeCallbacks(timeout)
            val fresh = AlarmRepository.get(id)
            if (fresh != null) {
                if (loc == null) {
                    AlarmRepository.upsert(
                        fresh.copy(lastCheckAt = System.currentTimeMillis(), locError = "Posizione non disponibile: la Posizione è attiva?"),
                    )
                } else {
                    val dist = GeofenceManager.distance(fresh, loc.latitude, loc.longitude)
                    // tolleranza: aggiungiamo la precisione del fix, fino a 200 m
                    val inside = dist <= fresh.radiusMeters + loc.accuracy.coerceAtMost(200f)
                    val atTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()
                    val arrived = !fresh.locInside || LocationSchedule.isFirstCheckOfDay(fresh, atTime)
                    LocationRinger.handle(this, fresh.copy(locError = null), inside, arrived, dist)
                }
            }
            running--
            stopIfIdle()
        }
        return START_NOT_STICKY
    }

    private fun stopIfIdle() {
        if (running <= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Controllo posizione", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Breve notifica mentre la sveglia a luogo controlla dove sei"
                    setShowBadge(false)
                },
            )
        }
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle("Sveglia Loop")
            .setContentText("Controllo posizione…")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
