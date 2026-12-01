package com.inaam.novels.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Emerald = Color(0xFF0E5A4C)
val EmeraldDark = Color(0xFF0A4339)
val Gold = Color(0xFFD4A73A)

private val Light = lightColorScheme(
    primary = Emerald,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBE2),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF9A7414),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBE7B5),
    onSecondaryContainer = Color(0xFF2E2100),
    tertiary = Color(0xFF7A4E2D),
    background = Color(0xFFFBF8F1),
    onBackground = Color(0xFF1B1C19),
    surface = Color(0xFFFFFDF8),
    onSurface = Color(0xFF1B1C19),
    surfaceVariant = Color(0xFFEDE8DC),
    onSurfaceVariant = Color(0xFF5B5A52),
    surfaceContainer = Color(0xFFF4F0E6),
    surfaceContainerHigh = Color(0xFFEFEADF),
    surfaceContainerHighest = Color(0xFFE9E4D8),
    outline = Color(0xFF8C8A80),
    outlineVariant = Color(0xFFD8D3C6),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF7FD3BE),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF0E5A4C),
    onPrimaryContainer = Color(0xFFCDEBE2),
    secondary = Gold,
    onSecondary = Color(0xFF3F2E00),
    secondaryContainer = Color(0xFF5B4300),
    onSecondaryContainer = Color(0xFFFBE7B5),
    background = Color(0xFF111614),
    onBackground = Color(0xFFE2E3DE),
    surface = Color(0xFF151B19),
    onSurface = Color(0xFFE2E3DE),
    surfaceVariant = Color(0xFF2A322F),
    onSurfaceVariant = Color(0xFFBEC9C4),
    surfaceContainer = Color(0xFF1B2220),
    surfaceContainerHigh = Color(0xFF222A27),
    surfaceContainerHighest = Color(0xFF2B3330),
    outline = Color(0xFF89938F),
    outlineVariant = Color(0xFF3F4945),
)

@Composable
fun NovelsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp),
        ),
    ) {
        // Surface gives every screen the right text colour in light and dark mode.
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content)
    }
}
