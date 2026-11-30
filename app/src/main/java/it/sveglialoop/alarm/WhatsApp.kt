package it.sveglialoop.alarm

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import it.sveglialoop.data.AlarmRepository
import it.sveglialoop.model.Alarm
import it.sveglialoop.model.Describe

/**
 * WhatsApp non permette alle app di inviare messaggi da sole: apriamo la chat
 * con il testo già scritto e basta toccare "Invia".
 */
object WhatsApp {

    fun defaultText(alarm: Alarm): String =
        listOf("⏰ " + alarm.label.ifBlank { "Sveglia" } + " (" + Describe.time(alarm) + ")", alarm.notes.trim())
            .filter { it.isNotEmpty() }.joinToString("\n")

    fun message(alarm: Alarm) = alarm.waText.trim().ifEmpty { defaultText(alarm) }

    /** Numero in formato internazionale senza "+" (i cellulari italiani senza prefisso diventano 39...). */
    fun normalize(phone: String): String {
        val trimmed = phone.trim()
        var digits = trimmed.filter { it.isDigit() }
        when {
            trimmed.startsWith("+") -> Unit
            digits.startsWith("00") -> digits = digits.drop(2)
            digits.length in 9..10 && digits.startsWith("3") -> digits = "39$digits"
        }
        return digits
    }

    fun open(context: Context, alarm: Alarm) {
        val text = message(alarm)
        val phone = alarm.waPhone?.let { normalize(it) }?.takeIf { it.length >= 8 }
        val intents = buildList {
            if (phone != null) {
                add(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$phone?text=" + Uri.encode(text))))
            } else {
                // Nessun contatto: WhatsApp chiede a quale chat o gruppo inviare.
                listOf("com.whatsapp", "com.whatsapp.w4b").forEach { pkg ->
                    add(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).setPackage(pkg))
                }
                add(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Invia con"))
            }
        }
        for (intent in intents) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
    }
}

/** Pulsante "WhatsApp" della notifica: spegne la sveglia e apre WhatsApp. */
class WhatsAppLaunchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlarmRepository.init(this)
        val id = intent.getIntExtra(AlarmScheduler.EXTRA_ID, 0)
        RingActionReceiver.dismiss(this)
        AlarmRepository.get(id)?.let { WhatsApp.open(this, it) }
        finish()
    }
}
