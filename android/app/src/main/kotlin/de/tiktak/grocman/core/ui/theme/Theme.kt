package de.tiktak.grocman.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import de.tiktak.grocman.core.storage.ColorSchemeChoice

private val LightColors = lightColorScheme(
    primary = Color(0xFF2E6B4F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB1F1CF),
    onPrimaryContainer = Color(0xFF002113),
    secondary = Color(0xFF4D6357),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCFE9D9),
    onSecondaryContainer = Color(0xFF092016),
    tertiary = Color(0xFF3D6373),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC1E8FB),
    onTertiaryContainer = Color(0xFF001F29),
    background = Color(0xFFF7FAF6),
    onBackground = Color(0xFF181D1A),
    surface = Color(0xFFF7FAF6),
    onSurface = Color(0xFF181D1A),
    surfaceVariant = Color(0xFFDCE5DD),
    onSurfaceVariant = Color(0xFF404943),
    outline = Color(0xFF707973),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF95D5B3),
    onPrimary = Color(0xFF003824),
    primaryContainer = Color(0xFF10523A),
    onPrimaryContainer = Color(0xFFB1F1CF),
    secondary = Color(0xFFB4CCBE),
    onSecondary = Color(0xFF1F352A),
    secondaryContainer = Color(0xFF364B40),
    onSecondaryContainer = Color(0xFFCFE9D9),
    tertiary = Color(0xFFA5CCDF),
    onTertiary = Color(0xFF073543),
    tertiaryContainer = Color(0xFF244C5B),
    onTertiaryContainer = Color(0xFFC1E8FB),
    background = Color(0xFF101512),
    onBackground = Color(0xFFDFE4DF),
    surface = Color(0xFF101512),
    onSurface = Color(0xFFDFE4DF),
    surfaceVariant = Color(0xFF404943),
    onSurfaceVariant = Color(0xFFC0C9C1),
    outline = Color(0xFF8A938C),
)

/** Whether the dark scheme applies: the system's choice unless the user fixed one (A00.9, A01.6). */
@Composable
fun isDark(choice: ColorSchemeChoice): Boolean = when (choice) {
    ColorSchemeChoice.SYSTEM -> isSystemInDarkTheme()
    ColorSchemeChoice.LIGHT -> false
    ColorSchemeChoice.DARK -> true
}

/** Material 3, calm and functional: one green palette, light and dark (A00.9). */
@Composable
fun GrocmanTheme(choice: ColorSchemeChoice, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isDark(choice)) DarkColors else LightColors, content = content)
}
