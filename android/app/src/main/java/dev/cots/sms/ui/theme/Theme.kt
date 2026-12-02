package dev.cots.sms.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Dark = darkColorScheme(
    primary = Color(0xFF7CE7C8),
    onPrimary = Color(0xFF06231C),
    secondary = Color(0xFFFFB4A2),
    background = Color(0xFF0B0D10),
    surface = Color(0xFF12161B),
    surfaceVariant = Color(0xFF1B2129),
    onSurface = Color(0xFFE6EDF3),
    onSurfaceVariant = Color(0xFF9AA7B4)
)

private val Light = lightColorScheme(
    primary = Color(0xFF00695C),
    secondary = Color(0xFF8C4A3C),
    background = Color(0xFFF7F9FA),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE8EEF2)
)

@Composable
fun BenchTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Typography(),
        content = content
    )
}
