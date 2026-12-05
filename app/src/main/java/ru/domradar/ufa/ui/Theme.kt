package ru.domradar.ufa.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import ru.domradar.ufa.data.Status

private val Light = lightColorScheme(
    primary = Color(0xFF0B5D57),
    secondary = Color(0xFF4A635F),
    tertiary = Color(0xFFB7791F),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FE0D4),
    secondary = Color(0xFFB1CCC7),
    tertiary = Color(0xFFFFC857),
)

@Composable
fun DomRadarTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Цвет бейджа статуса: зелёный — сдан, голубой — частично, жёлтый — строится, серый — неизвестно. */
fun Status.color(dark: Boolean): Color = when (this) {
    Status.BUILT -> if (dark) Color(0xFF81C995) else Color(0xFF1E7D32)
    Status.PARTLY_BUILT -> if (dark) Color(0xFF8AB4F8) else Color(0xFF1A63C6)
    Status.BUILDING -> if (dark) Color(0xFFFDD663) else Color(0xFF9A6700)
    Status.UNKNOWN -> if (dark) Color(0xFFBDC1C6) else Color(0xFF5F6368)
}
