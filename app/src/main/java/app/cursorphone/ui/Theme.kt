package app.cursorphone.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Палитра под логотип: сирень / lavender + indigo
private val LogoPurple = Color(0xFF9B7DFF)
private val LogoLavender = Color(0xFFC4B5FD)
private val LogoIndigo = Color(0xFF2F2A5A)
private val SoftLilac = Color(0xFFF6F2FF)
private val SoftSurface = Color(0xFFFFFFFF)
private val SoftBubbleMine = Color(0xFF8B6CFF)
private val SoftBubbleOther = Color(0xFFEDE7FF)

private val LightColors = lightColorScheme(
    primary = LogoPurple,
    onPrimary = Color.White,
    primaryContainer = SoftBubbleOther,
    onPrimaryContainer = LogoIndigo,
    secondary = LogoIndigo,
    onSecondary = Color.White,
    secondaryContainer = LogoLavender.copy(alpha = 0.35f),
    onSecondaryContainer = LogoIndigo,
    tertiary = LogoLavender,
    background = SoftLilac,
    onBackground = LogoIndigo,
    surface = SoftSurface,
    onSurface = LogoIndigo,
    surfaceVariant = SoftBubbleOther,
    onSurfaceVariant = LogoIndigo.copy(alpha = 0.75f),
    outline = LogoLavender,
    error = Color(0xFFB3261E),
)

private val DarkColors = darkColorScheme(
    primary = LogoLavender,
    onPrimary = LogoIndigo,
    primaryContainer = Color(0xFF4A3F7A),
    onPrimaryContainer = SoftLilac,
    secondary = LogoLavender,
    onSecondary = LogoIndigo,
    background = Color(0xFF1A1630),
    onBackground = SoftLilac,
    surface = Color(0xFF241E3D),
    onSurface = SoftLilac,
    surfaceVariant = Color(0xFF342B55),
    onSurfaceVariant = SoftLilac.copy(alpha = 0.8f),
    outline = Color(0xFF6B5F9A),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

private val DarkBubbleMine = Color(0xFF7C64E8)
private val DarkBubbleOther = Color(0xFF3A3158)

data class BubbleColors(
    val mine: Color,
    val onMine: Color,
    val other: Color,
    val onOther: Color,
)

@Composable
fun chatBubbleColors(): BubbleColors {
    return if (isSystemInDarkTheme()) {
        BubbleColors(
            mine = DarkBubbleMine,
            onMine = Color.White,
            other = DarkBubbleOther,
            onOther = SoftLilac,
        )
    } else {
        BubbleColors(
            mine = SoftBubbleMine,
            onMine = Color.White,
            other = SoftBubbleOther,
            onOther = LogoIndigo,
        )
    }
}

@Composable
fun CursorPhoneTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        shapes = AppShapes,
        content = content,
    )
}
