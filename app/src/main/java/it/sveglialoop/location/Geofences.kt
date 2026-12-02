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
import android.location.Location
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.GeofenceStatusCodes
import com.google.android.gms.location.CurrentLocationRequest
import it.sveglialoop.alarm.AlarmScheduler
import it.sveglialoop.alarm.AlarmService
import it.sveglialoop.model.LocCheck
import it.sveglialoop.model.LocationSchedule
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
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
        if (!hasPermission(context)) {
            setError(alarm.id, "Permesso posizione \"Consenti sempre\" mancante")
            return
        }
        val fence = Geofence.Builder()
            .setRequestId(alarm.id.toString())
            .setCircularRegion(lat, lng, alarm.radiusMeters.coerceAtLeast(100).toFloat())
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setNotificationResponsiveness(30_000)
            .build()
        // Avviso iniziale: se sei già nella zona suona subito (secondo la regola "quante volte").
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(fence)
            .build()
        try {
            LocationServices.getGeofencingClient(context).addGeofences(request, pending(context))
                .addOnSuccessListener { setError(alarm.id, null) }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Registrazione zona fallita", e)
                    val code = (e as? ApiException)?.statusCode
                    setError(
                        alarm.id,
                        if (code == GeofenceStatusCodes.GEOFENCE_NOT_AVAILABLE)
                            "Zona non attivabile: attiva la Posizione e \"Precisione della posizione Google\""
                        else "Zona non attivabile (${code ?: e.javaClass.simpleName})",
                    )
                }
        } catch (e: Exception) {
            Log.w(TAG, "Registrazione zona fallita", e)
            setError(alarm.id, "Zona non attivabile: ${e.javaClass.simpleName}")
        }
    }

    private fun setError(id: Int, error: String?) {
        val a = AlarmRepository.get(id) ?: return
        if (a.locError != error) AlarmRepository.upsert(a.copy(locError = error))
    }

    fun distance(alarm: Alarm, lat: Double, lng: Double): Float {
        val d = FloatArray(1)
        Location.distanceBetween(alarm.lat ?: 0.0, alarm.lng ?: 0.0, lat, lng, d)
        return d[0]
    }

    fun remove(context: Context, id: Int) {
        try {
            LocationServices.getGeofencingClient(context).removeGeofences(listOf(id.toString()))
        } catch (e: Exception) {
            Log.w(TAG, "Rimozione zona fallita", e)
        }
    }

    /** Posizione per i controlli in background (accetta un fix recente fino a 5 minuti). */
    @SuppressLint("MissingPermission")
    fun checkLocation(context: Context, highAccuracy: Boolean, onResult: (Location?) -> Unit) {
        if (!hasForeground(context)) return onResult(null)
        val request = CurrentLocationRequest.Builder()
            .setPriority(if (highAccuracy) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setDurationMillis(45_000)
            .setMaxUpdateAgeMillis(2 * 60_000)
            .build()
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(request, null)
                .addOnCompleteListener { t -> onResult(if (t.isSuccessful) t.result else null) }
        } catch (e: Exception) {
            onResult(null)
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

/** Decide se far suonare una sveglia a luogo e aggiorna lo stato. */
object LocationRinger {
    fun handle(context: Context, alarm: Alarm, inside: Boolean, arrived: Boolean, distance: Float?) {
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val today = LocalDate.now(zone)
        val lastDate = alarm.lastLocationFire?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }
        val ring = LocationSchedule.shouldRing(alarm, inside, arrived, today, lastDate)
        AlarmRepository.upsert(
            alarm.copy(
                locInside = inside,
                lastLocationFire = if (ring) now else alarm.lastLocationFire,
                lastCheckAt = now,
                lastDistance = distance?.toInt() ?: alarm.lastDistance,
            ),
        )
        if (ring) ContextCompat.startForegroundService(context, AlarmService.ringIntent(context, alarm.id, now))
    }
}

/** Google Play Services ci avvisa quando entri (o esci) da una zona. */
class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return
        AlarmRepository.init(context)
        val now = System.currentTimeMillis()
        val where = event.triggeringLocation
        event.triggeringGeofences.orEmpty().forEach { fence ->
            val id = fence.requestId.toIntOrNull() ?: return@forEach
            val alarm = AlarmRepository.get(id)
            if (alarm == null || !alarm.enabled || alarm.type != AlarmType.LOCATION || alarm.locCheck != LocCheck.GEOFENCE) {
                GeofenceManager.remove(context, id)
                return@forEach
            }
            val dist = where?.let { GeofenceManager.distance(alarm, it.latitude, it.longitude) }
            when (event.geofenceTransition) {
                Geofence.GEOFENCE_TRANSITION_EXIT ->
                    AlarmRepository.upsert(
                        alarm.copy(locInside = false, lastCheckAt = now, lastDistance = dist?.toInt() ?: alarm.lastDistance),
                    )
                Geofence.GEOFENCE_TRANSITION_ENTER -> {
                    val active = LocationSchedule.isActive(alarm, LocalDateTime.now())
                    val cooling = alarm.lastLocationFire?.let { now - it < GeofenceManager.COOLDOWN_MS } == true
                    if (!active || cooling) {
                        // fuori fascia: ricordiamo che sei dentro, ma non suona
                        AlarmRepository.upsert(alarm.copy(locInside = true, lastCheckAt = now, lastDistance = dist?.toInt()))
                    } else {
                        LocationRinger.handle(context, alarm, inside = true, arrived = !alarm.locInside, distance = dist)
                    }
                }
            }
        }
    }
}

/** Ora del controllo programmato: avvia il servizio che legge la posizione. */
class LocationCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmScheduler.ACTION_CHECK) return
        AlarmRepository.init(context)
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, System.currentTimeMillis())
        val alarm = AlarmRepository.get(id) ?: return
        if (!alarm.enabled || alarm.type != AlarmType.LOCATION) return
        // Subito il prossimo controllo, così la catena non si interrompe.
        AlarmScheduler.scheduleCheck(context, alarm)
        val atTime = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDateTime()
        if (!LocationSchedule.isActive(alarm, atTime)) return
        if (!GeofenceManager.hasPermission(context)) {
            AlarmRepository.upsert(alarm.copy(locError = "Permesso posizione \"Consenti sempre\" mancante", lastCheckAt = at))
            return
        }
        try {
            ContextCompat.startForegroundService(context, LocationCheckService.intent(context, id, at))
        } catch (e: Exception) {
            AlarmRepository.upsert(alarm.copy(locError = "Controllo non avviato: ${e.javaClass.simpleName}", lastCheckAt = at))
        }
    }
}
