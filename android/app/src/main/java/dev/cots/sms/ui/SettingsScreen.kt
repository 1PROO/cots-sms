package dev.cots.sms.ui

import android.text.InputType
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cots.sms.BenchApp
import dev.cots.sms.data.Labels
import dev.cots.sms.net.Net
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: BenchApp, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cfg by app.settings.state.collectAsStateWithLifecycle()
    val pkgs by app.db.messages().byPkg().collectAsStateWithLifecycle(emptyList())
    var result by remember { mutableStateOf("") }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("الإعدادات") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text("طريقة الإرسال", style = MaterialTheme.typography.titleSmall)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !cfg.direct,
                        onClick = { app.settings.update { it.copy(direct = false) } },
                        label = { Text("Worker") }
                    )
                    FilterChip(
                        selected = cfg.direct,
                        onClick = { app.settings.update { it.copy(direct = true) } },
                        label = { Text("Telegram مباشر") }
                    )
                }
            }

            if (cfg.direct) {
                item {
                    OutlinedTextField(
                        value = cfg.botToken,
                        onValueChange = { v -> app.settings.update { it.copy(botToken = v) } },
                        label = { Text("Bot token") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = cfg.chatId,
                        onValueChange = { v -> app.settings.update { it.copy(chatId = v) } },
                        label = { Text("Chat ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                item {
                    OutlinedTextField(
                        value = cfg.workerUrl,
                        onValueChange = { v -> app.settings.update { it.copy(workerUrl = v) } },
                        label = { Text("Worker URL") },
                        placeholder = { Text("https://cots-sms.xxx.workers.dev") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = cfg.ingestSecret,
                        onValueChange = { v -> app.settings.update { it.copy(ingestSecret = v) } },
                        label = { Text("Ingest secret") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("الإرسال للتليجرام", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "بعت كل رسالة جديدة للبوت",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.forward,
                        onCheckedChange = { v -> app.settings.update { it.copy(forward = v) } }
                    )
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            result = "بيجرّب..."
                            val c = app.settings.state.value
                            result = withContext(Dispatchers.IO) { Net.probe(c) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("جرّب الإرسال") }
            }
            if (result.isNotBlank()) {
                item {
                    Text(
                        result,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

            item { Text("الالتقاط", style = MaterialTheme.typography.titleSmall) }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("تسجيل الرسائل", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "لو مقفول، مفيش حاجة بتتسجل ولا بتتبعت",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.capture,
                        onCheckedChange = { v -> app.settings.update { it.copy(capture = v) } }
                    )
                }
            }
            item {
                Text(
                    "تطبيقات مختارة — لو مفيش اختيار، الكل بيتسجل",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(pkgs, key = { it.pkg }) { p ->
                        val on = cfg.whitelist.contains(p.pkg)
                        FilterChip(
                            selected = on,
                            onClick = {
                                app.settings.update { c ->
                                    c.copy(
                                        whitelist = if (on) c.whitelist - p.pkg else c.whitelist + p.pkg
                                    )
                                }
                            },
                            label = { Text(Labels.of(p.pkg)) }
                        )
                    }
                }
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

            item { Text("الصلاحيات", style = MaterialTheme.typography.titleSmall) }
            item {
                OutlinedButton(
                    onClick = { openSmsSettings(ctx) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("صلاحية الرسائل") }
            }
            item {
                OutlinedButton(
                    onClick = { openListenerSettings(ctx) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("قراءة الإشعارات") }
            }
            item {
                OutlinedButton(
                    onClick = { openBatterySettings(ctx) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("استثناء من توفير البطارية") }
            }

            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("قفل بالبصمة", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "التطبيق يفتح بالبصمة كل مرة",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = cfg.lock,
                        onCheckedChange = { v -> app.settings.update { it.copy(lock = v) } }
                    )
                }
            }

            item {
                TextButton(
                    onClick = { scope.launch { app.db.messages().wipe() } },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("امسح كل الرسائل المحلية") }
            }
        }
    }
}
