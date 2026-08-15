package io.github.nmbr6.records.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val RecordsColorScheme = lightColorScheme(
    primary = Color(0xFF7C2F25),
    onPrimary = Color.White,
    background = Color(0xFFF5F0E8),
    onBackground = Color(0xFF181612),
    surface = Color(0xFFFFFBF5),
    onSurface = Color(0xFF181612),
    surfaceVariant = Color(0xFFEAE2D6),
    onSurfaceVariant = Color(0xFF544C43),
    error = Color(0xFFB3261E),
)

@Composable
fun RecordsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RecordsColorScheme,
        content = content,
    )
}

