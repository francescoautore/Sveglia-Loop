package it.sveglialoop.model

import java.time.DayOfWeek
import java.time.LocalDate

/** Sveglia a luogo: come si verifica la posizione. */
enum class LocCheck {
    /** Appena entri nella zona (geofence). */
    GEOFENCE,

    /** Controllo programmato a intervalli regolari. */
    INTERVAL,
}

/** Sveglia a luogo: in quali giorni è attiva. */
enum class LocDayRule { ALWAYS, WEEKDAYS, MONTH_DAYS, DATE }

/** Sveglia a luogo: quante volte suona. */
enum class LocRepeat {
    /** Solo la prima volta, poi si disattiva. */
    ONCE,

    /** Ogni volta che arrivi (eri fuori e ora sei dentro). */
    EVERY_ARRIVAL,

    /** Al massimo una volta al giorno. */
    ONCE_PER_DAY,

    /** A ogni controllo in cui sei nella zona. */
    EVERY_CHECK,
}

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
    /** Eventi aggiuntivi quando la ricorrenza non è esprimibile con una regola (es. "lunedì più vicino al 31"). */
    val calendarExtraIds: List<Long> = emptyList(),
    /** DATE, MONTHLY e luogo (giorni del mese / data): usa l'ultimo giorno del mese. */
    val lastDayOfMonth: Boolean = false,
    /** DATE, MONTHLY e luogo (giorni del mese / data): sposta al giorno della settimana più vicino. */
    val nearestWeekday: DayOfWeek? = null,
    /** Suono extra programmato con "Rinvia a domani" (epoch millis). */
    val snoozeUntil: Long? = null,
    /** LOCATION: centro della zona. */
    val lat: Double? = null,
    val lng: Double? = null,
    val placeName: String? = null,
    val radiusMeters: Int = 1000,
    val locRepeat: LocRepeat = LocRepeat.EVERY_ARRIVAL,
    val lastLocationFire: Long? = null,
    val locCheck: LocCheck = LocCheck.GEOFENCE,
    /** Giorni attivi: per WEEKDAYS si usa [days], per DATE si usa [date]. */
    val locDayRule: LocDayRule = LocDayRule.ALWAYS,
    val locMonthDays: Set<Int> = emptySet(),
    /** Fascia oraria attiva, in minuti dalla mezzanotte (fine = 1440 per "fino a mezzanotte"). */
    val windowStart: Int = 0,
    val windowEnd: Int = 1440,
    /** INTERVAL: minuti tra un controllo e l'altro (0 = solo all'inizio della fascia). */
    val intervalMinutes: Int = 60,
    /** Esito dell'ultimo controllo: eri nella zona? */
    val locInside: Boolean = false,
    /** Diagnostica: ora e distanza (m) dell'ultimo controllo, ultimo errore. */
    val lastCheckAt: Long? = null,
    val lastDistance: Int? = null,
    val locError: String? = null,
) {
    val isRepeating: Boolean
        get() = (type == AlarmType.CLASSIC && days.isNotEmpty()) || type == AlarmType.MONTHLY ||
            (type == AlarmType.LOCATION && locRepeat != LocRepeat.ONCE)
}
