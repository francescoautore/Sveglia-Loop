# ⏰ Sveglia Loop

Un'app sveglia per Android che si sincronizza con Google Calendar e programma sveglie anche a mesi o anni di distanza.

## Cosa fa

- **Sveglia classica**: un orario, con i giorni della settimana in cui ripeterla (se non scegli nessun giorno suona una volta sola).
- **Sveglia a una data**: giorno e ora precisi, anche tra mesi o anni.
- **Ogni N mesi**: a partire da una data, suona ogni N mesi in un giorno del mese a tua scelta (es. *ogni 3 mesi il 15, dal 1° dicembre 2026*). Se scegli il 29, il 30 o il 31, nei mesi più corti suona l'ultimo giorno del mese.
- **📍 Sveglia a luogo**: suona quando entri nel raggio scelto (da 100 m a 50 km) attorno a un luogo, **solo la prima volta** oppure **ogni volta** che arrivi. Il luogo si cerca per indirizzo, con le coordinate (es. `45.4642, 9.19`) o con *Usa la mia posizione*. Usa le geofence di Google Play Services, che consumano poca batteria. Serve il permesso di posizione "Consenti sempre".
  - **Quando controllare**: giorni (ogni giorno, giorni della settimana, giorni del mese o una data), fascia oraria (es. 08:00–12:00) e modo: *appena arrivo* oppure *a intervalli regolari* (10 min, 15 min, 30 min, 1–6 ore o solo a inizio fascia).
  - **Quante volte**: ogni volta che arrivi, una volta al giorno, a ogni controllo o solo la prima volta.
- **Ultimo giorno del mese e giorno della settimana più vicino**: nelle sveglie a data, "ogni N mesi" e a luogo (giorni del mese o data) puoi scegliere l'ultimo giorno del mese e/o spostare la sveglia al giorno della settimana più vicino (es. *il 14, lunedì più vicino* → l'11 se il 14 è giovedì, il 15 se è domenica).
- **Google Calendar**: con un interruttore la sveglia diventa un evento (anche ricorrente) nel calendario Google che hai sul telefono. Se modifichi la sveglia, si aggiorna anche l'evento; se la disattivi o la elimini, l'evento sparisce.
- **Data e ora insieme**: quando scegli il giorno (sveglia a data o "ogni N mesi") si apre subito anche la scelta dell'orario.
- **Suoneria a scelta** per ogni sveglia: una delle suonerie del telefono oppure un file audio qualsiasi. La vibrazione si può attivare o disattivare.
- **Sfumatura del volume** da 0 a 60 secondi: il volume parte basso e sale dolcemente.
- **Note**: informazioni extra che compaiono nell'evento di Google Calendar e sullo schermo quando la sveglia suona.
- **WhatsApp**: quando suona, il pulsante *Spegni e invia WhatsApp* apre la chat con il messaggio già scritto: a un contatto (anche a te stesso) oppure a una chat o un gruppo che scegli al momento. Basta premere Invia: WhatsApp non permette alle app di inviare messaggi da sole.
- **Più sveglie insieme**: ognuna si può attivare, disattivare, modificare o eliminare.
- **Quando suona**: lo schermo si accende anche se il telefono è bloccato e hai due pulsanti, **Spegni** e **Rinvia a domani** (suona di nuovo domani alla stessa ora). Gli stessi pulsanti ci sono anche nella notifica.
- Le sveglie restano programmate dopo un riavvio del telefono o un cambio di fuso orario.

## Installazione sul telefono

1. Dal telefono apri l'ultima versione: <https://github.com/francescoautore/Sveglia-Loop/releases/latest/download/SvegliaLoop.apk>
2. Apri il file scaricato e, se Android lo chiede, consenti l'installazione da questa fonte.
3. Al primo avvio consenti le **notifiche**. Se l'app mostra un avviso rosso, toccalo e attiva **Sveglie e promemoria** e/o le **notifiche a schermo intero**.
4. Per usare Google Calendar, accendi *Aggiungi a Google Calendar* in una sveglia e consenti l'accesso al calendario. Devi avere l'account Google configurato sul telefono.

Richiede Android 8.0 o versioni successive. Ogni push su `main` compila un nuovo APK (GitHub Actions → *Releases*). Il nuovo APK si installa sopra quello vecchio senza perdere le sveglie.

## Sviluppo

- Kotlin + Jetpack Compose (Material 3), nessun server: i dati sono salvati sul telefono.
- `AlarmManager.setAlarmClock` per sveglie esatte anche in risparmio energetico.
- Google Calendar tramite `CalendarContract`: gli eventi vengono scritti nel calendario dell'account Google sul dispositivo, che Android sincronizza da solo. Non serve nessuna chiave API.

```
app/src/main/java/it/sveglialoop/
├── model/      Alarm, Recurrence (calcolo prossime sveglie, RRULE), Describe
├── data/       AlarmRepository (salvataggio JSON)
├── alarm/      AlarmScheduler, AlarmActions, AlarmService (suoneria), receiver
├── calendar/   CalendarSync (Google Calendar)
└── ui/         MainActivity (lista), EditAlarmScreen, RingActivity
```

Compilazione locale: `./gradlew assembleDebug`. Test: `./gradlew testDebugUnitTest`.
