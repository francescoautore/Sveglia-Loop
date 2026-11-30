package it.sveglialoop.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import it.sveglialoop.alarm.AlarmService
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import java.util.Locale
import kotlin.concurrent.thread

data class Place(val name: String, val lat: Double, val lng: Double)

/** Sveglie geolocalizzate con le Geofence di Google Play Services (basso consumo di batteria). */
object GeofenceManager {
    private const val TAG = "Geofences"
    const val ACTION_GEOFENCE = "it.sveglialoop.GEOFENCE"

    /** Dopo che è suonata, la stessa zona non risuona per 15 minuti (evita doppioni al confine). */
    const val COOLDOWN_MS = 15 * 60_000L

    fun hasForeground(context: Context) =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackground(context: Context) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            context.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasPermission(context: Context) = hasForeground(context) && hasBackground(context)

    private fun pending(context: Context): PendingIntent {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(
            context, 0, Intent(context, GeofenceReceiver::class.java).setAction(ACTION_GEOFENCE), flags,
        )
    }

    @SuppressLint("MissingPermission")
    fun register(context: Context, alarm: Alarm) {
        val lat = alarm.lat ?: return
        val lng = alarm.lng ?: return
        if (!hasPermission(context)) return
        val fence = Geofence.Builder()
            .setRequestId(alarm.id.toString())
            .setCircularRegion(lat, lng, alarm.radiusMeters.coerceAtLeast(100).toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
            .setNotificationResponsiveness(30_000)
            .build()
        // Nessun avviso iniziale: suona quando entri nella zona, non se ci sei già al salvataggio.
        val request = GeofencingRequest.Builder().setInitialTrigger(0).addGeofence(fence).build()
        try {
            LocationServices.getGeofencingClient(context).addGeofences(request, pending(context))
                .addOnFailureListener { Log.w(TAG, "Registrazione zona fallita", it) }
        } catch (e: Exception) {
            Log.w(TAG, "Registrazione zona fallita", e)
        }
    }

    fun remove(context: Context, id: Int) {
        try {
            LocationServices.getGeofencingClient(context).removeGeofences(listOf(id.toString()))
        } catch (e: Exception) {
            Log.w(TAG, "Rimozione zona fallita", e)
        }
    }

    @SuppressLint("MissingPermission")
    fun currentPlace(context: Context, onResult: (Place?) -> Unit) {
        if (!hasForeground(context)) return onResult(null)
        LocationServices.getFusedLocationProviderClient(context)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, CancellationTokenSource().token)
            .addOnSuccessListener { loc ->
                if (loc == null) onResult(null)
                else reverse(context, loc.latitude, loc.longitude) { name ->
                    onResult(Place(name ?: "Posizione attuale", loc.latitude, loc.longitude))
                }
            }
            .addOnFailureListener { onResult(null) }
    }

    private val coords = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*[,;\s]\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")

    /** Cerca un indirizzo o luogo; accetta anche coordinate "45.46, 9.19". */
    fun search(context: Context, query: String, onResult: (List<Place>) -> Unit) {
        coords.find(query)?.let { m ->
            val lat = m.groupValues[1].toDouble()
            val lng = m.groupValues[2].toDouble()
            if (lat in -90.0..90.0 && lng in -180.0..180.0) return onResult(listOf(Place(query.trim(), lat, lng)))
        }
        val main = Handler(Looper.getMainLooper())
        if (!Geocoder.isPresent()) return onResult(emptyList())
        val geocoder = Geocoder(context, Locale.ITALY)
        fun deliver(list: List<android.location.Address>?) {
            val places = list.orEmpty().map {
                Place(it.getAddressLine(0) ?: it.featureName ?: query, it.latitude, it.longitude)
            }
            main.post { onResult(places) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocationName(query, 5, object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<android.location.Address>) = deliver(addresses)
                override fun onError(errorMessage: String?) = deliver(null)
            })
        } else {
            thread {
                @Suppress("DEPRECATION")
                deliver(runCatching { geocoder.getFromLocationName(query, 5) }.getOrNull())
            }
        }
    }

    private fun reverse(context: Context, lat: Double, lng: Double, onResult: (String?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        if (!Geocoder.isPresent()) return onResult(null)
        val geocoder = Geocoder(context, Locale.ITALY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<android.location.Address>) {
                    main.post { onResult(addresses.firstOrNull()?.getAddressLine(0)) }
                }
                override fun onError(errorMessage: String?) {
                    main.post { onResult(null) }
                }
            })
        } else {
            thread {
                @Suppress("DEPRECATION")
                val name = runCatching { geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()?.getAddressLine(0) }.getOrNull()
                main.post { onResult(name) }
            }
        }
    }
}

/** Google Play Services ci avvisa quando entri in una zona: parte la sveglia. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError() || event.geofenceTransition != Geofence.GEOFENCE_TRANSITION_ENTER) return
        AlarmRepository.init(context)
        val now = System.currentTimeMillis()
        event.triggeringGeofences.orEmpty().forEach { fence ->
            val id = fence.requestId.toIntOrNull() ?: return@forEach
            val alarm = AlarmRepository.get(id)
            if (alarm == null || !alarm.enabled || alarm.type != AlarmType.LOCATION) {
                GeofenceManager.remove(context, id)
                return@forEach
            }
            if (alarm.lastLocationFire?.let { now - it < GeofenceManager.COOLDOWN_MS } == true) return@forEach
            AlarmRepository.upsert(alarm.copy(lastLocationFire = now))
            ContextCompat.startForegroundService(context, AlarmService.ringIntent(context, id, now))
        }
    }
}
