package it.sveglialoop.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import it.sveglialoop.location.GeofenceManager
import it.sveglialoop.model.LocCheck
import it.sveglialoop.model.LocDayRule
import it.sveglialoop.model.LocRepeat
import it.sveglialoop.model.LocationSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import it.sveglialoop.location.Place
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.Describe
import kotlin.math.roundToInt

/** Raggi selezionabili, in metri. */
private val RADII = listOf(100, 200, 300, 500, 750, 1000, 1500, 2000, 3000, 5000, 10_000, 20_000, 50_000)

@Composable
fun LocationSection(draft: Alarm, onChange: (Alarm) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var message by remember { mutableStateOf<String?>(null) }
    var askBackground by remember { mutableStateOf(false) }
    var verify by remember { mutableStateOf<String?>(null) }
    var permTick by remember { mutableIntStateOf(0) }

    fun choose(p: Place) {
        onChange(draft.copy(lat = p.lat, lng = p.lng, placeName = p.name))
        results = emptyList()
        message = null
    }

    val backgroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    val foregroundLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permTick++
        if (GeofenceManager.hasForeground(context) && !GeofenceManager.hasBackground(context)) askBackground = true
    }
    fun requestPermissions() {
        if (!GeofenceManager.hasForeground(context)) {
            foregroundLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        } else if (!GeofenceManager.hasBackground(context)) {
            askBackground = true
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Permessi
        val granted = permTick.let { GeofenceManager.hasPermission(context) }
        if (!granted) {
            Card(
                onClick = { requestPermissions() },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Text(
                    "Serve l'accesso alla posizione \"Consenti sempre\" per far suonare la sveglia anche ad app chiusa. Tocca qui.",
                    Modifier.padding(16.dp),
                )
            }
        }

        // Luogo scelto
        Text(
            "Luogo: " + (draft.placeName ?: "non ancora scelto"),
            style = MaterialTheme.typography.titleMedium,
        )
        if (draft.lat != null && draft.lng != null) {
            TextButton(onClick = {
                val uri = Uri.parse("geo:${draft.lat},${draft.lng}?q=${draft.lat},${draft.lng}(" + Uri.encode(draft.placeName ?: "Sveglia") + ")")
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            }) { Text("Vedi sulla mappa (%.5f, %.5f)".format(draft.lat, draft.lng)) }
            OutlinedButton(onClick = {
                if (!GeofenceManager.hasForeground(context)) requestPermissions()
                else {
                    verify = "Rilevo la posizione…"
                    GeofenceManager.checkLocation(context, highAccuracy = true) { loc ->
                        verify = if (loc == null) {
                            "Posizione non disponibile: controlla che la Posizione del telefono sia attiva."
                        } else {
                            val d = GeofenceManager.distance(draft, loc.latitude, loc.longitude).toInt()
                            val inside = d <= draft.radiusMeters + loc.accuracy.coerceAtMost(200f)
                            "Sei a ${Describe.radius(d)} dal luogo (precisione ±${loc.accuracy.toInt()} m): " +
                                if (inside) "DENTRO la zona ✅" else "FUORI dalla zona"
                        }
                    }
                }
            }) { Text("Verifica ora dove sono") }
            verify?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }

        // Ricerca
        fun doSearch() {
            if (query.isBlank()) return
            message = "Cerco…"
            GeofenceManager.search(context, query) { list ->
                results = list
                message = if (list.isEmpty()) "Nessun risultato. Prova con via, numero e città." else null
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Cerca indirizzo o luogo") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { doSearch() }),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { doSearch() }) { Text("Cerca") }
            OutlinedButton(onClick = {
                if (!GeofenceManager.hasForeground(context)) requestPermissions()
                else {
                    message = "Rilevo la posizione…"
                    GeofenceManager.currentPlace(context) { p ->
                        if (p != null) choose(p) else message = "Posizione non disponibile. Attiva la localizzazione."
                    }
                }
            }) { Text("Usa la mia posizione") }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        results.forEach { p ->
            Card(onClick = { choose(p) }, modifier = Modifier.fillMaxWidth()) {
                Text(p.name, Modifier.padding(12.dp))
            }
        }

        // Raggio
        val index = RADII.indexOfFirst { it >= draft.radiusMeters }.let { if (it < 0) RADII.lastIndex else it }
        Text("Raggio: " + Describe.radius(RADII[index]), style = MaterialTheme.typography.titleMedium)
        Slider(
            value = index.toFloat(),
            onValueChange = { onChange(draft.copy(radiusMeters = RADII[it.roundToInt().coerceIn(0, RADII.lastIndex)])) },
            valueRange = 0f..RADII.lastIndex.toFloat(),
            steps = RADII.size - 2,
        )

        HorizontalDivider()
        ScheduleSection(draft, onChange)
    }

    if (askBackground) {
        AlertDialog(
            onDismissRequest = { askBackground = false },
            title = { Text("Posizione sempre attiva") },
            text = {
                Text(
                    "Per far suonare la sveglia quando arrivi, anche con l'app chiusa, nella pagina che si apre scegli " +
                        "\"Consenti sempre\" (o \"Consenti sempre\" in Autorizzazioni → Posizione).",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    askBackground = false
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        backgroundLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    }
                }) { Text("Continua") }
            },
            dismissButton = {
                TextButton(onClick = {
                    askBackground = false
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                    )
                }) { Text("Apri impostazioni") }
            },
        )
    }
}

