package it.sveglialoop.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import it.sveglialoop.alarm.AlarmActions
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.model.AlarmType

/**
 * Capisce quando sei in auto (riconoscimento attività di Google Play Services).
 * In auto — di solito con il navigatore acceso — le sveglie a luogo controllano ogni 10 minuti.
 */
object DrivingDetector {
    private const val TAG = "Driving"
    private const val PREFS = "driving"
    private const val KEY_DRIVING = "driving"
    private const val KEY_SINCE = "since"

    /** Oltre questo tempo senza conferme lo stato "in auto" scade (per sicurezza). */
    private const val MAX_DRIVE_MS = 6 * 60 * 60_000L

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    fun isDriving(context: Context): Boolean {
        if (!hasPermission(context)) return false
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getBoolean(KEY_DRIVING, false) &&
            System.currentTimeMillis() - p.getLong(KEY_SINCE, 0) < MAX_DRIVE_MS
    }

    internal fun setDriving(context: Context, driving: Boolean) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getBoolean(KEY_DRIVING, false) == driving) return
        p.edit().putBoolean(KEY_DRIVING, driving).putLong(KEY_SINCE, System.currentTimeMillis()).apply()
        AlarmActions.onNavigationChanged(context)
    }

    private fun pending(context: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(context, 1, Intent(context, DrivingReceiver::class.java), flags)
    }

    /** Attiva il riconoscimento solo se c'è almeno una sveglia a luogo che lo usa. */
    @SuppressLint("MissingPermission")
    fun sync(context: Context) {
        AlarmRepository.init(context)
        val needed = AlarmRepository.all().any { it.enabled && it.type == AlarmType.LOCATION && it.navBoost }
        val client = ActivityRecognition.getClient(context)
        try {
            if (needed && hasPermission(context)) {
                val transitions = listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT)
                    .map {
                        ActivityTransition.Builder()
                            .setActivityType(DetectedActivity.IN_VEHICLE)
                            .setActivityTransition(it)
                            .build()
                    }
                client.requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pending(context))
                    .addOnFailureListener { Log.w(TAG, "Riconoscimento attività non disponibile", it) }
            } else {
                client.removeActivityTransitionUpdates(pending(context))
                setDriving(context, false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Riconoscimento attività non disponibile", e)
        }
    }
}

class DrivingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        val last = ActivityTransitionResult.extractResult(intent)?.transitionEvents
            ?.lastOrNull { it.activityType == DetectedActivity.IN_VEHICLE } ?: return
        DrivingDetector.setDriving(context, last.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER)
    }
}
