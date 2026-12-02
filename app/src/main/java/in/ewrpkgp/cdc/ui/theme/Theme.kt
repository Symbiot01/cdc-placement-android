package `in`.ewrpkgp.cdc.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val CdcNavy = Color(0xFF0B1F3A)
val CdcNavyLight = Color(0xFF12305A)
val CdcAmber = Color(0xFFF59E0B)
val CdcBlue = Color(0xFF1D4ED8)
val CdcViolet = Color(0xFF6D28D9)
val CdcEmerald = Color(0xFF047857)
val CdcRed = Color(0xFFDC2626)
val CdcSlateBg = Color(0xFFF1F5F9)
val CdcCardBorder = Color(0xFFE2E8F0)
val CdcTextPrimary = Color(0xFF0F172A)
val CdcTextMuted = Color(0xFF475569)

private val CdcColorScheme = lightColorScheme(
    primary = CdcBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = CdcViolet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF4C1D95),
    tertiary = CdcAmber,
    onTertiary = CdcNavy,
    background = CdcSlateBg,
    onBackground = CdcTextPrimary,
    surface = Color.White,
    onSurface = CdcTextPrimary,
    surfaceVariant = Color(0xFFF8FAFC),
    onSurfaceVariant = CdcTextMuted,
    outline = CdcCardBorder,
    error = CdcRed,
    onError = Color.White,
)

private val CdcTypography = Typography(
    titleMedium = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.2).sp,
    ),
    titleSmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Bold,
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelMedium = TextStyle(
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Bold,
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
    ),
)

@Composable
fun CdcTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CdcColorScheme,
        typography = CdcTypography,
        content = content,
    )
}
