package no.vardir.spor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val JournalGreen = Color(0xFF18372D)
internal val JournalLime = Color(0xFFCDE98D)
internal val JournalMist = Color(0xFFD2DFD3)

private val Light = lightColorScheme(
    primary = Color(0xFF23533F),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDECCD),
    onPrimaryContainer = Color(0xFF17382B),
    secondary = Color(0xFF71581E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF8EAC8),
    onSecondaryContainer = Color(0xFF4A350F),
    background = Color(0xFFF4F5EF),
    onBackground = Color(0xFF18241D),
    surface = Color(0xFFFBFCF7),
    onSurface = Color(0xFF18241D),
    surfaceVariant = Color(0xFFE8EDE3),
    onSurfaceVariant = Color(0xFF4B594E),
    surfaceContainerLow = Color(0xFFF1F3EB),
    surfaceContainerHigh = Color(0xFFE8EDE3),
    outline = Color(0xFF778479),
    outlineVariant = Color(0xFFCED8CD),
    error = Color(0xFF9A332D),
    errorContainer = Color(0xFFFBE5DF),
    onErrorContainer = Color(0xFF5E1C17)
)

private val Dark = darkColorScheme(
    primary = JournalLime,
    onPrimary = Color(0xFF22320F),
    primaryContainer = Color(0xFF294638),
    onPrimaryContainer = Color(0xFFD9F1CC),
    secondary = Color(0xFFF4D99C),
    onSecondary = Color(0xFF3D2C0C),
    secondaryContainer = Color(0xFF493A20),
    onSecondaryContainer = Color(0xFFF8EAC8),
    background = Color(0xFF141E19),
    onBackground = Color(0xFFE7EEE5),
    surface = Color(0xFF1C2821),
    onSurface = Color(0xFFE7EEE5),
    surfaceVariant = Color(0xFF28372E),
    onSurfaceVariant = Color(0xFFB7C8BA),
    surfaceContainerLow = Color(0xFF1A261F),
    surfaceContainerHigh = Color(0xFF29392F),
    outline = Color(0xFF829589),
    outlineVariant = Color(0xFF3F5547),
    error = Color(0xFFFFB4AA),
    errorContainer = Color(0xFF552924),
    onErrorContainer = Color(0xFFFFDBD4)
)

private val JournalTypography = Typography(
    displaySmall = TextStyle(fontSize = 40.sp, lineHeight = 43.sp, letterSpacing = (-1.8).sp,
        fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 25.sp, lineHeight = 30.sp, letterSpacing = (-0.6).sp,
        fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 26.sp, letterSpacing = (-0.35).sp,
        fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp)
)

@Composable
internal fun SporTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = JournalTypography,
        shapes = Shapes(
            small = RoundedCornerShape(9.dp),
            medium = RoundedCornerShape(14.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(26.dp)
        ),
        content = content
    )
}

@Composable
internal fun JournalMark(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(24.dp)) {
        val u = size.width / 24f
        val stroke = 1.8f * u
        drawRoundRect(color, Offset(5 * u, 3 * u), Size(15 * u, 18 * u),
            CornerRadius(3 * u), style = Stroke(stroke))
        for (y in listOf(8f, 12f, 16f)) {
            drawLine(color, Offset(2 * u, y * u), Offset(7 * u, y * u), stroke)
        }
        drawLine(color, Offset(10 * u, 9 * u), Offset(16 * u, 9 * u), stroke)
        drawLine(color, Offset(10 * u, 13 * u), Offset(14 * u, 13 * u), stroke)
    }
}

@Composable
internal fun CameraGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(23.dp)) {
        val u = size.width / 24f
        val stroke = 1.8f * u
        drawRoundRect(color, Offset(2 * u, 6 * u), Size(20 * u, 15 * u),
            CornerRadius(3 * u), style = Stroke(stroke))
        drawCircle(color, 3.6f * u, Offset(12 * u, 13.5f * u), style = Stroke(stroke))
        drawLine(color, Offset(8 * u, 3 * u), Offset(16 * u, 3 * u), stroke)
    }
}
