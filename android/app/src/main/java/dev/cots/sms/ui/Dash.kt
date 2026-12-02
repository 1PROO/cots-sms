package dev.cots.sms.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cots.sms.BenchApp
import dev.cots.sms.data.Labels
import dev.cots.sms.data.Message
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashScreen(app: BenchApp, onOpen: (String) -> Unit, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var q by rememberSaveable { mutableStateOf("") }
    var pkg by rememberSaveable { mutableStateOf<String?>(null) }
    var smsOk by remember { mutableStateOf(hasSms(ctx)) }
    var notifOk by remember { mutableStateOf(listenerOn(ctx)) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        smsOk = hasSms(ctx)
        notifOk = listenerOn(ctx)
    }

    val rows by app.db.messages().filtered(pkg, q).collectAsStateWithLifecycle(emptyList())
    val pkgs by app.db.messages().byPkg().collectAsStateWithLifecycle(emptyList())
    val unread by app.db.messages().unread().collectAsStateWithLifecycle(0)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("cots-sms", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "$unread غير مقروء · ${rows.size} معروض",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "إعدادات")
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {

            if (!smsOk || !notifOk) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!smsOk) {
                        OutlinedButton(
                            onClick = {
                                launcher.launch(
                                    arrayOf(
                                        android.Manifest.permission.RECEIVE_SMS,
                                        android.Manifest.permission.READ_SMS
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("فعّل صلاحية الرسائل") }
                    }
                    if (!notifOk) {
                        OutlinedButton(
                            onClick = { openListenerSettings(ctx) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("فعّل قراءة الإشعارات") }
                    }
                }
            }

            OutlinedTextField(
                value = q,
                onValueChange = { q = it },
                placeholder = { Text("بحث بالاسم أو النص") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = pkg == null,
                        onClick = { pkg = null },
                        label = { Text("الكل") }
                    )
                }
                items(pkgs, key = { it.pkg }) { p ->
                    FilterChip(
                        selected = pkg == p.pkg,
                        onClick = { pkg = if (pkg == p.pkg) null else p.pkg },
                        label = { Text(Labels.of(p.pkg) + " · " + p.c) }
                    )
                }
            }

            if (rows.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "مفيش رسائل لسه — أول رسالة تيجي هتحط هنا",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(rows, key = { it.id }) { m ->
                        RowCard(m) {
                            scope.launch { app.db.messages().readThread(m.groupKey) }
                            onOpen(m.groupKey)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowCard(m: Message, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable { onClick() }) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    Labels.of(m.pkg),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (m.pinned) {
                    Text("  · مثبّت", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    whenLabel(m.ts),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                m.sender,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                m.body,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

fun whenLabel(ts: Long): String =
    DateUtils.getRelativeTimeSpanString(ts, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        .toString()
