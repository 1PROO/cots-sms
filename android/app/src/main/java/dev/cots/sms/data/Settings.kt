package dev.cots.sms.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Cfg(
    val workerUrl: String = "",
    val ingestSecret: String = "",
    val botToken: String = "",
    val chatId: String = "",
    val direct: Boolean = false,
    val capture: Boolean = true,
    val forward: Boolean = true,
    val lock: Boolean = false,
    val whitelist: Set<String> = emptySet()
)

class Settings(ctx: Context) {

    private val sp = ctx.applicationContext.getSharedPreferences("bench", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<Cfg> = _state.asStateFlow()

    private fun read(): Cfg = Cfg(
        workerUrl = sp.getString("workerUrl", "") ?: "",
        ingestSecret = sp.getString("ingestSecret", "") ?: "",
        botToken = sp.getString("botToken", "") ?: "",
        chatId = sp.getString("chatId", "") ?: "",
        direct = sp.getBoolean("direct", false),
        capture = sp.getBoolean("capture", true),
        forward = sp.getBoolean("forward", true),
        lock = sp.getBoolean("lock", false),
        whitelist = (sp.getString("whitelist", "") ?: "")
            .split(',')
            .filter { it.isNotBlank() }
            .toSet()
    )

    fun update(block: (Cfg) -> Cfg) {
        val n = block(_state.value)
        sp.edit()
            .putString("workerUrl", n.workerUrl)
            .putString("ingestSecret", n.ingestSecret)
            .putString("botToken", n.botToken)
            .putString("chatId", n.chatId)
            .putBoolean("direct", n.direct)
            .putBoolean("capture", n.capture)
            .putBoolean("forward", n.forward)
            .putBoolean("lock", n.lock)
            .putString("whitelist", n.whitelist.joinToString(","))
            .apply()
        _state.value = n
    }
}
