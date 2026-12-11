package com.amperepulse.battery.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object PulseColors {
    val Background = Color(0xFF0A0E14)
    val SurfaceCard = Color(0xFF121821)
    val SurfaceElevated = Color(0xFF1A222E)
    val CardBorder = Color(0xFF232E3D)

    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)

    val ChargeGreen = Color(0xFF00E5A3)
    val ChargeGreenDim = Color(0x2600E5A3)
    val DischargeAmber = Color(0xFFFF8A3D)
    val DischargeAmberDim = Color(0x26FF8A3D)
    val InfoBlue = Color(0xFF38BDF8)
    val InfoBlueDim = Color(0x2638BDF8)
    val HealthGood = Color(0xFF22C55E)
    val HealthWarn = Color(0xFFF59E0B)
    val HealthBad = Color(0xFFEF4444)
    val PurpleAccent = Color(0xFFA78BFA)
}

private val DarkColorScheme = darkColorScheme(
    primary = PulseColors.ChargeGreen,
    onPrimary = Color(0xFF002116),
    secondary = PulseColors.InfoBlue,
    onSecondary = Color(0xFF001E2C),
    tertiary = PulseColors.DischargeAmber,
    background = PulseColors.Background,
    onBackground = PulseColors.TextPrimary,
    surface = PulseColors.SurfaceCard,
    onSurface = PulseColors.TextPrimary,
    surfaceVariant = PulseColors.SurfaceElevated,
    onSurfaceVariant = PulseColors.TextSecondary,
    outline = PulseColors.CardBorder,
    error = PulseColors.HealthBad
)

private val PulseTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        fontWeight = FontWeight.Normal
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun AmperePulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = PulseTypography,
        content = content
    )
}
