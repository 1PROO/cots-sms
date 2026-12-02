package dev.cots.sms.ingest

import android.content.Context
import dev.cots.sms.net.Net
import dev.cots.sms.net.Out
import dev.cots.sms.net.Remote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.security.MessageDigest

object Ingest {

    private val scope = CoroutineScope(Dispatchers.IO)
    private val recent = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
            size > 200
    }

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

        val rc = Remote.current()
        if (!rc.capture || !rc.forward) return
        if (!Remote.allowApp(pkg)) return
        if (!Remote.allowSender(sender)) return

        val clean = text.take(4000)
        val hash = sha256(pkg + "|" + groupKey + "|" + clean + "|" + (ts / 1000))

        synchronized(recent) {
            if (recent.containsKey(hash)) return
            recent[hash] = true
        }

        val out = Out(
            source = source,
            pkg = pkg,
            sender = sender.ifBlank { "unknown" }.take(200),
            body = clean,
            ts = ts,
            groupKey = groupKey.ifBlank { pkg }.take(300),
            hash = hash
        )

        scope.launch { Net.push(out) }
    }

    private fun sha256(s: String): String {
        val d = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(64)
        for (b in d) out.append("%02x".format(b))
        return out.toString()
    }
}
