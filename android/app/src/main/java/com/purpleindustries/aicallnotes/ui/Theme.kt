package com.purpleindustries.aicallnotes.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF175E63),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD2EEEA),
    onPrimaryContainer = Color(0xFF082F32),
    secondary = Color(0xFF805500),
    surface = Color(0xFFF8FAF7),
    surfaceVariant = Color(0xFFE8ECE8),
    background = Color(0xFFF8FAF7),
    error = Color(0xFF9A342E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FD4CF),
    primaryContainer = Color(0xFF194B4E),
    secondary = Color(0xFFE9C36A),
    surface = Color(0xFF121816),
    surfaceVariant = Color(0xFF27312E),
    background = Color(0xFF121816),
)

@Composable
fun CallNotesTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
