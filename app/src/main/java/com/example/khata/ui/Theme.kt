package com.example.khata.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

// লেনদেনের রং: আলো ও অন্ধকার — দুই মোডেই পড়া যায়
val Green = Color(0xFF1F9D55)
val Red = Color(0xFFE0443E)

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B7F4B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6F2E2),
    onPrimaryContainer = Color(0xFF083D22),
    secondary = Color(0xFF4E6B5A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1E8D9),
    onSecondaryContainer = Color(0xFF0B2016),
    background = Color(0xFFF5F8F6),
    onBackground = Color(0xFF151B18),
    surface = Color.White,
    onSurface = Color(0xFF151B18),
    surfaceVariant = Color(0xFFE6EDE9),
    onSurfaceVariant = Color(0xFF55625B),
    outline = Color(0xFFB4C0B9),
    outlineVariant = Color(0xFFE1E8E4),
    error = Red
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6FD6A0),
    onPrimary = Color(0xFF00391F),
    primaryContainer = Color(0xFF0F5233),
    onPrimaryContainer = Color(0xFFC4F1D8),
    secondary = Color(0xFFB5CCBE),
    onSecondary = Color(0xFF213529),
    secondaryContainer = Color(0xFF384B3F),
    onSecondaryContainer = Color(0xFFD1E8D9),
    background = Color(0xFF0F1512),
    onBackground = Color(0xFFE1E9E4),
    surface = Color(0xFF171E1A),
    onSurface = Color(0xFFE1E9E4),
    surfaceVariant = Color(0xFF26302B),
    onSurfaceVariant = Color(0xFFB5C2BB),
    outline = Color(0xFF7C8982),
    outlineVariant = Color(0xFF2B3631),
    error = Color(0xFFFF8A80)
)

private val base = Typography()
private val KhataTypography = base.copy(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold)
)

private val KhataShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun KhataTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = KhataTypography,
        shapes = KhataShapes,
        content = content
    )
}
