package com.buct.schedule.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B6EE8),
    secondary = Color(0xFF00897B),
    tertiary = Color(0xFFF4511E),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FB7FF),
    secondary = Color(0xFF4DB6AC),
    tertiary = Color(0xFFFF8A65),
)

@Composable
fun BuctScheduleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        content = content,
    )
}
