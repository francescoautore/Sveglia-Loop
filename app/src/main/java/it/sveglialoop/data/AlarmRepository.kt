package it.sveglialoop.data

import android.content.Context
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import it.sveglialoop.model.LocCheck
import it.sveglialoop.model.LocDayRule
import it.sveglialoop.model.LocRepeat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

/** Archivio delle sveglie su file JSON, osservabile dalla UI. */
object AlarmRepository {
    private lateinit var file: File
    private val _alarms = MutableStateFlow<List<Alarm>>(emptyList())
    val alarms: StateFlow<List<Alarm>> = _alarms

    fun init(context: Context) = synchronized(this) {
        if (::file.isInitialized) return@synchronized
        file = File(context.applicationContext.filesDir, "alarms.json")
        _alarms.value = read()
    }

    fun all(): List<Alarm> = _alarms.value

    fun get(id: Int): Alarm? = _alarms.value.firstOrNull { it.id == id }

    fun upsert(alarm: Alarm): Alarm = synchronized(this) {
        val list = _alarms.value
        val saved = if (alarm.id == 0) alarm.copy(id = (list.maxOfOrNull { it.id } ?: 0) + 1) else alarm
        val updated = if (list.any { it.id == saved.id }) list.map { if (it.id == saved.id) saved else it }
        else list + saved
        write(updated)
        saved
    }

    fun delete(id: Int) = synchronized(this) {
        write(_alarms.value.filterNot { it.id == id })
    }

    private fun write(list: List<Alarm>) {
        val sorted = list.sortedWith(compareBy({ it.hour }, { it.minute }, { it.id }))
        val json = JSONArray().apply { sorted.forEach { put(it.toJson()) } }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(json.toString())
        if (!tmp.renameTo(file)) {
            file.writeText(json.toString())
            tmp.delete()
        }
        _alarms.value = sorted
    }

    private fun read(): List<Alarm> = try {
        if (!file.exists()) emptyList()
        else JSONArray(file.readText()).let { arr -> (0 until arr.length()).map { arr.getJSONObject(it).toAlarm() } }
    } catch (e: Exception) {
        emptyList()
    }

    private fun Alarm.toJson() = JSONObject().apply {
        put("id", id)
        put("label", label)
        put("type", type.name)
        put("hour", hour)
        put("minute", minute)
        put("days", JSONArray(days.map { it.value }))
        put("date", date?.toString())
        put("intervalMonths", intervalMonths)
        put("dayOfMonth", dayOfMonth)
        put("enabled", enabled)
        put("ringtoneUri", ringtoneUri)
        put("ringtoneName", ringtoneName)
        put("vibrate", vibrate)
        put("fadeSeconds", fadeSeconds)
        put("notes", notes)
        put("waEnabled", waEnabled)
        put("waPhone", waPhone)
        put("waName", waName)
        put("waText", waText)
        put("syncCalendar", syncCalendar)
        put("calendarId", calendarId)
        put("calendarEventId", calendarEventId)
        put("calendarExtraIds", JSONArray(calendarExtraIds))
        put("lastDayOfMonth", lastDayOfMonth)
        put("nearestWeekday", nearestWeekday?.value)
        put("snoozeUntil", snoozeUntil)
        put("lat", lat)
        put("lng", lng)
        put("placeName", placeName)
        put("radiusMeters", radiusMeters)
        put("locRepeat", locRepeat.name)
        put("locCheck", locCheck.name)
        put("locDayRule", locDayRule.name)
        put("locMonthDays", JSONArray(locMonthDays.toList()))
        put("windowStart", windowStart)
        put("windowEnd", windowEnd)
        put("intervalMinutes", intervalMinutes)
        put("locInside", locInside)
        put("lastCheckAt", lastCheckAt)
        put("lastDistance", lastDistance)
        put("locError", locError)
        put("lastLocationFire", lastLocationFire)
    }

    private fun JSONObject.optStringOrNull(key: String) = if (isNull(key)) null else optString(key)
    private fun JSONObject.optLongOrNull(key: String) = if (isNull(key)) null else optLong(key)

    private fun JSONObject.toAlarm(): Alarm {
        val daysArr = optJSONArray("days") ?: JSONArray()
        return Alarm(
            id = getInt("id"),
            label = optString("label", ""),
            type = runCatching { AlarmType.valueOf(getString("type")) }.getOrDefault(AlarmType.CLASSIC),
            hour = optInt("hour", 7),
            minute = optInt("minute", 0),
            days = (0 until daysArr.length()).map { DayOfWeek.of(daysArr.getInt(it)) }.toSet(),
            date = optStringOrNull("date")?.let { LocalDate.parse(it) },
            intervalMonths = optInt("intervalMonths", 1),
            dayOfMonth = optInt("dayOfMonth", 1),
            enabled = optBoolean("enabled", true),
            ringtoneUri = optStringOrNull("ringtoneUri"),
            ringtoneName = optStringOrNull("ringtoneName"),
            vibrate = optBoolean("vibrate", true),
            fadeSeconds = optInt("fadeSeconds", 0),
            notes = optString("notes", ""),
            waEnabled = optBoolean("waEnabled", false),
            waPhone = optStringOrNull("waPhone"),
            waName = optStringOrNull("waName"),
            waText = optString("waText", ""),
            syncCalendar = optBoolean("syncCalendar", false),
            calendarId = optLongOrNull("calendarId"),
            calendarEventId = optLongOrNull("calendarEventId"),
            calendarExtraIds = (optJSONArray("calendarExtraIds") ?: JSONArray()).let { arr -> (0 until arr.length()).map { arr.getLong(it) } },
            lastDayOfMonth = optBoolean("lastDayOfMonth", false),
            nearestWeekday = if (isNull("nearestWeekday")) null else DayOfWeek.of(optInt("nearestWeekday")),
            snoozeUntil = optLongOrNull("snoozeUntil"),
            lat = if (isNull("lat")) null else optDouble("lat"),
            lng = if (isNull("lng")) null else optDouble("lng"),
            placeName = optStringOrNull("placeName"),
            radiusMeters = optInt("radiusMeters", 1000),
            locRepeat = optStringOrNull("locRepeat")?.let { runCatching { LocRepeat.valueOf(it) }.getOrNull() }
                ?: if (optBoolean("locationRepeat", true)) LocRepeat.EVERY_ARRIVAL else LocRepeat.ONCE,
            locCheck = runCatching { LocCheck.valueOf(optString("locCheck")) }.getOrDefault(LocCheck.GEOFENCE),
            locDayRule = runCatching { LocDayRule.valueOf(optString("locDayRule")) }.getOrDefault(LocDayRule.ALWAYS),
            locMonthDays = (optJSONArray("locMonthDays") ?: JSONArray()).let { arr -> (0 until arr.length()).map { arr.getInt(it) }.toSet() },
            windowStart = optInt("windowStart", 0),
            windowEnd = optInt("windowEnd", 1440),
            intervalMinutes = optInt("intervalMinutes", 60),
            locInside = optBoolean("locInside", false),
            lastCheckAt = optLongOrNull("lastCheckAt"),
            lastDistance = if (isNull("lastDistance")) null else optInt("lastDistance"),
            locError = optStringOrNull("locError"),
            lastLocationFire = optLongOrNull("lastLocationFire"),
        )
    }
}
