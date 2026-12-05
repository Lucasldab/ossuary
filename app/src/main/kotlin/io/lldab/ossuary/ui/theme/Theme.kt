package io.lldab.ossuary.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp

internal val OssuaryColorScheme = darkColorScheme(
    background = Background,
    surface = Surface,
    surfaceVariant = SurfaceVariant,
    surfaceContainer = Surface,
    surfaceContainerHigh = SurfaceVariant,
    surfaceContainerHighest = SurfaceVariant,
    onBackground = OnBackground,
    onSurface = OnSurface,
    onSurfaceVariant = OnSurfaceMuted,
    primary = Violet,
    onPrimary = OnViolet,
    secondaryContainer = VioletContainer,
    onSecondaryContainer = OnBackground,
    outline = OnSurfaceMuted,
    outlineVariant = SurfaceVariant,
    error = ErrorRed,
)

// Square corners everywhere; 2 dp is the most anything gets.
private val SquareShapes = Shapes(
    extraSmall = RoundedCornerShape(0.dp),
    small = RoundedCornerShape(0.dp),
    medium = RoundedCornerShape(2.dp),
    large = RoundedCornerShape(2.dp),
    extraLarge = RoundedCornerShape(2.dp),
)

@Composable
fun OssuaryTheme(content: @Composable () -> Unit) {
    // Dark only, never dynamicDarkColorScheme().
    MaterialTheme(colorScheme = OssuaryColorScheme, typography = OssuaryTypography, shapes = SquareShapes) {
        // No Surface at the root: set the default content colour, or bare Icons draw black on black.
        CompositionLocalProvider(LocalContentColor provides OnBackground, content = content)
    }
}
