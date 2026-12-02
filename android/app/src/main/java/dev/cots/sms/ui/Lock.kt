package dev.cots.sms.ui

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

fun hasSms(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECEIVE_SMS) ==
        PackageManager.PERMISSION_GRANTED

fun hasNotif(ctx: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
}

@Composable
fun LockScreen(activity: FragmentActivity, onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { prompt(activity, onUnlock) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                "البنش مقفول",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Button(
                onClick = { prompt(activity, onUnlock) },
                modifier = Modifier.padding(top = 8.dp)
            ) {
                Text("افتح بالبصمة")
            }
        }
    }
}

private fun prompt(activity: FragmentActivity, onUnlock: () -> Unit) {
    val mgr = BiometricManager.from(activity)
    if (mgr.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) !=
        BiometricManager.BIOMETRIC_SUCCESS
    ) {
        onUnlock()
        return
    }

    val executor = ContextCompat.getMainExecutor(activity)
    val cb = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            onUnlock()
        }
    }
    val p = BiometricPrompt(activity, executor, cb)
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("cots-sms")
        .setSubtitle("افتح الداشبورد")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
        .setNegativeButtonText("إلغاء")
        .build()
    try {
        p.authenticate(info)
    } catch (t: Throwable) {
        onUnlock()
    }
}
