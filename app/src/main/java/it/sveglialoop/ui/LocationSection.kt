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
import it.sveglialoop.location.GeofenceManager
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

        // Quante volte
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = draft.locationRepeat,
                onClick = { onChange(draft.copy(locationRepeat = true)) },
                label = { Text("Ogni volta che arrivo") },
            )
            FilterChip(
                selected = !draft.locationRepeat,
                onClick = { onChange(draft.copy(locationRepeat = false)) },
                label = { Text("Solo la prima volta") },
            )
        }
        Text(
            "Suona quando entri nella zona (non se ci sei già quando salvi). Può arrivare con qualche minuto di ritardo " +
                "se il telefono è in standby; dopo che ha suonato, la stessa zona non risuona per 15 minuti.",
            style = MaterialTheme.typography.bodySmall,
        )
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
