package dev.cots.sms.net

import android.util.Log
import dev.cots.sms.BuildConfig
import dev.cots.sms.data.Labels
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class Out(
    val source: String,
    val pkg: String,
    val sender: String,
    val body: String,
    val ts: Long,
    val groupKey: String,
    val hash: String
)

object Net {

    private const val TAG = "cots-net"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    fun push(m: Out) {
        try {
            val req = Request.Builder()
                .url(BuildConfig.WORKER_URL.trimEnd('/') + "/ingest")
                .header("X-Bench-Secret", BuildConfig.INGEST_SECRET)
                .post(payload(m).toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) Log.w(TAG, "ingest " + r.code)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "push failed: " + (t.message ?: t.javaClass.simpleName))
        }
    }

    fun banner(m: Out): String = buildString {
        append(m.sender).append(" · ").append(Labels.of(m.pkg))
        append('\n').append(m.body.take(100))
    }

    private fun payload(m: Out): String = buildString {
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

    fun stamp(ts: Long): String =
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
}
