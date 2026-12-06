package ru.domradar.ufa.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Фирменные цвета — бирюзовый как у иконки. Одинаковые на любом телефоне (без цветов обоев). */
private val Light = lightColorScheme(
    primary = Color(0xFF0B6B63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEDE8),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFF4A635F),
    tertiary = Color(0xFFB7791F),
    background = Color(0xFFF5F7F6),
    onBackground = Color(0xFF161D1C),
    surface = Color.White,
    onSurface = Color(0xFF161D1C),
    surfaceVariant = Color(0xFFE9EFED),
    onSurfaceVariant = Color(0xFF5B6664),
    outlineVariant = Color(0xFFE0E6E4),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF7FD8CC),
    onPrimary = Color(0xFF003732),
    primaryContainer = Color(0xFF00504A),
    onPrimaryContainer = Color(0xFFCDEDE8),
    secondary = Color(0xFFB1CCC7),
    tertiary = Color(0xFFFFC857),
    background = Color(0xFF0F1413),
    onBackground = Color(0xFFDEE4E2),
    surface = Color(0xFF171D1C),
    onSurface = Color(0xFFDEE4E2),
    surfaceVariant = Color(0xFF232B2A),
    onSurfaceVariant = Color(0xFFA9B4B1),
    outlineVariant = Color(0xFF2C3533),
)

/** Фирменный синий MAX. */
val MaxBlue = Color(0xFF2B6BFF)

// Плашки сроков: «сдача скоро» — янтарная, «сдан» — зелёная, «срок прошёл» — красноватая.
val SoonBg @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3D2E0B) else Color(0xFFFFF1D6)
val SoonFg @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFD27A) else Color(0xFF8A5A00)
val BuiltBg @Composable get() = if (isSystemInDarkTheme()) Color(0xFF12301B) else Color(0xFFE2F3E6)
val BuiltFg @Composable get() = if (isSystemInDarkTheme()) Color(0xFF8BD6A0) else Color(0xFF1E6B34)
val WarnBg @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3A1A17) else Color(0xFFFDE7E4)
val WarnFg @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFB4A9) else Color(0xFFB3261E)

@Composable
fun DomRadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
