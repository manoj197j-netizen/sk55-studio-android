package com.sk55.studio.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.sk55.studio.model.AppThemeId

fun colorSchemeFor(themeId: AppThemeId): ColorScheme = when (themeId) {
    AppThemeId.CLEAN_LIGHT -> lightColorScheme(
        primary = Color(0xFF2563EB),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFDBEAFE),
        onPrimaryContainer = Color(0xFF1E3A8A),
        secondary = Color(0xFF0369A1),
        background = Color(0xFFF4F6FA),
        onBackground = Color(0xFF0F172A),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF0F172A),
        surfaceVariant = Color(0xFFEEF2F7),
        onSurfaceVariant = Color(0xFF475569),
        outline = Color(0xFFD5DDE7),
        error = Color(0xFFDC2626)
    )
    AppThemeId.ROYAL_INDIGO -> lightColorScheme(
        primary = Color(0xFF4F46E5),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE0E7FF),
        onPrimaryContainer = Color(0xFF312E81),
        secondary = Color(0xFF7C3AED),
        background = Color(0xFFF3F2FC),
        onBackground = Color(0xFF1E1B4B),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF1E1B4B),
        surfaceVariant = Color(0xFFECEBFA),
        onSurfaceVariant = Color(0xFF4C4A75),
        outline = Color(0xFFD5D2EE),
        error = Color(0xFFDC2626)
    )
    AppThemeId.SAGE_BOTANICAL -> lightColorScheme(
        primary = Color(0xFF059669),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFD1FAE5),
        onPrimaryContainer = Color(0xFF064E3B),
        secondary = Color(0xFF0D9488),
        background = Color(0xFFF2F7F4),
        onBackground = Color(0xFF0B291E),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF0B291E),
        surfaceVariant = Color(0xFFE7F0EA),
        onSurfaceVariant = Color(0xFF3F5E52),
        outline = Color(0xFFCDE0D5),
        error = Color(0xFFDC2626)
    )
    AppThemeId.SUNSET_AMBER -> lightColorScheme(
        primary = Color(0xFFEA580C),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFEDD5),
        onPrimaryContainer = Color(0xFF7C2D12),
        secondary = Color(0xFFD97706),
        background = Color(0xFFFCF7F0),
        onBackground = Color(0xFF2B1808),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF2B1808),
        surfaceVariant = Color(0xFFF5ECE0),
        onSurfaceVariant = Color(0xFF6B4F35),
        outline = Color(0xFFE8D7C3),
        error = Color(0xFFDC2626)
    )
    AppThemeId.MIDNIGHT_DARK -> darkColorScheme(
        primary = Color(0xFF3B82F6),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF1E3A8A),
        onPrimaryContainer = Color(0xFFDBEAFE),
        secondary = Color(0xFF38BDF8),
        background = Color(0xFF0B0F17),
        onBackground = Color(0xFFF1F5F9),
        surface = Color(0xFF121826),
        onSurface = Color(0xFFF1F5F9),
        surfaceVariant = Color(0xFF1A2234),
        onSurfaceVariant = Color(0xFF94A3B8),
        outline = Color(0xFF263044),
        error = Color(0xFFF87171)
    )
}

@Composable
fun Sk55StudioTheme(
    themeId: AppThemeId = AppThemeId.CLEAN_LIGHT,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = colorSchemeFor(themeId),
        content = content
    )
}
