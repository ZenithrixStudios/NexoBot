package com.nexobot.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object NexoColors {
    val Canvas = Color(0xFF121516)
    val Surface = Color(0xFF181C1E)
    val SurfaceElevated = Color(0xFF1F2427)
    val Border = Color(0xFF2A3034)
    val Emerald = Color(0xFF10B981)
    val EmeraldDark = Color(0xFF059669)
    val Mint = Color(0xFF34D399)
    val Amber = Color(0xFFF59E0B)
    val Coral = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF3F7F5)
    val TextSecondary = Color(0xFF9AA8A3)
    val TextMuted = Color(0xFF6B7A75)
    val UserBubble = Color(0xFF123A31)
    val CodeBackground = Color(0xFF0D1011)
}

private val NexoDarkScheme = darkColorScheme(
    primary = NexoColors.Emerald,
    onPrimary = Color(0xFF04140F),
    primaryContainer = Color(0xFF123A31),
    onPrimaryContainer = NexoColors.Mint,
    secondary = NexoColors.Mint,
    onSecondary = Color(0xFF04140F),
    background = NexoColors.Canvas,
    onBackground = NexoColors.TextPrimary,
    surface = NexoColors.Surface,
    onSurface = NexoColors.TextPrimary,
    surfaceVariant = NexoColors.SurfaceElevated,
    onSurfaceVariant = NexoColors.TextSecondary,
    outline = NexoColors.Border,
    error = NexoColors.Coral,
    onError = Color.White,
    surfaceContainer = NexoColors.Surface,
    surfaceContainerHigh = NexoColors.SurfaceElevated,
    surfaceContainerHighest = NexoColors.SurfaceElevated,
    surfaceContainerLow = NexoColors.Surface,
    surfaceContainerLowest = NexoColors.Canvas
)

private val NexoTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        color = NexoColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = NexoColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = NexoColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = NexoColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = NexoColors.TextSecondary
    )
)

@Composable
fun NexoBotTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NexoDarkScheme,
        typography = NexoTypography,
        content = content
    )
}
