package com.example.autonumberchecker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF38E8FF),
    secondary = Color(0xFF00E676),
    tertiary = Color(0xFFFFD740),
    background = Color(0xFF070D14),
    surface = Color(0xFF0D1724),
    onPrimary = Color(0xFF05131D),
    onBackground = Color.White,
    onSurface = Color.White
)

@Composable
fun AutoNumberCheckerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        content = content
    )
}
