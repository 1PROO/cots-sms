package dev.cots.sms.net

import android.util.Log
import dev.cots.sms.data.Cfg
import dev.cots.sms.data.Labels
import dev.cots.sms.data.Message
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Net {

    private const val TAG = "cots-net"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    fun push(cfg: Cfg, m: Message) {
        try {
            if (cfg.direct) direct(cfg, m) else worker(cfg, m)
        } catch (t: Throwable) {
            Log.w(TAG, "push failed: " + (t.message ?: t.javaClass.simpleName))
        }
    }

    fun probe(cfg: Cfg): String {
        val sample = Message(
            source = "test",
            pkg = "sms",
            sender = "cots-sms",
            body = "اختبار من البنش — " + stamp(System.currentTimeMillis()),
            ts = System.currentTimeMillis(),
            groupKey = "probe",
            hash = "probe-" + System.currentTimeMillis()
        )
        return try {
            if (cfg.direct) {
                val res = direct(cfg, sample)
                if (res) "تم الإرسال عبر البوت مباشرة" else "البوت رفض — راجع التوكن والـ chat id"
            } else {
                val res = worker(cfg, sample)
                if (res) "تم الإرسال للـ worker" else "الـ worker رفض — راجع الرابط والسر"
            }
        } catch (t: Throwable) {
            "فشل: " + (t.message ?: t.javaClass.simpleName)
        }
    }

    private fun worker(cfg: Cfg, m: Message): Boolean {
        val base = cfg.workerUrl.trim().trimEnd('/')
        if (base.isEmpty()) return false
        val req = Request.Builder()
            .url(base + "/ingest")
            .header("X-Bench-Secret", cfg.ingestSecret)
            .post(payload(m).toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { r -> return r.isSuccessful }
    }

    private fun direct(cfg: Cfg, m: Message): Boolean {
        if (cfg.botToken.isBlank() || cfg.chatId.isBlank()) return false
        val text = buildString {
            append("<b>").append(html(m.sender)).append("</b>")
            append(" · ").append(html(Labels.of(m.pkg)))
            append('\n').append(html(m.body.take(3500)))
            append('\n').append("<i>").append(stamp(m.ts)).append("</i>")
        }
        val body = buildString {
            append("{\"chat_id\":\"").append(esc(cfg.chatId))
            append("\",\"text\":\"").append(esc(text))
            append("\",\"parse_mode\":\"HTML\",\"disable_web_page_preview\":true}")
        }
        val req = Request.Builder()
            .url("https://api.telegram.org/bot" + cfg.botToken.trim() + "/sendMessage")
            .post(body.toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { r -> return r.isSuccessful }
    }

    private fun payload(m: Message): String = buildString {
        append('{')
        append("\"source\":\"").append(esc(m.source)).append("\",")
        append("\"pkg\":\"").append(esc(m.pkg)).append("\",")
        append("\"sender\":\"").append(esc(m.sender)).append("\",")
        append("\"body\":\"").append(esc(m.body)).append("\",")
        append("\"ts\":").append(m.ts).append(',')
        append("\"groupKey\":\"").append(esc(m.groupKey)).append("\",")
        append("\"hash\":\"").append(esc(m.hash)).append('"')
        append('}')
    }

    private fun stamp(ts: Long): String =
        SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(ts))

    private fun esc(s: String): String = buildString(s.length + 16) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch < ' ') append(" ") else append(ch)
            }
        }
    }

    private fun html(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
