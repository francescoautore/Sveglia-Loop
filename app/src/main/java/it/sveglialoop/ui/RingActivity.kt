package it.sveglialoop.ui

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.style.TextAlign
import it.sveglialoop.alarm.AlarmService
import it.sveglialoop.alarm.Ringing
import it.sveglialoop.alarm.WhatsApp
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.model.Recurrence
import java.time.Instant
import java.time.ZoneId
import it.sveglialoop.alarm.RingActionReceiver

/** Schermata a tutto schermo (anche sopra il blocco schermo) mentre la sveglia suona. */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        AlarmRepository.init(this)

        setContent {
            SvegliaTheme {
                val ringing by AlarmService.ringing.collectAsStateWithLifecycle()
                LaunchedEffect(ringing) { if (ringing == null) finish() }
                ringing?.let { r ->
                    RingScreen(
                        ring = r,
                        onDismiss = { RingActionReceiver.dismiss(this) },
                        onTomorrow = { RingActionReceiver.ringAgainTomorrow(this, r.alarmId, r.triggerAt) },
                        onWhatsApp = {
                            val alarm = AlarmRepository.get(r.alarmId)
                            RingActionReceiver.dismiss(this)
                            alarm?.let { WhatsApp.open(this, it) }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RingScreen(ring: Ringing, onDismiss: () -> Unit, onTomorrow: () -> Unit, onWhatsApp: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(ring.time, fontSize = 84.sp, fontWeight = FontWeight.Light)
            Text(ring.label, style = MaterialTheme.typography.headlineSmall)
            if (ring.notes.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(ring.notes, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(56.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text("Spegni", fontSize = 20.sp)
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onTomorrow, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text(
                    "Rinvia a domani alle " + Instant.ofEpochMilli(Recurrence.tomorrowSameTime(ring.triggerAt, System.currentTimeMillis()))
                        .atZone(ZoneId.systemDefault()).let { "%02d:%02d".format(it.hour, it.minute) },
                    fontSize = 20.sp,
                )
            }
            if (ring.whatsApp) {
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onWhatsApp, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                    Text("Spegni e invia WhatsApp", fontSize = 18.sp)
                }
            }
        }
    }
}
