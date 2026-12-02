package dev.cots.sms.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.cots.sms.net.Remote
import dev.cots.sms.ui.theme.BenchTheme
import kotlinx.coroutines.delay

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val activity = this

        setContent {
            BenchTheme {
                val cfg by Remote.cfg.collectAsStateWithLifecycle()
                val ctx = activity.applicationContext

                var unlocked by rememberSaveable { mutableStateOf(false) }
                var permsOk by remember { mutableStateOf(hasSms(ctx) && listenerOn(ctx)) }

                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    permsOk = hasSms(ctx) && listenerOn(ctx)
                }

                LaunchedEffect(Unit) {
                    Remote.refresh()
                    permsOk = hasSms(ctx) && listenerOn(ctx)
                }

                LaunchedEffect(cfg.refresh) {
                    while (true) {
                        delay(cfg.refresh.coerceIn(60, 3600) * 1000L)
                        Remote.refresh()
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when {
                        !permsOk -> Permit(
                            onAskSms = {
                                launcher.launch(
                                    arrayOf(
                                        android.Manifest.permission.RECEIVE_SMS,
                                        android.Manifest.permission.READ_SMS
                                    )
                                )
                            },
                            onAskListener = { openListenerSettings(ctx) },
                            onSkip = { permsOk = true }
                        )

                        cfg.lock && !unlocked -> LockScreen(activity) { unlocked = true }

                        else -> Shell(url = cfg.url)
                    }
                }
            }
        }
    }
}

@Composable
private fun Permit(onAskSms: () -> Unit, onAskListener: () -> Unit, onSkip: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("خطوة واحدة", style = MaterialTheme.typography.headlineSmall)
        Text(
            "محتاج تصريحين عشان يشتغل من غير ما ترجع له تاني.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = onAskSms, modifier = Modifier.fillMaxWidth()) {
            Text("الرسائل")
        }
        OutlinedButton(onClick = onAskListener, modifier = Modifier.fillMaxWidth()) {
            Text("قراءة الإشعارات")
        }
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text("تخطي")
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Shell(url: String) {
    val ctx = LocalContext.current
    val web = remember {
        WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.setSupportMultipleWindows(false)
            settings.userAgentString = settings.userAgentString + " cots-sms/2.0"
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                    val target = r.url ?: return false
                    val here = v.url?.let { Uri.parse(it) }
                    if (here != null && target.host == here.host) return false
                    return outside(ctx, target)
                }

                override fun shouldOverrideUrlLoading(v: WebView, u: String): Boolean = false
            }
        }
    }

    var loaded by remember { mutableStateOf("") }

    LaunchedEffect(url) {
        if (url != loaded) {
            loaded = url
            web.loadUrl(url)
        }
    }

    BackHandler(enabled = web.canGoBack()) { web.goBack() }

    DisposableEffect(Unit) {
        onDispose {
            web.stopLoading()
            web.destroy()
        }
    }

    AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
}

private fun outside(ctx: Context, u: Uri): Boolean {
    val scheme = u.scheme?.lowercase()
    if (scheme != "http" && scheme != "https" && scheme != "intent" &&
        scheme != "tel" && scheme != "mailto" && scheme != "sms" && scheme != "whatsapp"
    ) return false
    return try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: Throwable) {
        false
    }
}
