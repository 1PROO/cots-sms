package dev.cots.sms.ingest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val parts = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        } catch (t: Throwable) {
            null
        } ?: return

        if (parts.isEmpty()) return

        val grouped = parts.groupBy { it.originatingAddress ?: "unknown" }
        for ((addr, chunk) in grouped) {
            val body = chunk.joinToString(separator = "") { it.messageBody ?: "" }
            val ts = chunk.minOfOrNull { it.timestampMillis } ?: System.currentTimeMillis()
            Ingest.accept(
                ctx = ctx.applicationContext,
                source = "sms",
                pkg = "sms",
                sender = addr,
                body = body,
                ts = ts,
                groupKey = addr
            )
        }
    }
}
