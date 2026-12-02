package dev.cots.sms.ingest

import android.content.Context
import dev.cots.sms.BenchApp
import dev.cots.sms.data.Message
import dev.cots.sms.net.Net
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.security.MessageDigest

object Ingest {

    private val scope = CoroutineScope(Dispatchers.IO)

    fun accept(
        ctx: Context,
        source: String,
        pkg: String,
        sender: String,
        body: String,
        ts: Long,
        groupKey: String
    ) {
        val text = body.trim()
        if (text.isEmpty()) return

        val app = ctx.applicationContext as? BenchApp ?: return
        val cfg = app.settings.state.value
        if (!cfg.capture) return
        if (cfg.whitelist.isNotEmpty() && pkg != "sms" && pkg !in cfg.whitelist) return

        val clean = text.take(4000)
        val rec = Message(
            source = source,
            pkg = pkg,
            sender = sender.ifBlank { "unknown" }.take(200),
            body = clean,
            ts = ts,
            groupKey = groupKey.ifBlank { pkg }.take(300),
            hash = sha256(pkg + "|" + groupKey + "|" + clean + "|" + (ts / 1000))
        )

        scope.launch {
            val id = try {
                app.db.messages().insert(rec)
            } catch (t: Throwable) {
                return@launch
            }
            if (id == -1L) return@launch
            if (cfg.forward) Net.push(cfg, rec)
        }
    }

    private fun sha256(s: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(64)
        for (b in d) out.append("%02x".format(b))
        return out.toString()
    }
}
