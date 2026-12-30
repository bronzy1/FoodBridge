package org.foodbridge.app.core.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val FoodBridgeLightColorScheme = lightColorScheme(
    primary = PrdForestGreen,
    onPrimary = PrdWarmIvory,
    primaryContainer = PrdForestContainer,
    onPrimaryContainer = PrdForestOnContainer,
    secondary = PrdSage,
    onSecondary = PrdCharcoal,
    secondaryContainer = PrdSageContainer,
    onSecondaryContainer = PrdForestDeep,
    tertiary = PrdHarvestText,
    onTertiary = PrdWarmIvory,
    tertiaryContainer = PrdHarvestContainer,
    onTertiaryContainer = PrdHarvestOnContainer,
    background = PrdWarmIvory,
    onBackground = PrdCharcoal,
    surface = SurfacePureWhite,
    onSurface = PrdCharcoal,
    surfaceVariant = SurfaceSubtle,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = SurfacePureWhite,
    surfaceContainerLow = PrdWarmIvory,
    surfaceContainer = SurfaceSubtle,
    surfaceContainerHigh = SurfaceHover,
    surfaceContainerHighest = PrdDivider,
    outline = PrdDivider,
    outlineVariant = PrdSageBorder,
    error = DangerRed,
    onError = SurfacePureWhite,
    errorContainer = DangerRedContainer,
    onErrorContainer = DangerRedText,
)

val FoodBridgeDarkColorScheme = darkColorScheme(
    primary = PrdDarkPrimary,
    onPrimary = PrdDarkOnPrimary,
    primaryContainer = PrdDarkPrimaryContainer,
    onPrimaryContainer = PrdDarkOnPrimaryContainer,
    secondary = PrdSage,
    onSecondary = PrdDarkOnPrimary,
    secondaryContainer = PrdDarkSecondaryContainer,
    onSecondaryContainer = PrdDarkOnSecondaryContainer,
    tertiary = PrdHarvest,
    onTertiary = Color(0xFF251A09),
    tertiaryContainer = PrdDarkHarvestContainer,
    onTertiaryContainer = PrdDarkOnHarvestContainer,
    background = PrdDarkCanvas,
    onBackground = PrdDarkTextPrimary,
    surface = PrdDarkSurface,
    onSurface = PrdDarkTextPrimary,
    surfaceVariant = PrdDarkSurfaceElevated,
    onSurfaceVariant = PrdDarkTextSecondary,
    surfaceContainerLowest = PrdDarkCanvas,
    surfaceContainerLow = PrdDarkSurface,
    surfaceContainer = PrdDarkSurfaceElevated,
    surfaceContainerHigh = PrdDarkSurfaceHigh,
    surfaceContainerHighest = PrdDarkDividerSubtle,
    outline = PrdDarkDivider,
    outlineVariant = PrdDarkDividerSubtle,
    error = DarkError,
    onError = Color(0xFF3D100D),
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
        shapes = FoodBridgeShapes,
        content = content
    )
}
