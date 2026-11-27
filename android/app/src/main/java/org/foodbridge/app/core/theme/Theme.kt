package org.foodbridge.app.core.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val FoodBridgeLightColorScheme = lightColorScheme(
    primary = ForestGreenPrimary,
    onPrimary = TextOnDark,
    primaryContainer = ForestGreenContainer,
    onPrimaryContainer = ForestGreenOnContainer,
    secondary = SageMuted,
    onSecondary = TextOnDark,
    secondaryContainer = SageLightContainer,
    onSecondaryContainer = ForestGreenDeep,
    tertiary = UrgentAmber,
    onTertiary = TextOnDark,
    tertiaryContainer = UrgentAmberContainer,
    onTertiaryContainer = UrgentAmberText,
    background = WarmCanvas,
    onBackground = TextPrimary,
    surface = SurfacePureWhite,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceSubtle,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = SurfacePureWhite,
    surfaceContainerLow = SurfaceSubtle,
    surfaceContainer = SurfaceSubtle,
    surfaceContainerHigh = SurfaceHover,
    surfaceContainerHighest = BorderHairline,
    outline = BorderHairline,
    outlineVariant = BorderSubtle,
    error = DangerRed,
    onError = TextOnDark,
    errorContainer = DangerRedContainer,
    onErrorContainer = DangerRedText,
)

val FoodBridgeDarkColorScheme = darkColorScheme(
    primary = DarkForestPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkTextPrimary,
    tertiary = DarkAmber,
    onTertiary = DarkOnPrimary,
    tertiaryContainer = DarkAmberContainer,
    onTertiaryContainer = DarkOnAmberContainer,
    background = DarkCanvas,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceSubtle,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = DarkCanvas,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceSubtle,
    surfaceContainerHigh = DarkOutline,
    surfaceContainerHighest = DarkOutlineSubtle,
    outline = DarkOutline,
    outlineVariant = DarkOutlineSubtle,
    error = DarkError,
    onError = DarkOnPrimary,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer,
)

@Composable
fun FoodBridgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FoodBridgeDarkColorScheme else FoodBridgeLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
