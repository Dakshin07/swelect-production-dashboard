package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

val SpaceGroteskFontFamily = FontFamily(
    Font(R.font.space_grotesk, FontWeight.Normal),
    Font(R.font.space_grotesk, FontWeight.Bold)
)

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

@Immutable
data class SolarPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val card: Color,
    val card2: Color,
    val ink: Color,
    val mute: Color,
    val line: Color,
    val headStart: Color,
    val headMid: Color,
    val headEnd: Color,
    val inp: Color,
    val inpBorder: Color,
    val tot: Color,
    val ok: Color,
    val okSoft: Color,
    val ng: Color,
    val ngSoft: Color,
    val warn: Color,
    val warnSoft: Color,
    val accent: Color,
    val accentSoft: Color
)

val DarkSolarPalette = SolarPalette(
    bgTop = Color(0xFF102A4C),
    bgBottom = Color(0xFF060B14),
    card = Color(0xFF0F192D),
    card2 = Color(0xFF14223C),
    ink = Color(0xFFF8FAFC),
    mute = Color(0xFF94A3B8),
    line = Color(0xFF223556),
    headStart = Color(0xFF0F2942),
    headMid = Color(0xFF0E7490),
    headEnd = Color(0xFF0284C7),
    inp = Color(0xFF172540),
    inpBorder = Color(0xFF38BDF8),
    tot = Color(0xFF162744),
    ok = Color(0xFF10B981),
    okSoft = Color(0x2410B981),
    ng = Color(0xFFEF4444),
    ngSoft = Color(0x24EF4444),
    warn = Color(0xFFF59E0B),
    warnSoft = Color(0x26F59E0B),
    accent = Color(0xFF22D3EE),
    accentSoft = Color(0x2422D3EE)
)

val LightSolarPalette = SolarPalette(
    bgTop = Color(0xFFE2E8F0),
    bgBottom = Color(0xFFF8FAFC),
    card = Color(0xFFFFFFFF),
    card2 = Color(0xFFF8FAFC),
    ink = Color(0xFF0F172A),
    mute = Color(0xFF64748B),
    line = Color(0xFFCBD5E1),
    headStart = Color(0xFF0F172A),
    headMid = Color(0xFF0369A1),
    headEnd = Color(0xFF0284C7),
    inp = Color(0xFFFFFBEB),
    inpBorder = Color(0xFFD97706),
    tot = Color(0xFFE0F2FE),
    ok = Color(0xFF059669),
    okSoft = Color(0x1F059669),
    ng = Color(0xFFDC2626),
    ngSoft = Color(0x1FDC2626),
    warn = Color(0xFFD97706),
    warnSoft = Color(0x1FD97706),
    accent = Color(0xFF0284C7),
    accentSoft = Color(0x1A0284C7)
)

val LocalSolarPalette = staticCompositionLocalOf { DarkSolarPalette }

val ChartSeriesColors = listOf(
    Color(0xFF22D3EE),
    Color(0xFF10B981),
    Color(0xFFF59E0B),
    Color(0xFFA78BFA),
    Color(0xFFF472B6)
)

private val DarkMaterialColors = darkColorScheme(
    primary = Color(0xFF22D3EE),
    onPrimary = Color(0xFF051322),
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    tertiary = Color(0xFF10B981),
    background = Color(0xFF070D19),
    onBackground = Color(0xFFF8FAFC),
    surface = Color(0xFF0F192D),
    onSurface = Color(0xFFF8FAFC),
    surfaceVariant = Color(0xFF14223C),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF223556),
    error = Color(0xFFEF4444)
)

private val LightMaterialColors = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    secondary = Color(0xFF0369A1),
    onSecondary = Color.White,
    tertiary = Color(0xFF059669),
    background = Color(0xFFEEF2F7),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF64748B),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626)
)

val SolarTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp
    ),
    titleSmall = TextStyle(
        fontFamily = SpaceGroteskFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.6.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.5.sp
    )
)

@Composable
fun SolarReportTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkSolarPalette else LightSolarPalette
    val colorScheme = if (darkTheme) DarkMaterialColors else LightMaterialColors

    CompositionLocalProvider(LocalSolarPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SolarTypography,
            content = content
        )
    }
}
