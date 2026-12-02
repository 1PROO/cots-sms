package dev.cots.sms.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.cots.sms.BenchApp

@Composable
fun AppNav(app: BenchApp) {
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var openSettings by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = openKey != null || openSettings) {
        if (openKey != null) openKey = null else openSettings = false
    }

    val key = openKey
    when {
        key != null -> DetailScreen(
            app = app,
            threadKey = key,
            onBack = { openKey = null }
        )

        openSettings -> SettingsScreen(
            app = app,
            onBack = { openSettings = false }
        )

        else -> DashScreen(
            app = app,
            onOpen = { openKey = it },
            onSettings = { openSettings = true }
        )
    }
}
