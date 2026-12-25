package com.udav2.mobile.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val StudioBg = Color(0xFF0D0F14)
val StudioSurface = Color(0xFF151923)
val StudioSurfaceElevated = Color(0xFF1E2433)
val StudioBorder = Color(0xFF2B3447)
val UdavOrange = Color(0xFFFF5733)
val UdavTeal = Color(0xFF14B8A6)
val UdavGold = Color(0xFFFACC15)
val StudioTextPrimary = Color(0xFFF1F5F9)
val StudioTextSecondary = Color(0xFF94A3B8)

private val DarkStudioColorScheme = darkColorScheme(
    primary = UdavOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF4A1B12),
    onPrimaryContainer = Color(0xFFFFDAD2),
    secondary = UdavTeal,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = Color(0xFF113D3A),
    onSecondaryContainer = Color(0xFF99F6E4),
    tertiary = UdavGold,
    background = StudioBg,
    onBackground = StudioTextPrimary,
    surface = StudioSurface,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = StudioTextSecondary,
    outline = StudioBorder,
    outlineVariant = Color(0xFF1F2636)
)

@Composable
fun DepthAnythingTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkStudioColorScheme,
        content = content
    )
}
