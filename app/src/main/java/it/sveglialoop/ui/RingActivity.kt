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
import it.sveglialoop.alarm.AlarmService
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

        setContent {
            SvegliaTheme {
                val ringing by AlarmService.ringing.collectAsStateWithLifecycle()
                LaunchedEffect(ringing) { if (ringing == null) finish() }
                ringing?.let { r ->
                    RingScreen(
                        time = r.time,
                        label = r.label,
                        onDismiss = { RingActionReceiver.dismiss(this) },
                        onTomorrow = { RingActionReceiver.ringAgainTomorrow(this, r.alarmId, r.triggerAt) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RingScreen(time: String, label: String, onDismiss: () -> Unit, onTomorrow: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.primaryContainer) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(time, fontSize = 84.sp, fontWeight = FontWeight.Light)
            Text(label, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(64.dp))
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text("Spegni", fontSize = 20.sp)
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onTomorrow, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text("Riaziona domani", fontSize = 20.sp)
            }
        }
    }
}
