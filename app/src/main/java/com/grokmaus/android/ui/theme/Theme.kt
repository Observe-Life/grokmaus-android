package com.grokmaus.android.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

object MausColors {
    val SurfacePure = Color(0xFFFFFFFF)
    val SurfaceSoft = Color(0xFFF5F5F7)
    val BubbleBotLight = Color(0xFFF2F2F4)
    val BubbleUserLight = Color(0xFF0D0D0D)
    val TextPrimaryLight = Color(0xFF111111)
    val TextSecondaryLight = Color(0xFF8E8E93)
    val BorderLight = Color(0xFFEAEAEF)
    val StarBadge = Color(0xFFF59E0B)
    val AccentAmber = Color(0xFFF59E0B)
    val AccentBlue = Color(0xFF007AFF)
    val AccentGreen = Color(0xFF10B981)
    val AccentRed = Color(0xFFEF4444)

    val SurfaceDark = Color(0xFF0B0B0D)
    val SurfaceSoftDark = Color(0xFF16161A)
    val BubbleBotDark = Color(0xFF1E1E24)
    val BubbleUserDark = Color(0xFFF5F5F7)
    val TextPrimaryDark = Color(0xFFF5F5F7)
    val TextSecondaryDark = Color(0xFF8E8E93)
    val BorderDark = Color(0xFF2C2C34)

    fun sectionBackground(isDark: Boolean): Color = if (isDark) SurfaceSoftDark else SurfaceSoft
}

private val LightColors = lightColorScheme(
    primary = MausColors.BubbleUserLight,
    onPrimary = Color.White,
    background = MausColors.SurfacePure,
    onBackground = MausColors.TextPrimaryLight,
    surface = MausColors.SurfacePure,
    onSurface = MausColors.TextPrimaryLight,
    surfaceVariant = MausColors.BubbleBotLight,
    onSurfaceVariant = MausColors.TextSecondaryLight,
    outline = MausColors.BorderLight
)

private val DarkColors = darkColorScheme(
    primary = MausColors.BubbleUserDark,
    onPrimary = Color(0xFF0D0D0D),
    background = MausColors.SurfaceDark,
    onBackground = MausColors.TextPrimaryDark,
    surface = MausColors.SurfaceDark,
    onSurface = MausColors.TextPrimaryDark,
    surfaceVariant = MausColors.BubbleBotDark,
    onSurfaceVariant = MausColors.TextSecondaryDark,
    outline = MausColors.BorderDark
)

@Composable
fun GrokMausTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}

@Composable
fun isMausDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f
