package it.sveglialoop.ui

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import it.sveglialoop.alarm.AlarmActions
import it.sveglialoop.alarm.WhatsApp
import it.sveglialoop.calendar.CalendarInfo
import it.sveglialoop.calendar.CalendarSync
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import it.sveglialoop.model.Describe
import it.sveglialoop.model.LocDayRule
import it.sveglialoop.model.LocationSchedule
import it.sveglialoop.model.Recurrence
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditAlarmScreen(initial: Alarm, onDone: () -> Unit) {
    val context = LocalContext.current
    var draft by remember { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    var calendars by remember { mutableStateOf(CalendarSync.calendars(context)) }

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val uri = res.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
            draft = draft.copy(
                ringtoneUri = uri?.toString(),
                ringtoneName = uri?.let { RingtoneManager.getRingtone(context, it)?.getTitle(context) },
            )
        }
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            draft = draft.copy(ringtoneUri = uri.toString(), ringtoneName = displayName(context, uri))
        }
    }
    val contactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data
        if (res.resultCode == Activity.RESULT_OK && uri != null) {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                    null, null, null,
                )?.use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else null }
            }.getOrNull()?.let { (number, name) ->
                draft = draft.copy(waPhone = number, waName = name ?: number)
            }
        }
    }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        calendars = CalendarSync.calendars(context)
        if (CalendarSync.hasPermission(context)) {
            draft = draft.copy(syncCalendar = true, calendarId = draft.calendarId ?: calendars.firstOrNull()?.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (initial.id == 0) "Nuova sveglia" else "Modifica sveglia") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Indietro") }
                },
                actions = {
                    TextButton(onClick = {
                        val err = validate(draft)
                        if (err != null) error = err
                        else {
                            AlarmActions.save(context, draft.copy(enabled = true))
                            onDone()
                        }
                    }) { Text("Salva", fontWeight = FontWeight.Bold) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Orario (le sveglie a luogo non hanno orario)
            if (draft.type != AlarmType.LOCATION) TextButton(
                onClick = {
                    TimePickerDialog(context, { _, h, m -> draft = draft.copy(hour = h, minute = m) }, draft.hour, draft.minute, true).show()
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) { Text(Describe.time(draft), fontSize = 72.sp, fontWeight = FontWeight.Light) }

            OutlinedTextField(
                value = draft.label,
                onValueChange = { draft = draft.copy(label = it) },
                label = { Text("Nome (facoltativo)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            // Tipo
            val types = listOf(
                AlarmType.CLASSIC to "Classica",
                AlarmType.DATE to "Data e ora",
                AlarmType.MONTHLY to "Ogni N mesi",
                AlarmType.LOCATION to "📍 Luogo",
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                types.forEach { (type, name) ->
                    FilterChip(
                        selected = draft.type == type,
                        onClick = {
                            draft = draft.copy(
                                type = type,
                                date = if (type == AlarmType.CLASSIC || type == AlarmType.LOCATION) null
                                else draft.date ?: LocalDate.now(),
                                syncCalendar = draft.syncCalendar && type != AlarmType.LOCATION,
                                dayOfMonth = if (type == AlarmType.MONTHLY && initial.type != AlarmType.MONTHLY)
                                    (draft.date ?: LocalDate.now()).dayOfMonth else draft.dayOfMonth,
                            )
                        },
                        label = { Text(name) },
                    )
                }
            }

            when (draft.type) {
                AlarmType.CLASSIC -> {
                    Text("Ripeti (nessun giorno = una volta sola)", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEach { d ->
                            FilterChip(
                                selected = d in draft.days,
                                onClick = { draft = draft.copy(days = if (d in draft.days) draft.days - d else draft.days + d) },
                                label = { Text(Describe.dayShort(d).take(2)) },
                            )
                        }
                    }
                }

                AlarmType.DATE -> {
                    DateTimeRow("Giorno e ora", draft, onDate = { draft = draft.copy(date = it) }) { h, m ->
                        draft = draft.copy(hour = h, minute = m)
                    }
                    DayOptions(draft, showLastDaySwitch = true) { draft = it }
                    if (draft.lastDayOfMonth || draft.nearestWeekday != null) {
                        Text(Describe.dateText(draft), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }

                AlarmType.MONTHLY -> {
                    DateTimeRow(
                        "A partire dal",
                        draft,
                        onDate = { draft = draft.copy(date = it, dayOfMonth = it.dayOfMonth) },
                    ) { h, m -> draft = draft.copy(hour = h, minute = m) }
                    Stepper("Ogni quanti mesi", draft.intervalMonths, 1..120) { draft = draft.copy(intervalMonths = it) }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Ultimo giorno del mese", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(checked = draft.lastDayOfMonth, onCheckedChange = { draft = draft.copy(lastDayOfMonth = it) })
                    }
                    if (!draft.lastDayOfMonth) {
                        Stepper("Giorno del mese", draft.dayOfMonth, 1..31) { draft = draft.copy(dayOfMonth = it) }
                    }
                    DayOptions(draft, showLastDaySwitch = false) { draft = it }
                    if (!draft.lastDayOfMonth && draft.dayOfMonth > 28) {
                        Text(
                            "Nei mesi più corti suonerà l'ultimo giorno del mese.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                AlarmType.LOCATION -> LocationSection(draft) { draft = it }
            }

            // Anteprima prossime sveglie
            val preview = Recurrence.upcoming(previewAlarm(draft), LocalDateTime.now(), 4)
            if (preview.isNotEmpty()) {
                Column {
                    Text("Prossime sveglie", style = MaterialTheme.typography.labelLarge)
                    preview.forEach { Text("• " + it.format(Describe.longFmt), style = MaterialTheme.typography.bodyMedium) }
                }
            }

            HorizontalDivider()

            // Suoneria
            Text("Suoneria: " + (draft.ringtoneName ?: "predefinita"), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Scegli la suoneria")
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, draft.ringtoneUri?.let { Uri.parse(it) })
                    ringtoneLauncher.launch(intent)
                }) { Text("Suonerie del telefono") }
                OutlinedButton(onClick = { fileLauncher.launch(arrayOf("audio/*")) }) { Text("File audio") }
            }
            Column {
                Text(
                    "Sfumatura volume: " + if (draft.fadeSeconds == 0) "nessuna (subito al massimo)" else "${draft.fadeSeconds} s",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Slider(
                    value = draft.fadeSeconds.toFloat(),
                    onValueChange = { draft = draft.copy(fadeSeconds = it.roundToInt()) },
                    valueRange = 0f..60f,
                    steps = 11, // scatti da 5 secondi
                )
            }
            OutlinedTextField(
                value = draft.notes,
                onValueChange = { draft = draft.copy(notes = it) },
                label = { Text("Note (si vedono sul calendario e quando suona)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            SwitchRow("Vibrazione", draft.vibrate) { draft = draft.copy(vibrate = it) }

            HorizontalDivider()

            // WhatsApp
            SwitchRow("Messaggio WhatsApp quando suona", draft.waEnabled) { draft = draft.copy(waEnabled = it) }
            if (draft.waEnabled) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        draft.waName?.let { "A: $it" } ?: "A: scegli chat o gruppo al momento",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (draft.waPhone != null) {
                        TextButton(onClick = { draft = draft.copy(waPhone = null, waName = null) }) { Text("Togli") }
                    }
                    OutlinedButton(onClick = {
                        contactLauncher.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
                    }) { Text("Contatto") }
                }
                OutlinedTextField(
                    value = draft.waText,
                    onValueChange = { draft = draft.copy(waText = it) },
                    label = { Text("Testo del messaggio") },
                    placeholder = { Text(WhatsApp.defaultText(draft)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Per inviarlo a te stesso scegli il tuo numero; per un gruppo lascia vuoto il contatto. " +
                        "Quando suona tocchi \"Spegni e invia WhatsApp\": si apre la chat con il testo pronto e premi Invia.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            HorizontalDivider()

            // Google Calendar (non per le sveglie a luogo: non hanno un orario)
            if (draft.type != AlarmType.LOCATION) SwitchRow("Aggiungi a Google Calendar", draft.syncCalendar) { on ->
                if (!on) draft = draft.copy(syncCalendar = false)
                else if (CalendarSync.hasPermission(context)) {
                    calendars = CalendarSync.calendars(context)
                    draft = draft.copy(syncCalendar = true, calendarId = draft.calendarId ?: calendars.firstOrNull()?.id)
                } else {
                    calendarPermission.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                }
            }
            if (draft.syncCalendar && draft.type != AlarmType.LOCATION) {
                if (calendars.isEmpty()) {
                    Text(
                        "Nessun calendario trovato. Aggiungi il tuo account Google nelle impostazioni del telefono.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    CalendarPicker(calendars, draft.calendarId) { draft = draft.copy(calendarId = it) }
                }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Button(
                onClick = {
                    val err = validate(draft)
                    if (err != null) error = err
                    else {
                        AlarmActions.save(context, draft.copy(enabled = true))
                        onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            ) { Text("Salva sveglia") }
        }
    }
}

/** Per l'anteprima la sveglia "una volta" usa oggi o domani, come al salvataggio. */
private fun previewAlarm(a: Alarm): Alarm {
    if (a.type != AlarmType.CLASSIC || a.days.isNotEmpty()) return a
    val now = LocalDateTime.now()
    val today = now.toLocalDate().atTime(a.hour, a.minute)
    return a.copy(date = if (today.isAfter(now)) now.toLocalDate() else now.toLocalDate().plusDays(1))
}

private fun validate(a: Alarm): String? = when (a.type) {
    AlarmType.DATE ->
        if (a.date == null) "Scegli il giorno della sveglia."
        else if (Recurrence.effectiveDate(a)?.atTime(a.hour, a.minute)?.isAfter(LocalDateTime.now()) != true)
            "La data e l'ora devono essere nel futuro."
        else null
    AlarmType.MONTHLY -> if (a.date == null) "Scegli la data di inizio." else null
    AlarmType.CLASSIC -> null
    AlarmType.LOCATION -> when {
        a.lat == null || a.lng == null -> "Scegli il luogo: cerca un indirizzo o usa la tua posizione."
        a.locDayRule == LocDayRule.WEEKDAYS && a.days.isEmpty() -> "Scegli almeno un giorno della settimana."
        a.locDayRule == LocDayRule.MONTH_DAYS && a.locMonthDays.isEmpty() && !a.lastDayOfMonth -> "Scegli almeno un giorno del mese."
        a.locDayRule == LocDayRule.DATE && Recurrence.effectiveDate(a)?.isBefore(LocalDate.now()) != false -> "Scegli una data da oggi in poi."
        !LocationSchedule.isAllDay(a) && a.windowEnd <= a.windowStart -> "L'orario di fine deve essere dopo quello di inizio."
        else -> null
    }
}

private fun displayName(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.substringBeforeLast('.') ?: "File audio"

/** Scelta della data seguita subito dall'orario. */
@Composable
private fun DateTimeRow(label: String, alarm: Alarm, onDate: (LocalDate) -> Unit, onTime: (Int, Int) -> Unit) {
    val context = LocalContext.current
    fun pickTime() {
        TimePickerDialog(context, { _, h, m -> onTime(h, m) }, alarm.hour, alarm.minute, true).show()
    }
    Column {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val d = alarm.date ?: LocalDate.now()
                DatePickerDialog(
                    context,
                    { _, y, m, day -> onDate(LocalDate.of(y, m + 1, day)); pickTime() },
                    d.year, d.monthValue - 1, d.dayOfMonth,
                ).apply { datePicker.minDate = System.currentTimeMillis() - 1000 }.show()
            }) { Text(alarm.date?.format(Describe.dateFmt) ?: "Scegli data") }
            OutlinedButton(onClick = { pickTime() }) { Text("ore " + Describe.time(alarm)) }
        }
    }
}

@Composable
private fun Stepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { onChange((value - 1).coerceIn(range)) }) { Text("−") }
        Text("$value", Modifier.width(48.dp), fontSize = 22.sp, textAlign = TextAlign.Center)
        OutlinedButton(onClick = { onChange((value + 1).coerceIn(range)) }) { Text("+") }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarPicker(calendars: List<CalendarInfo>, selected: Long?, onSelect: (Long) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val current = calendars.firstOrNull { it.id == selected } ?: calendars.first()
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = "${current.name} (${current.account})",
            onValueChange = {},
            readOnly = true,
            label = { Text("Calendario") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            calendars.forEach { cal ->
                DropdownMenuItem(
                    text = { Text("${cal.name} (${cal.account})" + if (cal.isGoogle) " · Google" else "") },
                    onClick = { onSelect(cal.id); expanded = false },
                )
            }
        }
    }
}
