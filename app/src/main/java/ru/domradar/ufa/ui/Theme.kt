package ru.domradar.ufa.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/*
 * Палитра 2026: фон — Cloud Dancer (цвет года Pantone, мягкий молочно-белый), к нему глубокий
 * шалфейно-бирюзовый как основной и приглушённые тёплые акценты для сроков. Одинаковая на любом телефоне.
 */
private val Light = lightColorScheme(
    primary = Color(0xFF2F5D58),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7E6E1),
    onPrimaryContainer = Color(0xFF0F2A27),
    secondary = Color(0xFF6B6A63),
    tertiary = Color(0xFFB0793A),
    background = Color(0xFFF0EEE9),
    onBackground = Color(0xFF1E2120),
    surface = Color(0xFFFBFAF7),
    onSurface = Color(0xFF1E2120),
    surfaceVariant = Color(0xFFE5E2DA),
    onSurfaceVariant = Color(0xFF6A6862),
    surfaceContainer = Color(0xFFF7F5F1),
    outlineVariant = Color(0xFFDDD9D0),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9DCBC3),
    onPrimary = Color(0xFF0F2A27),
    primaryContainer = Color(0xFF244A45),
    onPrimaryContainer = Color(0xFFD7E6E1),
    secondary = Color(0xFFB9B6AD),
    tertiary = Color(0xFFE2B57F),
    background = Color(0xFF141514),
    onBackground = Color(0xFFE6E3DC),
    surface = Color(0xFF1C1D1B),
    onSurface = Color(0xFFE6E3DC),
    surfaceVariant = Color(0xFF2A2B28),
    onSurfaceVariant = Color(0xFFA9A69E),
    surfaceContainer = Color(0xFF1F201E),
    outlineVariant = Color(0xFF34352F),
)

/** Фирменный синий MAX. */
val MaxBlue = Color(0xFF2B6BFF)

/** Точки на карте: сдаётся сейчас — янтарная, сдан — шалфейная. */
val MapSoon = Color(0xFFC98A2E)
val MapBuilt = Color(0xFF2F5D58)

// Плашки сроков: «сдача скоро» — песочная, «сдан» — шалфейная, «срок прошёл» — терракотовая.
val SoonBg @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3A2E1A) else Color(0xFFF4E6CC)
val SoonFg @Composable get() = if (isSystemInDarkTheme()) Color(0xFFF0C98A) else Color(0xFF7A5216)
val BuiltBg @Composable get() = if (isSystemInDarkTheme()) Color(0xFF1F322C) else Color(0xFFDCE8E2)
val BuiltFg @Composable get() = if (isSystemInDarkTheme()) Color(0xFFA5D3C4) else Color(0xFF2D5A4D)
val WarnBg @Composable get() = if (isSystemInDarkTheme()) Color(0xFF3B2520) else Color(0xFFF4DDD5)
val WarnFg @Composable get() = if (isSystemInDarkTheme()) Color(0xFFF2B5A3) else Color(0xFF9A3E27)

@Composable
fun DomRadarTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
