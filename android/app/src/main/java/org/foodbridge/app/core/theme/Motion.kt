package org.foodbridge.app.core.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer

val LocalReducedMotion = staticCompositionLocalOf { false }

object FoodBridgeMotion {
    private val CalmEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)

    fun <T> calmTween(
        reducedMotion: Boolean,
        durationMillis: Int = 260
    ): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else tween(durationMillis = durationMillis, easing = CalmEasing)

    fun <T> gentleSpring(reducedMotion: Boolean): FiniteAnimationSpec<T> =
        if (reducedMotion) snap() else spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        )

    fun enterScreen(reducedMotion: Boolean): EnterTransition =
        if (reducedMotion) {
            fadeIn(animationSpec = snap())
        } else {
            fadeIn(animationSpec = tween(220, easing = CalmEasing)) +
                slideInHorizontally(animationSpec = tween(260, easing = CalmEasing)) { it / 14 }
        }

    fun exitScreen(reducedMotion: Boolean): ExitTransition =
        if (reducedMotion) {
            fadeOut(animationSpec = snap())
        } else {
            fadeOut(animationSpec = tween(160)) +
                slideOutHorizontally(animationSpec = tween(220, easing = CalmEasing)) { -it / 18 }
        }

    fun popEnterScreen(reducedMotion: Boolean): EnterTransition =
        if (reducedMotion) {
            fadeIn(animationSpec = snap())
        } else {
            fadeIn(animationSpec = tween(200)) +
                slideInHorizontally(animationSpec = tween(240, easing = CalmEasing)) { -it / 16 }
        }

    fun popExitScreen(reducedMotion: Boolean): ExitTransition =
        if (reducedMotion) {
            fadeOut(animationSpec = snap())
        } else {
            fadeOut(animationSpec = tween(160)) +
                slideOutHorizontally(animationSpec = tween(220, easing = CalmEasing)) { it / 14 }
        }

    fun isSystemReducedMotion(context: Context): Boolean {
        return try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Tactile, restrained press feedback deferred directly to the graphics draw layer.
 * Respects reduced-motion preference with zero recomposition or layout invalidation during press.
 */
fun Modifier.calmPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.975f
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed && !reducedMotion) pressedScale else 1f,
        animationSpec = FoodBridgeMotion.gentleSpring(reducedMotion),
        label = "calmPressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun ProvideMotionPreference(
    reducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalReducedMotion provides reducedMotion, content = content)
}
