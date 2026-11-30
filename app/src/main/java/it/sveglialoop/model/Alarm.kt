package it.sveglialoop.model

import java.time.DayOfWeek
import java.time.LocalDate

enum class AlarmType {
    /** Sveglia classica: un orario, con giorni della settimana opzionali (nessun giorno = una volta sola). */
    CLASSIC,

    /** Sveglia in una data precisa, anche tra mesi o anni. */
    DATE,

    /** A partire da una data, ogni N mesi in un giorno specifico del mese. */
    MONTHLY,

    /** Suona quando entri nel raggio di un luogo (una volta o ogni volta). */
    LOCATION,
}

data class Alarm(
    val id: Int = 0,
    val label: String = "",
    val type: AlarmType = AlarmType.CLASSIC,
    val hour: Int = 7,
    val minute: Int = 0,
    /** CLASSIC: giorni di ripetizione. */
    val days: Set<DayOfWeek> = emptySet(),
    /** DATE: giorno della sveglia. MONTHLY: data di inizio. CLASSIC senza giorni: giorno calcolato al salvataggio. */
    val date: LocalDate? = null,
    /** MONTHLY: ogni quanti mesi. */
    val intervalMonths: Int = 1,
    /** MONTHLY: giorno del mese (1-31; nei mesi più corti si usa l'ultimo giorno). */
    val dayOfMonth: Int = 1,
    val enabled: Boolean = true,
    val ringtoneUri: String? = null,
    val ringtoneName: String? = null,
    val vibrate: Boolean = true,
    /** Secondi in cui il volume sale da zero al massimo (0-60). */
    val fadeSeconds: Int = 0,
    /** Informazioni extra: mostrate sul calendario e quando suona. */
    val notes: String = "",
    /** Messaggio WhatsApp da inviare quando suona. */
    val waEnabled: Boolean = false,
    /** Numero del contatto; null = si sceglie chat o gruppo al momento. */
    val waPhone: String? = null,
    val waName: String? = null,
    val waText: String = "",
    val syncCalendar: Boolean = false,
    val calendarId: Long? = null,
    val calendarEventId: Long? = null,
    /** Suono extra programmato con "Riaziona domani" (epoch millis). */
    val snoozeUntil: Long? = null,
    /** LOCATION: centro della zona. */
    val lat: Double? = null,
    val lng: Double? = null,
    val placeName: String? = null,
    val radiusMeters: Int = 1000,
    /** LOCATION: true = ogni volta che entri, false = solo la prima volta. */
    val locationRepeat: Boolean = true,
    val lastLocationFire: Long? = null,
) {
    val isRepeating: Boolean
        get() = (type == AlarmType.CLASSIC && days.isNotEmpty()) || type == AlarmType.MONTHLY ||
            (type == AlarmType.LOCATION && locationRepeat)
}
