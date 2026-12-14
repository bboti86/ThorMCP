package com.thormcp.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val ThorOledBlack = Color(0xFF000000)
val ThorSurface = Color(0xFF0B0F17)
val ThorSurfaceElevated = Color(0xFF131A26)
val ThorBorder = Color(0xFF1E293B)
val ThorCyan = Color(0xFF38BDF8)
val ThorEmerald = Color(0xFF22C55E)
val ThorAmber = Color(0xFFF59E0B)
val ThorRose = Color(0xFFF43F5E)
val ThorTextPrimary = Color(0xFFF1F5F9)
val ThorTextSecondary = Color(0xFF94A3B8)

private val ThorDarkColorScheme = darkColorScheme(
    primary = ThorCyan,
    onPrimary = Color(0xFF04131E),
    primaryContainer = Color(0xFF0C2D42),
    onPrimaryContainer = Color(0xFFBAE6FD),
    secondary = ThorEmerald,
    onSecondary = Color(0xFF052010),
    secondaryContainer = Color(0xFF0D2E1B),
    onSecondaryContainer = Color(0xFFBBF7D0),
    tertiary = ThorAmber,
    onTertiary = Color(0xFF1F1402),
    tertiaryContainer = Color(0xFF332206),
    onTertiaryContainer = Color(0xFFFDE68A),
    error = ThorRose,
    onError = Color(0xFF2B050B),
    errorContainer = Color(0xFF3F0D18),
    onErrorContainer = Color(0xFFFECDD3),
    background = ThorOledBlack,
    onBackground = ThorTextPrimary,
    surface = ThorSurface,
    onSurface = ThorTextPrimary,
    surfaceVariant = ThorSurfaceElevated,
    onSurfaceVariant = ThorTextSecondary,
    outline = ThorBorder,
    outlineVariant = Color(0xFF162032),
)

private val ThorTypography = Typography(
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun ThorMcpTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ThorDarkColorScheme,
        typography = ThorTypography,
        content = content,
    )
}
