package it.sveglialoop.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import it.sveglialoop.R
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import it.sveglialoop.model.Describe
import it.sveglialoop.ui.RingActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Ringing(
    val alarmId: Int,
    val triggerAt: Long,
    val label: String,
    val time: String,
    val notes: String = "",
    val whatsApp: Boolean = false,
)

/** Servizio in primo piano che fa suonare la sveglia finché non viene spenta. */
class AlarmService : Service() {

    companion object {
        private const val TAG = "AlarmService"
        const val ACTION_RING = "it.sveglialoop.RING"
        const val CHANNEL_ID = "sveglia_suoneria"
        private const val NOTIFICATION_ID = 4242
        private const val AUTO_STOP_MS = 10 * 60_000L

        private val _ringing = MutableStateFlow<Ringing?>(null)
        val ringing: StateFlow<Ringing?> = _ringing

        fun ringIntent(context: Context, id: Int, at: Long) =
            Intent(context, AlarmService::class.java)
                .setAction(ACTION_RING)
                .putExtra(AlarmScheduler.EXTRA_ID, id)
                .putExtra(AlarmScheduler.EXTRA_AT, at)

        fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(CHANNEL_ID, "Sveglie che suonano", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Mostra la sveglia a schermo intero quando suona"
                setSound(null, null) // il suono lo gestisce il servizio
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
    }

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { stopSelf() }
    private var fadeStart = 0L
    private var fadeMs = 0L
    private val fadeStep = object : Runnable {
        override fun run() {
            val p = player ?: return
            val progress = ((System.currentTimeMillis() - fadeStart).toFloat() / fadeMs).coerceIn(0f, 1f)
            // curva quadratica: all'orecchio la salita sembra più regolare
            val v = (0.02f + 0.98f * progress * progress).coerceAtMost(1f)
            p.setVolume(v, v)
            if (progress < 1f) handler.postDelayed(this, 200)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action != ACTION_RING) {
            stopSelf()
            return START_NOT_STICKY
        }
        AlarmRepository.init(this)
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, System.currentTimeMillis())
        val alarm = AlarmRepository.get(id) ?: Alarm(id = id, label = "Sveglia")

        val isPlace = alarm.type == AlarmType.LOCATION
        val nowTime = java.time.LocalTime.now()
        val ring = Ringing(
            alarmId = id,
            triggerAt = at,
            label = alarm.label.ifBlank { if (isPlace) "Sei arrivato" else "Sveglia" },
            time = if (isPlace) "%02d:%02d".format(nowTime.hour, nowTime.minute) else Describe.time(alarm),
            notes = listOfNotNull(
                if (isPlace) "📍 Entro ${Describe.radius(alarm.radiusMeters)} da ${alarm.placeName ?: "luogo"}" else null,
                alarm.notes.trim().takeIf { it.isNotEmpty() },
            ).joinToString("\n"),
            whatsApp = alarm.waEnabled,
        )
        _ringing.value = ring
        ensureChannel(this)
        val notification = buildNotification(ring)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()
        stopSound()
        startSound(alarm)
        AlarmActions.onFired(this, id)

        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, AUTO_STOP_MS)
        return START_NOT_STICKY
    }

    private fun buildNotification(ring: Ringing): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val full = PendingIntent.getActivity(
            this, 0, Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags,
        )
        fun action(action: String, code: Int) = PendingIntent.getBroadcast(
            this, code,
            Intent(this, RingActionReceiver::class.java)
                .setAction(action)
                .putExtra(AlarmScheduler.EXTRA_ID, ring.alarmId)
                .putExtra(AlarmScheduler.EXTRA_AT, ring.triggerAt),
            flags,
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle("${ring.time} · ${ring.label}")
            .setContentText(ring.notes.ifEmpty { "La sveglia sta suonando" })
            .setStyle(Notification.BigTextStyle().bigText(ring.notes.ifEmpty { "La sveglia sta suonando" }))
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(full)
            .setFullScreenIntent(full, true)
            .addAction(Notification.Action.Builder(null, "Spegni", action(RingActionReceiver.ACTION_DISMISS, 1)).build())
            .addAction(Notification.Action.Builder(null, "Riaziona domani", action(RingActionReceiver.ACTION_TOMORROW, 2)).build())
        if (ring.whatsApp) {
            val wa = PendingIntent.getActivity(
                this, 3,
                Intent(this, WhatsAppLaunchActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(AlarmScheduler.EXTRA_ID, ring.alarmId),
                flags,
            )
            builder.addAction(Notification.Action.Builder(null, "WhatsApp", wa).build())
        }
        return builder.build()
    }

    private fun startSound(alarm: Alarm) {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val candidates = listOfNotNull(
            alarm.ringtoneUri?.let { Uri.parse(it) },
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            Settings.System.DEFAULT_ALARM_ALERT_URI,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
        )
        for (uri in candidates) {
            try {
                player = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                    if (alarm.fadeSeconds > 0) setVolume(0.02f, 0.02f)
                    start()
                }
                if (alarm.fadeSeconds > 0) {
                    fadeStart = System.currentTimeMillis()
                    fadeMs = alarm.fadeSeconds.coerceIn(1, 60) * 1000L
                    handler.removeCallbacks(fadeStep)
                    handler.post(fadeStep)
                }
                break
            } catch (e: Exception) {
                Log.w(TAG, "Suoneria non riproducibile: $uri", e)
                player?.release()
                player = null
            }
        }
        if (alarm.vibrate) {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Vibrator::class.java)
            }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0))
        }
    }

    private fun stopSound() {
        handler.removeCallbacks(fadeStep)
        player?.runCatching { stop() }
        player?.release()
        player = null
        vibrator?.cancel()
        vibrator = null
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SvegliaLoop:ring")
            .apply { acquire(AUTO_STOP_MS + 60_000L) }
    }

    override fun onDestroy() {
        handler.removeCallbacks(autoStop)
        stopSound()
        wakeLock?.takeIf { it.isHeld }?.release()
        _ringing.value = null
        super.onDestroy()
    }
}
