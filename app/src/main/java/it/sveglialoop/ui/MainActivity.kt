package it.sveglialoop.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import it.sveglialoop.alarm.AlarmActions
import it.sveglialoop.alarm.AlarmScheduler
import it.sveglialoop.alarm.AlarmService
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.location.GeofenceManager
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.AlarmType
import it.sveglialoop.model.LocCheck
import it.sveglialoop.model.LocationSchedule
import it.sveglialoop.model.Describe
import it.sveglialoop.model.Recurrence
import java.time.Instant
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlarmRepository.init(this)
        AlarmService.ensureChannel(this)
        setContent { SvegliaTheme { App() } }
    }

    override fun onResume() {
        super.onResume()
        // Riattiva zone e controlli (es. dopo aver concesso un permesso nelle impostazioni).
        AlarmActions.rescheduleAll(this)
    }
}

/** -1 = lista, 0 = nuova sveglia, >0 = modifica. */
@Composable
private fun App() {
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    if (editing >= 0) {
        BackHandler { editing = -1 }
        val alarm = if (editing == 0) Alarm() else AlarmRepository.get(editing) ?: Alarm()
        EditAlarmScreen(initial = alarm, onDone = { editing = -1 })
    } else {
        AlarmListScreen(onEdit = { editing = it })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmListScreen(onEdit: (Int) -> Unit) {
    val context = LocalContext.current
    val alarms by AlarmRepository.alarms.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<Alarm?>(null) }

    // Ricontrolla i permessi quando si torna nell'app dalle impostazioni.
    var resumeTick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Sveglia Loop") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = { onEdit(0) }) { Icon(Icons.Default.Add, "Nuova sveglia") }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "perm-$resumeTick") {
                PermissionBanners(needsLocation = alarms.any { it.enabled && it.type == AlarmType.LOCATION })
            }
            if (alarms.isEmpty()) {
                item {
                    Text(
                        "Nessuna sveglia. Tocca + per crearne una.",
                        Modifier.padding(top = 48.dp).fillMaxWidth(),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            items(alarms, key = { it.id }) { alarm ->
                AlarmCard(
                    alarm = alarm,
                    onClick = { onEdit(alarm.id) },
                    onToggle = { AlarmActions.setEnabled(context, alarm.id, it) },
                    onDelete = { toDelete = alarm },
                )
            }
        }
    }

    toDelete?.let { alarm ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Eliminare la sveglia?") },
            text = { Text("${Describe.time(alarm)} · ${Describe.rule(alarm)}") },
            confirmButton = {
                TextButton(onClick = { AlarmActions.delete(context, alarm.id); toDelete = null }) { Text("Elimina") }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Annulla") } },
        )
    }
}

@Composable
private fun PermissionBanners(needsLocation: Boolean) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (needsLocation &&
            !context.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
        ) {
            Banner("Togli le restrizioni della batteria per Sveglia Loop, altrimenti il telefono può bloccare le sveglie a luogo.") {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                    )
                }
            }
        }
        if (needsLocation && !GeofenceManager.hasPermission(context)) {
            Banner("Le sveglie a luogo non funzionano: consenti la posizione \"Consenti sempre\" in Autorizzazioni → Posizione.") {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                )
            }
        }
        if (!AlarmScheduler.canScheduleExact(context) && Build.VERSION.SDK_INT >= 31) {
            Banner("Consenti \"Sveglie e promemoria\" per far suonare le sveglie all'orario esatto.") {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")),
                )
            }
        }
        if (Build.VERSION.SDK_INT >= 34 &&
            !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        ) {
            Banner("Consenti le notifiche a schermo intero per vedere la sveglia anche a schermo bloccato.") {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")),
                )
            }
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Banner("Attiva le notifiche: servono per mostrare la sveglia quando suona.") {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }
        }
    }
}

@Composable
private fun Banner(text: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(8.dp))
            Text("Apri", fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun AlarmCard(alarm: Alarm, onClick: () -> Unit, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    val next = if (alarm.enabled) Recurrence.nextTrigger(alarm, System.currentTimeMillis()) else null
    val dim = if (alarm.enabled) 1f else 0.5f
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (alarm.type == AlarmType.LOCATION) "📍 " + Describe.radius(alarm.radiusMeters) else Describe.time(alarm),
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Light,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = dim),
                )
                if (alarm.label.isNotBlank()) Text(alarm.label, style = MaterialTheme.typography.titleMedium)
                Text(Describe.rule(alarm), style = MaterialTheme.typography.bodyMedium)
                val status = when {
                    !alarm.enabled -> "Disattivata"
                    alarm.type == AlarmType.LOCATION ->
                        (if (alarm.locCheck == LocCheck.INTERVAL) {
                            LocationSchedule.nextCheck(alarm, java.time.LocalDateTime.now())
                                ?.let { "Prossimo controllo: " + it.format(Describe.longFmt) } ?: "Nessun controllo previsto"
                        } else "Attiva: suona quando arrivi") + (next?.let {
                            " · rinviata a " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(Describe.longFmt)
                        } ?: "")
                    next == null -> "Scaduta: modifica la data"
                    else -> "Prossima: " + Instant.ofEpochMilli(next).atZone(ZoneId.systemDefault()).format(Describe.longFmt) +
                        if (alarm.snoozeUntil == next) " (rinviata)" else ""
                }
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                if (alarm.type == AlarmType.LOCATION && alarm.enabled) {
                    alarm.lastCheckAt?.let { at ->
                        val whenTxt = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(Describe.longFmt)
                        val where = alarm.lastDistance?.let { d ->
                            " · a ${Describe.radius(d)} · " + if (alarm.locInside) "dentro la zona" else "fuori dalla zona"
                        } ?: ""
                        Text("Ultimo controllo: $whenTxt$where", style = MaterialTheme.typography.bodySmall)
                    }
                    alarm.locError?.let { Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (alarm.syncCalendar && alarm.calendarEventId != null) {
                        Icon(Icons.Default.DateRange, null, Modifier.padding(end = 4.dp))
                        Text("Google Calendar", style = MaterialTheme.typography.labelSmall)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text("♪ " + (alarm.ringtoneName ?: "Suoneria predefinita"), style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(checked = alarm.enabled, onCheckedChange = onToggle)
                IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Elimina") }
            }
        }
    }
}
