package app.fitwidth

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Paper = Color(0xFFF3EFE6)
private val Ink = Color(0xFF1C1915)
private val Amber = Color(0xFF8C4A12)
private val AmberContainer = Color(0xFFFFDCC4)
private val Pine = Color(0xFF3F5C4B)

private val Night = Color(0xFF121410)
private val NightSurface = Color(0xFF1B1E19)
private val NightAmber = Color(0xFFF0B429)
private val NightInk = Color(0xFF1C1404)

private val LightColors = lightColorScheme(
    primary = Amber,
    onPrimary = Color.White,
    primaryContainer = AmberContainer,
    onPrimaryContainer = Color(0xFF3A1D00),
    secondary = Pine,
    onSecondary = Color.White,
    background = Paper,
    onBackground = Ink,
    surface = Color(0xFFFFFCF7),
    onSurface = Ink,
    surfaceVariant = Color(0xFFE7E0D4),
    onSurfaceVariant = Color(0xFF564E45),
    outline = Color(0xFFC9C0B2),
    error = Color(0xFF9C2F2F),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkColors = darkColorScheme(
    primary = NightAmber,
    onPrimary = NightInk,
    primaryContainer = Color(0xFF3D3112),
    onPrimaryContainer = Color(0xFFFFE3A3),
    secondary = Color(0xFFB7D0C0),
    onSecondary = Color(0xFF143226),
    background = Night,
    onBackground = Color(0xFFECEAE3),
    surface = NightSurface,
    onSurface = Color(0xFFECEAE3),
    surfaceVariant = Color(0xFF2A2E28),
    onSurfaceVariant = Color(0xFFC4C7BC),
    outline = Color(0xFF3A3F38),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val AppShapes = Shapes(
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun FitWidthTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors,
        typography = Typography(),
        shapes = AppShapes,
        content = content,
    )
}
