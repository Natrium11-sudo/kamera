package de.jonte.kamera.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Ink = Color(0xFF0B0A09)
val InkSoft = Color(0xFF17140F)
val Paper = Color(0xFFFFF4E2)
val Accent = Color(0xFFFFB86B)
val AccentDeep = Color(0xFFE07A2F)
val PillBackground = Color(0xB3000000)
val PillBorder = Color(0x33FFFFFF)
val RecRed = Color(0xFFFF4D4D)

private val KameraColors = darkColorScheme(
    primary = Accent,
    onPrimary = Ink,
    secondary = AccentDeep,
    onSecondary = Ink,
    background = Ink,
    onBackground = Paper,
    surface = InkSoft,
    onSurface = Paper,
    surfaceVariant = InkSoft,
    onSurfaceVariant = Paper,
    outline = PillBorder,
)

private val KameraTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp),
)

@Composable
fun KameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = KameraColors,
        typography = KameraTypography,
        content = content,
    )
}