private val INTERVALS = listOf(0, 10, 15, 30, 60, 120, 180, 240, 360)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleSection(draft: Alarm, onChange: (Alarm) -> Unit) {
    val context = LocalContext.current
    var navTick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) navTick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Quando controllare", style = MaterialTheme.typography.titleLarge)

        // Come
        Text("Come", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.locCheck == LocCheck.GEOFENCE,
                onClick = {
                    onChange(
                        draft.copy(
                            locCheck = LocCheck.GEOFENCE,
                            locRepeat = if (draft.locRepeat == LocRepeat.EVERY_CHECK) LocRepeat.EVERY_ARRIVAL else draft.locRepeat,
                        ),
                    )
                },
                label = { Text("Appena arrivo") },
            )
            FilterChip(
                selected = draft.locCheck == LocCheck.INTERVAL,
                onClick = { onChange(draft.copy(locCheck = LocCheck.INTERVAL)) },
                label = { Text("A intervalli regolari") },
            )
        }

        // Giorni
        Text("In quali giorni", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                LocDayRule.ALWAYS to "Ogni giorno",
                LocDayRule.WEEKDAYS to "Giorni della settimana",
                LocDayRule.MONTH_DAYS to "Giorni del mese",
                LocDayRule.DATE to "Una data",
            ).forEach { (rule, name) ->
                FilterChip(
                    selected = draft.locDayRule == rule,
                    onClick = {
                        onChange(
                            draft.copy(
                                locDayRule = rule,
                                date = if (rule == LocDayRule.DATE) draft.date ?: LocalDate.now() else draft.date,
                            ),
                        )
                    },
                    label = { Text(name) },
                )
            }
        }
        when (draft.locDayRule) {
            LocDayRule.ALWAYS -> Unit
            LocDayRule.WEEKDAYS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                DayOfWeek.entries.forEach { d ->
                    FilterChip(
                        selected = d in draft.days,
                        onClick = { onChange(draft.copy(days = if (d in draft.days) draft.days - d else draft.days + d)) },
                        label = { Text(Describe.dayShort(d).take(2)) },
                    )
                }
            }
            LocDayRule.MONTH_DAYS -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..31).forEach { n ->
                        FilterChip(
                            selected = n in draft.locMonthDays,
                            onClick = {
                                onChange(draft.copy(locMonthDays = if (n in draft.locMonthDays) draft.locMonthDays - n else draft.locMonthDays + n))
                            },
                            label = { Text("$n") },
                        )
                    }
                    FilterChip(
                        selected = draft.lastDayOfMonth,
                        onClick = { onChange(draft.copy(lastDayOfMonth = !draft.lastDayOfMonth)) },
                        label = { Text("Ultimo giorno") },
                    )
                }
                DayOptions(draft, showLastDaySwitch = false, onChange = onChange)
            }
            LocDayRule.DATE -> OutlinedButton(onClick = {
                val d = draft.date ?: LocalDate.now()
                DatePickerDialog(context, { _, y, m, day -> onChange(draft.copy(date = LocalDate.of(y, m + 1, day))) }, d.year, d.monthValue - 1, d.dayOfMonth)
                    .apply { datePicker.minDate = System.currentTimeMillis() - 1000 }
                    .show()
            }) { Text(draft.date?.format(Describe.dateFmt) ?: "Scegli data") }
        }
        if (draft.locDayRule == LocDayRule.DATE) {
            DayOptions(draft, showLastDaySwitch = true, onChange = onChange)
            if (draft.lastDayOfMonth || draft.nearestWeekday != null) {
                Text(Describe.dateText(draft), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
        }

        // Orari
        Text("In quali orari", style = MaterialTheme.typography.titleMedium)
        val allDay = LocationSchedule.isAllDay(draft)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Tutto il giorno", Modifier.weight(1f))
            Switch(
                checked = allDay,
                onCheckedChange = { on ->
                    onChange(if (on) draft.copy(windowStart = 0, windowEnd = 1440) else draft.copy(windowStart = 8 * 60, windowEnd = 20 * 60))
                },
            )
        }
        if (!allDay) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Dalle")
                OutlinedButton(onClick = {
                    TimePickerDialog(context, { _, h, m -> onChange(draft.copy(windowStart = h * 60 + m)) },
                        draft.windowStart / 60, draft.windowStart % 60, true).show()
                }) { Text(Describe.minutes(draft.windowStart)) }
                Text("alle")
                OutlinedButton(onClick = {
                    val e = draft.windowEnd.coerceAtMost(1439)
                    TimePickerDialog(context, { _, h, m -> onChange(draft.copy(windowEnd = h * 60 + m)) }, e / 60, e % 60, true).show()
                }) { Text(Describe.minutes(draft.windowEnd)) }
            }
            if (draft.windowEnd <= draft.windowStart) {
                Text("L'orario di fine deve essere dopo quello di inizio.", color = MaterialTheme.colorScheme.error)
            }
        }

        // Frequenza
        if (draft.locCheck == LocCheck.INTERVAL) {
            Text("Ogni quanto controllare", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                INTERVALS.forEach { m ->
                    FilterChip(
                        selected = draft.intervalMinutes == m,
                        onClick = { onChange(draft.copy(intervalMinutes = m)) },
                        label = {
                            Text(
                                when {
                                    m == 0 -> "Solo a inizio fascia"
                                    m < 60 -> "$m min"
                                    m == 60 -> "1 ora"
                                    else -> "${m / 60} ore"
                                },
                            )
                        },
                    )
                }
            }
            val next = LocationSchedule.nextCheck(draft, LocalDateTime.now())
            Text(
                next?.let { "Primo controllo: " + it.format(Describe.longFmt) } ?: "Nessun controllo previsto con queste impostazioni.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        // Quante volte
        Text("Quante volte suonare", style = MaterialTheme.typography.titleMedium)
        val repeats = buildList {
            add(LocRepeat.EVERY_ARRIVAL to "Ogni volta che arrivo")
            add(LocRepeat.ONCE_PER_DAY to "Una volta al giorno")
            if (draft.locCheck == LocCheck.INTERVAL) add(LocRepeat.EVERY_CHECK to "A ogni controllo")
            add(LocRepeat.ONCE to "Solo la prima volta")
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeats.forEach { (r, name) ->
                FilterChip(selected = draft.locRepeat == r, onClick = { onChange(draft.copy(locRepeat = r)) }, label = { Text(name) })
            }
        }
        Text(
            if (draft.locCheck == LocCheck.GEOFENCE)
                "Suona quando sei nella zona durante i giorni e gli orari scelti, anche se ci sei già quando salvi. " +
                    "Con il telefono in standby può arrivare con qualche minuto di ritardo."
            else
                "A ogni controllo l'app legge la posizione: se sei nella zona, suona secondo la regola scelta. " +
                    "Controlli più frequenti consumano un po' più batteria.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
