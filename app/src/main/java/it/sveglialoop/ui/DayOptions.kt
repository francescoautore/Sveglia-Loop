package it.sveglialoop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.Describe
import java.time.DayOfWeek

/** Opzioni comuni: "ultimo giorno del mese" e "giorno della settimana più vicino". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayOptions(draft: Alarm, showLastDaySwitch: Boolean, onChange: (Alarm) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showLastDaySwitch) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Ultimo giorno del mese", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(checked = draft.lastDayOfMonth, onCheckedChange = { onChange(draft.copy(lastDayOfMonth = it)) })
            }
        }
        Text("Spostala al giorno della settimana più vicino", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = draft.nearestWeekday == null,
                onClick = { onChange(draft.copy(nearestWeekday = null)) },
                label = { Text("No") },
            )
            DayOfWeek.entries.forEach { d ->
                FilterChip(
                    selected = draft.nearestWeekday == d,
                    onClick = { onChange(draft.copy(nearestWeekday = d)) },
                    label = { Text(Describe.dayShort(d).take(3)) },
                )
            }
        }
        draft.nearestWeekday?.let {
            Text(
                "Es. il 14 con ${Describe.dayLong(it)}: suona il ${Describe.dayLong(it)} più vicino al 14 (al massimo 3 giorni prima o dopo).",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
