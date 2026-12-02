package dev.cots.sms.net

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import dev.cots.sms.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class Rc(
    val url: String = BuildConfig.DEFAULT_URL,
    val capture: Boolean = true,
    val forward: Boolean = true,
    val lock: Boolean = false,
    val refresh: Int = 300,
    val apps: Set<String> = emptySet(),
    val senders: Set<String> = emptySet(),
    val senderMode: String = "off"
)

object Remote {

    private const val TAG = "cots-remote"
    private const val PREF = "remote"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private lateinit var sp: SharedPreferences
    private val _cfg = MutableStateFlow(Rc())
    val cfg: StateFlow<Rc> = _cfg.asStateFlow()

    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        _cfg.value = read()
    }

    fun current(): Rc = _cfg.value

    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(BuildConfig.WORKER_URL.trimEnd('/') + "/config")
                .header("X-Bench-Secret", BuildConfig.INGEST_SECRET)
                .get()
                .build()

            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@withContext false
                val body = r.body?.string().orEmpty()
                if (body.isBlank()) return@withContext false
                val next = parse(JSONObject(body))
                write(next)
                _cfg.value = next
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "refresh failed: " + (t.message ?: t.javaClass.simpleName))
            false
        }
    }

    private fun parse(o: JSONObject): Rc {
        val base = _cfg.value
        return Rc(
            url = o.optString("url", base.url).ifBlank { BuildConfig.DEFAULT_URL },
            capture = o.optBoolean("capture", base.capture),
            forward = o.optBoolean("forward", base.forward),
            lock = o.optBoolean("lock", base.lock),
            refresh = o.optInt("refresh", base.refresh).coerceIn(60, 3600),
            apps = strings(o.optJSONArray("apps")),
            senders = strings(o.optJSONArray("senders")),
            senderMode = o.optString("senderMode", base.senderMode)
        )
    }

    private fun strings(a: JSONArray?): Set<String> {
        if (a == null) return emptySet()
        val out = HashSet<String>(a.length())
        for (i in 0 until a.length()) {
            val v = a.optString(i, "").trim()
            if (v.isNotEmpty()) out.add(v)
        }
        return out
    }

    private fun read(): Rc {
        if (!::sp.isInitialized) return Rc()
        return Rc(
            url = sp.getString("url", BuildConfig.DEFAULT_URL) ?: BuildConfig.DEFAULT_URL,
            capture = sp.getBoolean("capture", true),
            forward = sp.getBoolean("forward", true),
            lock = sp.getBoolean("lock", false),
            refresh = sp.getInt("refresh", 300),
            apps = (sp.getString("apps", "") ?: "").split('\n').filter { it.isNotBlank() }.toSet(),
            senders = (sp.getString("senders", "") ?: "").split('\n').filter { it.isNotBlank() }.toSet(),
            senderMode = sp.getString("senderMode", "off") ?: "off"
        )
    }

    private fun write(c: Rc) {
        if (!::sp.isInitialized) return
        sp.edit()
            .putString("url", c.url)
            .putBoolean("capture", c.capture)
            .putBoolean("forward", c.forward)
            .putBoolean("lock", c.lock)
            .putInt("refresh", c.refresh)
            .putString("apps", c.apps.joinToString("\n"))
            .putString("senders", c.senders.joinToString("\n"))
            .putString("senderMode", c.senderMode)
            .apply()
    }

    fun allowSender(sender: String): Boolean {
        val c = _cfg.value
        if (c.senderMode == "off" || c.senders.isEmpty()) return true
        val hit = c.senders.any { sender.contains(it, ignoreCase = true) }
        return if (c.senderMode == "block") !hit else hit
    }

    fun allowApp(pkg: String): Boolean {
        val c = _cfg.value
        if (c.apps.isEmpty()) return true
        if (pkg == "sms") return true
        return c.apps.contains(pkg)
    }
}
