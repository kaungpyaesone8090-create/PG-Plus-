package com.pgrecap.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Palette: near-black surfaces with glowing purple accents.
val PgBackground = Color(0xFF0B0B12)
val PgSurface = Color(0xFF14141F)
val PgSurfaceHigh = Color(0xFF1E1E2E)
val PgOutline = Color(0xFF2E2A45)
val PgPurple = Color(0xFFA855F7)
val PgPurpleBright = Color(0xFFC084FC)
val PgPurpleDeep = Color(0xFF7C3AED)
val PgOnSurface = Color(0xFFE9E7F5)
val PgMuted = Color(0xFF9B98B0)
val PgError = Color(0xFFFF6B8A)
val PgSuccess = Color(0xFF4ADE80)
val PgWarning = Color(0xFFFBBF24)

private val DarkColors = darkColorScheme(
    primary = PgPurple,
    onPrimary = Color.White,
    primaryContainer = PgPurpleDeep,
    onPrimaryContainer = Color.White,
    secondary = PgPurpleBright,
    onSecondary = Color.Black,
    background = PgBackground,
    onBackground = PgOnSurface,
    surface = PgSurface,
    onSurface = PgOnSurface,
    surfaceVariant = PgSurfaceHigh,
    onSurfaceVariant = PgMuted,
    surfaceContainerLowest = PgBackground,
    surfaceContainerLow = PgSurface,
    surfaceContainer = PgSurface,
    surfaceContainerHigh = PgSurfaceHigh,
    surfaceContainerHighest = PgSurfaceHigh,
    outline = PgOutline,
    outlineVariant = PgOutline,
    error = PgError,
    onError = Color.Black
)

// Burmese script needs taller line heights than Latin text to avoid clipping.
private val PgTypography = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.copy(lineHeight = 28.sp),
        bodyMedium = bodyMedium.copy(lineHeight = 24.sp),
        bodySmall = bodySmall.copy(lineHeight = 20.sp)
    )
}

val GlowTitleStyle = TextStyle(
    fontSize = 30.sp,
    fontWeight = FontWeight.ExtraBold,
    letterSpacing = 0.5.sp
)

@Composable
fun PGRecapTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = PgTypography,
        content = content
    )
}
