package org.foodbridge.app.ui.screens.auth

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.delay
import org.foodbridge.app.core.location.GeocoderService
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.theme.*
import org.foodbridge.app.ui.components.*

private object AuthPalette {
    val Obsidian = Color(0xFF0A0A09)
    val Charcoal = Color(0xFF131312)
    val Graphite = Color(0xFF1C1C1A)
    val GraphiteActive = Color(0xFF262623)
    val Hairline = Color(0xFF2B2B28)
    val HairlineBright = Color(0xFF474640)
    val Bone = Color(0xFFF6F5F1)
    val BoneMuted = Color(0xFFD6D4CC)
    val Silver = Color(0xFFA6A49B)
    val Ash = Color(0xFF918F86)
    val ErrorInk = Color(0xFFFCA5A5)
    val ErrorBg = Color(0xFF2D1616)
    val ErrorStroke = Color(0xFF7F1D1D)
}

private val ExpoOutEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val SmoothEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/**
 * Forces light-on-dark system bar icons while full-bleed obsidian auth screens are mounted,
 * then restores the host theme's bar appearance on disposal.
 */
@Composable
private fun ObsidianSystemBars(restoreLightBars: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(restoreLightBars) {
            val window = (view.context as? Activity)?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            controller?.isAppearanceLightStatusBars = false
            controller?.isAppearanceLightNavigationBars = false
            onDispose {
                controller?.isAppearanceLightStatusBars = restoreLightBars
                controller?.isAppearanceLightNavigationBars = restoreLightBars
            }
        }
    }
}

/**
 * Bespoke geometric FoodBridge bridge-span monogram rendered with [PathMeasure] trim animation.
 */
@Composable
private fun FoodBridgeBridgeEmblem(
    modifier: Modifier = Modifier,
    color: Color = AuthPalette.Bone,
    progress: Float = 1f,
    strokeDp: Dp = 2.dp
) {
    val outerPath = remember { Path() }
    val basePath = remember { Path() }
    val innerArchPath = remember { Path() }
    val drawPath = remember { Path() }
    val measure = remember { PathMeasure() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokePx = strokeDp.toPx()

        outerPath.reset()
        outerPath.moveTo(w * 0.14f, h * 0.66f)
        outerPath.quadraticBezierTo(w * 0.50f, h * 0.14f, w * 0.86f, h * 0.66f)

        innerArchPath.reset()
        innerArchPath.moveTo(w * 0.30f, h * 0.66f)
        innerArchPath.quadraticBezierTo(w * 0.50f, h * 0.38f, w * 0.70f, h * 0.66f)

        basePath.reset()
        basePath.moveTo(w * 0.10f, h * 0.74f)
        basePath.lineTo(w * 0.90f, h * 0.74f)

        val trim = progress.coerceIn(0f, 1f)
        listOf(outerPath to 1f, innerArchPath to 0.75f, basePath to 0.55f).forEach { (src, alpha) ->
            measure.setPath(src, false)
            drawPath.reset()
            measure.getSegment(0f, measure.length * trim, drawPath, true)
            drawPath(
                path = drawPath,
                color = color.copy(alpha = alpha),
                style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

// ==========================================
// 1. SPLASH SCREEN — Monochrome Film Leader
// ==========================================
@Composable
fun SplashScreen(
    authViewModel: AuthViewModel = viewModel(),
    onDestinationResolved: (StartupDestination) -> Unit
) {
    val restoreLightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val reducedMotion = LocalReducedMotion.current

    ObsidianSystemBars(restoreLightBars)

    LaunchedEffect(Unit) {
        delay(900)
        val destination = authViewModel.resolveStartupDestination()
        onDestinationResolved(destination)
    }

    val strokeReveal = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val wipeProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            strokeReveal.animateTo(1f, tween(650, easing = ExpoOutEasing))
        }
    }
    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            wipeProgress.animateTo(1f, tween(880, easing = LinearEasing))
        }
    }

    FoodBridgeTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AuthPalette.Obsidian),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 36.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AuthPalette.Charcoal)
                        .border(1.dp, AuthPalette.Hairline, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    FoodBridgeBridgeEmblem(
                        modifier = Modifier.size(38.dp),
                        color = AuthPalette.Bone,
                        progress = strokeReveal.value,
                        strokeDp = 2.2.dp
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = "FOODBRIDGE",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AuthPalette.Bone,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 5.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "KERALA SURPLUS DISPATCH",
                    style = MaterialTheme.typography.labelSmall,
                    color = AuthPalette.Silver,
                    letterSpacing = 2.2.sp
                )

                Spacer(modifier = Modifier.height(34.dp))

                // Minimal single hairline leader wipe
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(1.5.dp)
                        .clip(CircleShape)
                        .background(AuthPalette.Hairline)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(wipeProgress.value)
                            .background(AuthPalette.Bone)
                    )
                }
            }
        }
    }
}

// ==========================================
// 2. ONBOARDING HERO SCREEN — B&W Kinetic Choreography
// ==========================================
private data class DispatchSimulationFrame(
    val route: String,
    val meta: String,
    val coordinates: String
)

private val simulatedDispatches = listOf(
    DispatchSimulationFrame(
        route = "Kowdiar  →  Karunalayam, Pattom",
        meta = "18 meals · Thermal pack · 6 min ETA",
        coordinates = "8.5241° N  76.9602° E"
    ),
    DispatchSimulationFrame(
        route = "Palayam Kitchen  →  East Fort Aid",
        meta = "42 portions · Volunteer en route",
        coordinates = "8.5022° N  76.9522° E"
    ),
    DispatchSimulationFrame(
        route = "Kazhakkoottam  →  Medical College",
        meta = "25 meals · Cold-chain verified",
        coordinates = "8.5686° N  76.8731° E"
    )
)

/**
 * Full-bleed monochrome dispatch choreography stage using pre-allocated Paths and PathMeasures
 * so 120Hz frame updates stay allocation-free.
 */
@Composable
private fun DispatchStageCanvas(
    introDraw: Float,
    cycleFraction: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "dispatchStage")
    val ringRotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(42000, easing = LinearEasing), RepeatMode.Restart),
        label = "ringRot"
    )
    val packetClock by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4800, easing = LinearEasing), RepeatMode.Restart),
        label = "packetClock"
    )
    val subtleBreathe by infinite.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = SmoothEaseInOut), RepeatMode.Reverse),
        label = "nodeBreathe"
    )

    // Pre-allocate path instances once across recompositions for smooth frame pacing
    val spanPaths = remember { List(3) { Path() } }
    val trailPath = remember { Path() }
    val measure = remember { PathMeasure() }
    val ringDash = remember { PathEffect.dashPathEffect(floatArrayOf(5f, 9f), 0f) }
    val arcGuideDash = remember { PathEffect.dashPathEffect(floatArrayOf(3f, 7f), 0f) }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val minDim = min(w, h)
        val focalCenter = Offset(w * 0.56f, h * 0.48f)

        // Subtle architectural vertical coordinate lines
        val colFractions = listOf(0.16f, 0.50f, 0.84f)
        colFractions.forEach { fx ->
            drawLine(
                color = AuthPalette.Bone.copy(alpha = 0.045f),
                start = Offset(w * fx, 0f),
                end = Offset(w * fx, h),
                strokeWidth = 1f
            )
        }
        drawLine(
            color = AuthPalette.Bone.copy(alpha = 0.055f),
            start = Offset(0f, h * 0.52f),
            end = Offset(w, h * 0.52f),
            strokeWidth = 1f
        )

        // Viewfinder corner fiducial brackets
        val pad = 16.dp.toPx()
        val tick = 10.dp.toPx()
        val fidColor = AuthPalette.Bone.copy(alpha = 0.22f * introDraw)
        drawFiducialCorners(w, h, pad, tick, fidColor)

        // Soft radial studio spot behind the astrolabe hub
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(AuthPalette.Bone.copy(alpha = 0.075f * subtleBreathe), Color.Transparent),
                center = focalCenter,
                radius = minDim * 0.62f
            ),
            radius = minDim * 0.62f,
            center = focalCenter
        )

        // Counter-rotating dashed meridian astrolabe rings
        val rot = if (reducedMotion) 18f else ringRotation
        rotate(degrees = rot, pivot = focalCenter) {
            drawCircle(
                color = AuthPalette.Bone.copy(alpha = 0.14f * introDraw),
                radius = minDim * 0.44f,
                center = focalCenter,
                style = Stroke(width = 1.dp.toPx(), pathEffect = ringDash)
            )
            // Cardinal precision hairline ticks
            for (angleIdx in 0 until 4) {
                val rad = angleIdx * (PI / 2.0)
                val innerR = minDim * 0.41f
                val outerR = minDim * 0.47f
                drawLine(
                    color = AuthPalette.Bone.copy(alpha = 0.26f * introDraw),
                    start = Offset(
                        focalCenter.x + (innerR * cos(rad)).toFloat(),
                        focalCenter.y + (innerR * sin(rad)).toFloat()
                    ),
                    end = Offset(
                        focalCenter.x + (outerR * cos(rad)).toFloat(),
                        focalCenter.y + (outerR * sin(rad)).toFloat()
                    ),
                    strokeWidth = 1.2.dp.toPx()
                )
            }
        }
        rotate(degrees = -rot * 1.4f, pivot = focalCenter) {
            val innerR = minDim * 0.30f
            drawArc(
                color = AuthPalette.Bone.copy(alpha = 0.19f * introDraw),
                startAngle = 15f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(focalCenter.x - innerR, focalCenter.y - innerR),
                size = Size(innerR * 2f, innerR * 2f),
                style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = AuthPalette.Bone.copy(alpha = 0.19f * introDraw),
                startAngle = 195f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(focalCenter.x - innerR, focalCenter.y - innerR),
                size = Size(innerR * 2f, innerR * 2f),
                style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Dispatch hub nodes
        val westNode = Offset(w * 0.13f, h * 0.62f)
        val northNode = Offset(w * 0.42f, h * 0.24f)
        val hubNode = focalCenter
        val eastNode = Offset(w * 0.88f, h * 0.56f)
        val southNode = Offset(w * 0.66f, h * 0.82f)

        // Span 0: West donor -> Central relay hub
        spanPaths[0].reset()
        spanPaths[0].moveTo(westNode.x, westNode.y)
        spanPaths[0].quadraticBezierTo(w * 0.25f, h * 0.20f, hubNode.x, hubNode.y)

        // Span 1: North kitchen -> East shelter
        spanPaths[1].reset()
        spanPaths[1].moveTo(northNode.x, northNode.y)
        spanPaths[1].quadraticBezierTo(w * 0.74f, h * 0.16f, eastNode.x, eastNode.y)

        // Span 2: Hub -> South care home & west bypass
        spanPaths[2].reset()
        spanPaths[2].moveTo(westNode.x, westNode.y)
        spanPaths[2].cubicTo(w * 0.36f, h * 0.86f, w * 0.54f, h * 0.78f, southNode.x, southNode.y)

        val packetOffsets = listOf(0.0f, 0.34f, 0.68f)
        val targets = listOf(hubNode, eastNode, southNode)

        // Draw curved guide arches + sweeping tapered comet tails
        spanPaths.forEachIndexed { idx, srcPath ->
            measure.setPath(srcPath, false)
            val totalLen = measure.length
            if (totalLen <= 0f) return@forEachIndexed

            // Intro stroke draw
            trailPath.reset()
            measure.getSegment(0f, totalLen * introDraw.coerceIn(0f, 1f), trailPath, true)
            drawPath(
                path = trailPath,
                color = AuthPalette.Bone.copy(alpha = 0.20f),
                style = Stroke(width = 1.dp.toPx(), pathEffect = arcGuideDash, cap = StrokeCap.Round)
            )

            // Active luminous comet packet on this arc
            val snapshotPhases = listOf(0.45f, 0.76f, 0.92f)
            val rawPhase = if (reducedMotion) snapshotPhases[idx] else (packetClock + packetOffsets[idx]) % 1f
            val travelT = SmoothEaseInOut.transform(rawPhase)
            val headDist = totalLen * travelT
            val trailLen = totalLen * 0.24f
            val tailStart = max(0f, headDist - trailLen)

            if (introDraw > 0.85f) {
                // Halo beam behind comet
                trailPath.reset()
                measure.getSegment(tailStart, headDist, trailPath, true)
                drawPath(
                    path = trailPath,
                    color = AuthPalette.Bone.copy(alpha = 0.28f),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
                // Razor white core beam
                trailPath.reset()
                measure.getSegment(max(0f, headDist - trailLen * 0.55f), headDist, trailPath, true)
                drawPath(
                    path = trailPath,
                    color = AuthPalette.Bone.copy(alpha = 0.92f),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Arrival shockwave ripple when packet closes into endpoint
            if (introDraw > 0.9f) {
                val arrivalProgress = when {
                    rawPhase > 0.84f -> (rawPhase - 0.84f) / 0.36f
                    rawPhase < 0.20f -> (rawPhase + 0.16f) / 0.36f
                    else -> -1f
                }
                if (arrivalProgress in 0f..1f) {
                    val easeOut = 1f - (1f - arrivalProgress) * (1f - arrivalProgress)
                    val rippleR = (5f + 22f * easeOut).dp.toPx()
                    val rippleAlpha = (1f - easeOut) * 0.55f
                    drawCircle(
                        color = AuthPalette.Bone.copy(alpha = rippleAlpha),
                        radius = rippleR,
                        center = targets[idx],
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
            }
        }

        // Precision waypoint nodes (outer ring + solid core)
        val activeIdx = ((cycleFraction * 3f).toInt()) % targets.size
        listOf(westNode, northNode, hubNode, eastNode, southNode).forEach { pt ->
            val isHub = pt == hubNode
            val isFocusedTarget = targets[activeIdx] == pt
            val baseRadius = if (isHub) 4.2.dp.toPx() else 2.8.dp.toPx()
            val ringRadius = if (isHub || isFocusedTarget) 10.dp.toPx() else 6.5.dp.toPx()

            drawCircle(
                color = AuthPalette.Obsidian,
                radius = ringRadius,
                center = pt
            )
            drawCircle(
                color = AuthPalette.Bone.copy(alpha = if (isFocusedTarget || isHub) 0.55f * subtleBreathe else 0.24f),
                radius = ringRadius,
                center = pt,
                style = Stroke(width = if (isFocusedTarget) 1.3.dp.toPx() else 0.9.dp.toPx())
            )
            drawCircle(
                color = AuthPalette.Bone.copy(alpha = if (isFocusedTarget || isHub) 1f else 0.72f),
                radius = baseRadius,
                center = pt
            )
        }
    }
}

private fun DrawScope.drawFiducialCorners(
    w: Float,
    h: Float,
    pad: Float,
    tick: Float,
    color: Color
) {
    val strokeW = 1.dp.toPx()
    // Top-left
    drawLine(color, Offset(pad, pad), Offset(pad + tick, pad), strokeW)
    drawLine(color, Offset(pad, pad), Offset(pad, pad + tick), strokeW)
    // Top-right
    drawLine(color, Offset(w - pad - tick, pad), Offset(w - pad, pad), strokeW)
    drawLine(color, Offset(w - pad, pad), Offset(w - pad, pad + tick), strokeW)
    // Bottom-left
    drawLine(color, Offset(pad, h - pad), Offset(pad + tick, h - pad), strokeW)
    drawLine(color, Offset(pad, h - pad - tick), Offset(pad, h - pad), strokeW)
    // Bottom-right
    drawLine(color, Offset(w - pad - tick, h - pad), Offset(w - pad, h - pad), strokeW)
    drawLine(color, Offset(w - pad, h - pad - tick), Offset(w - pad, h - pad), strokeW)
}

/**
 * Masked baseline upward slide-reveal matching Swiss / Apple keynote headline choreography.
 */
@Composable
private fun MaskedBaselineReveal(
    visible: Boolean,
    delayMs: Int,
    reducedMotion: Boolean,
    content: @Composable () -> Unit
) {
    Box(modifier = Modifier.clipToBounds()) {
        AnimatedVisibility(
            visible = visible,
            enter = if (reducedMotion) {
                fadeIn(snap())
            } else {
                fadeIn(tween(380, delayMillis = delayMs, easing = ExpoOutEasing)) +
                    slideInVertically(
                        animationSpec = tween(520, delayMillis = delayMs, easing = ExpoOutEasing),
                        initialOffsetY = { it }
                    )
            },
            exit = fadeOut(snap())
        ) {
            content()
        }
    }
}

@Composable
fun OnboardingScreen(
    onCreateAccount: (() -> Unit)? = null,
    onLogIn: (() -> Unit)? = null,
    onGetStarted: () -> Unit = {}
) {
    val restoreLightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val reducedMotion = LocalReducedMotion.current
    val staticSnapshot = reducedMotion || LocalInspectionMode.current
    ObsidianSystemBars(restoreLightBars)

    // Preserve compatibility if a legacy caller passes only onGetStarted
    val handleCreateAccount = onCreateAccount ?: onGetStarted
    val handleLogIn = onLogIn ?: onGetStarted

    val stageDraw = remember { Animatable(if (staticSnapshot) 1f else 0f) }
    var stageRevealed by remember { mutableStateOf(staticSnapshot) }
    var routeIndex by remember { mutableIntStateOf(0) }
    var cycleProgress by remember { mutableFloatStateOf(if (staticSnapshot) 0.62f else 0f) }
    var mealsRoutedCount by remember { mutableIntStateOf(if (staticSnapshot) 1247 else 820) }

    LaunchedEffect(staticSnapshot) {
        if (staticSnapshot) {
            stageDraw.snapTo(1f)
            stageRevealed = true
            mealsRoutedCount = 1247
            cycleProgress = 0.62f
            return@LaunchedEffect
        }
        stageRevealed = true
        stageDraw.animateTo(1f, tween(950, easing = ExpoOutEasing))
    }

    // Smooth tabular number count-up
    LaunchedEffect(staticSnapshot) {
        if (staticSnapshot) return@LaunchedEffect
        val anim = Animatable(820f)
        anim.animateTo(1247f, tween(1150, delayMillis = 160, easing = ExpoOutEasing)) {
            mealsRoutedCount = value.toInt()
        }
    }

    // Live dispatch ticker loop synced cleanly with sweep progress bar
    LaunchedEffect(staticSnapshot) {
        if (staticSnapshot) return@LaunchedEffect
        while (true) {
            val sweepAnim = Animatable(0f)
            sweepAnim.animateTo(1f, tween(3400, easing = LinearEasing)) {
                cycleProgress = value
            }
            routeIndex = (routeIndex + 1) % simulatedDispatches.size
            cycleProgress = 0f
        }
    }

    // Subtle shimmer pass on the primary Create Account button once hero settles
    val sheenOffset = remember { Animatable(-0.6f) }
    LaunchedEffect(reducedMotion) {
        if (!reducedMotion) {
            delay(750)
            sheenOffset.animateTo(1.6f, tween(850, easing = SmoothEaseInOut))
        }
    }

    val activeFrame = simulatedDispatches[routeIndex]
    val livePulseTransition = rememberInfiniteTransition(label = "liveDot")
    val liveDotAlpha by livePulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = SmoothEaseInOut), RepeatMode.Reverse),
        label = "liveDotAlpha"
    )

    val createInteraction = remember { MutableInteractionSource() }
    val createPressed by createInteraction.collectIsPressedAsState()
    val arrowShift by animateDpAsState(
        targetValue = if (createPressed && !reducedMotion) 4.dp else 0.dp,
        animationSpec = FoodBridgeMotion.gentleSpring(reducedMotion),
        label = "createArrowShift"
    )
    val loginInteraction = remember { MutableInteractionSource() }

    FoodBridgeTheme(darkTheme = true) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(AuthPalette.Obsidian)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val viewportHeight = maxHeight
            val stageHeight = (viewportHeight * 0.36f).coerceIn(172.dp, 320.dp)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = viewportHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // ── Top Navigation Brand Strip ────────────────────────────────
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AuthPalette.Charcoal)
                                    .border(1.dp, AuthPalette.Hairline, RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                FoodBridgeBridgeEmblem(
                                    modifier = Modifier.size(18.dp),
                                    color = AuthPalette.Bone,
                                    progress = stageDraw.value,
                                    strokeDp = 1.6.dp
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "FOODBRIDGE",
                                style = MaterialTheme.typography.labelLarge,
                                color = AuthPalette.Bone,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.sp
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(AuthPalette.Charcoal)
                                .border(1.dp, AuthPalette.Hairline, RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            AuthPalette.Bone.copy(
                                                alpha = if (reducedMotion) 0.9f else liveDotAlpha
                                            )
                                        )
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "TRIVANDRUM",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AuthPalette.Silver,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.1.sp
                                )
                            }
                        }
                    }

                    // ── Upper Dedicated Kinetic Dispatch Viewport ─────────────────
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(stageHeight)
                            .padding(horizontal = 16.dp)
                    ) {
                        DispatchStageCanvas(
                            introDraw = stageDraw.value,
                            cycleFraction = routeIndex / 3f + cycleProgress / 3f,
                            reducedMotion = staticSnapshot,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Subtle coordinate tag anchored at bottom-right inside frame
                        AnimatedContent(
                            targetState = activeFrame.coordinates,
                            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
                            label = "coordTicker",
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 26.dp, bottom = 22.dp)
                        ) { coords ->
                            Text(
                                text = coords,
                                style = MaterialTheme.typography.labelSmall,
                                color = AuthPalette.Ash,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp
                            )
                        }
                    }
                }

                // ── Bottom Editorial Typographic & Action Block ───────────────
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 6.dp, bottom = 20.dp)
                ) {
                    MaskedBaselineReveal(stageRevealed, delayMs = 40, reducedMotion = reducedMotion) {
                        Text(
                            text = "KERALA SURPLUS RESCUE NETWORK",
                            style = MaterialTheme.typography.labelSmall,
                            color = AuthPalette.Silver,
                            letterSpacing = 1.6.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    MaskedBaselineReveal(stageRevealed, delayMs = 90, reducedMotion = reducedMotion) {
                        Text(
                            text = "Zero surplus",
                            fontSize = 36.sp,
                            lineHeight = 40.sp,
                            fontWeight = FontWeight.Normal,
                            letterSpacing = (-1.1).sp,
                            color = AuthPalette.BoneMuted
                        )
                    }
                    MaskedBaselineReveal(stageRevealed, delayMs = 160, reducedMotion = reducedMotion) {
                        Text(
                            text = "left behind.",
                            fontSize = 40.sp,
                            lineHeight = 44.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = (-1.4).sp,
                            color = AuthPalette.Bone,
                            modifier = Modifier.semantics { heading() }
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    MaskedBaselineReveal(stageRevealed, delayMs = 230, reducedMotion = reducedMotion) {
                        Text(
                            text = "Real-time pickup routing uniting kitchens, volunteer riders, and verified shelters.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AuthPalette.Silver,
                            lineHeight = 20.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Live monochrome dispatch ticker card
                    MaskedBaselineReveal(stageRevealed, delayMs = 290, reducedMotion = reducedMotion) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AuthPalette.Charcoal)
                                .border(1.dp, AuthPalette.Hairline, RoundedCornerShape(14.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "ACTIVE DISPATCH",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AuthPalette.Ash,
                                    fontSize = 10.sp,
                                    letterSpacing = 1.1.sp
                                )
                                Text(
                                    text = "%,d MEALS ROUTED".format(mealsRoutedCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AuthPalette.Bone,
                                    fontSize = 10.5.sp,
                                    letterSpacing = 0.8.sp
                                )
                            }

                            HorizontalDivider(color = AuthPalette.Hairline, thickness = 1.dp)

                            AnimatedContent(
                                targetState = activeFrame,
                                transitionSpec = {
                                    if (reducedMotion) {
                                        fadeIn(snap()) togetherWith fadeOut(snap())
                                    } else {
                                        (fadeIn(tween(260, easing = ExpoOutEasing)) +
                                            slideInVertically(tween(300, easing = ExpoOutEasing)) { it / 2 }) togetherWith
                                            (fadeOut(tween(150)) +
                                                slideOutVertically(tween(200)) { -it / 2 })
                                    }
                                },
                                label = "liveRouteFrame"
                            ) { frame ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp)
                                ) {
                                    Text(
                                        text = frame.route,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = AuthPalette.Bone,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = frame.meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AuthPalette.Silver,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Synchronized hairline progress sweep along bottom card border
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(AuthPalette.Hairline)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(if (reducedMotion) 1f else cycleProgress)
                                        .background(AuthPalette.Bone.copy(alpha = 0.85f))
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Two Hero Action Buttons: Create Account + Log In
                    MaskedBaselineReveal(stageRevealed, delayMs = 340, reducedMotion = reducedMotion) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .calmPressScale(createInteraction)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(AuthPalette.Bone)
                            ) {
                                // Subtle architectural sheen pass on arrival
                                Canvas(modifier = Modifier.matchParentSize()) {
                                    val sheen = sheenOffset.value
                                    if (!reducedMotion && sheen in -0.5f..1.5f) {
                                        val startX = size.width * sheen
                                        drawRect(
                                            brush = Brush.linearGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.White.copy(alpha = 0.45f),
                                                    Color.Transparent
                                                ),
                                                start = Offset(startX - 80f, 0f),
                                                end = Offset(startX + 80f, size.height)
                                            )
                                        )
                                    }
                                }

                                Button(
                                    onClick = handleCreateAccount,
                                    interactionSource = createInteraction,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = AuthPalette.Obsidian
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
                                ) {
                                    Text(
                                        text = "Create Account",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        letterSpacing = 0.1.sp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .offset { IntOffset(arrowShift.roundToPx(), 0) }
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = handleLogIn,
                                interactionSource = loginInteraction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 54.dp)
                                    .calmPressScale(loginInteraction),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, AuthPalette.HairlineBright),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = AuthPalette.Charcoal,
                                    contentColor = AuthPalette.Bone
                                )
                            ) {
                                Text(
                                    text = "Log In",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.5.sp,
                                    letterSpacing = 0.1.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "5 instant offline demo roles available inside Log In",
                        style = MaterialTheme.typography.labelSmall,
                        color = AuthPalette.Silver,
                        fontWeight = FontWeight.Normal,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ==========================================
// 3. LOGIN & ACCOUNT CREATION SCREEN — Architectural Monochrome
// ==========================================

/**
 * Low-contrast kinetic horizon canvas placed subtly behind the Auth top header.
 */
@Composable
private fun AuthHeaderAtmosphere(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "authAtmo")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "authWave"
    )
    val arcPath = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val t = if (reducedMotion) 0.4f else wavePhase

        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF1A1A18), AuthPalette.Obsidian)
            )
        )

        // Two subtle rhythmic bridge horizon waves
        repeat(2) { layer ->
            arcPath.reset()
            val baseY = h * (0.58f + layer * 0.14f)
            val amp = h * (0.14f - layer * 0.04f)
            arcPath.moveTo(0f, baseY + sin(t + layer) * amp)
            var x = 0f
            val step = w / 24f
            while (x <= w + step) {
                val nx = x / w
                val y = baseY + sin(nx * PI.toFloat() * 1.6f + t + layer * 1.1f) * amp
                arcPath.lineTo(x, y)
                x += step
            }
            drawPath(
                path = arcPath,
                color = AuthPalette.Bone.copy(alpha = if (layer == 0) 0.085f else 0.045f),
                style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Physical spring-sliding monochrome segmented capsule control for Log In / Create Account.
 */
@Composable
private fun AuthSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    reducedMotion: Boolean,
    onSelect: (Int) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AuthPalette.Charcoal)
            .border(1.dp, AuthPalette.Hairline, RoundedCornerShape(14.dp))
            .padding(4.dp)
    ) {
        val itemWidth = maxWidth / options.size.coerceAtLeast(1)
        val thumbOffset by animateDpAsState(
            targetValue = itemWidth * selectedIndex,
            animationSpec = if (reducedMotion) {
                snap()
            } else {
                spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow)
            },
            label = "authTabThumbOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(itemWidth)
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(AuthPalette.Bone)
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, label ->
                val isSelected = selectedIndex == index
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) AuthPalette.Obsidian else AuthPalette.Silver,
                    animationSpec = if (reducedMotion) snap() else tween(180),
                    label = "authTabText$index"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = labelColor,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun ArchitecturalAuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    isValidTick: Boolean = false,
    isError: Boolean = false,
    errorMessage: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val containerColor by animateColorAsState(
        targetValue = if (isFocused) AuthPalette.Graphite else AuthPalette.Charcoal,
        animationSpec = tween(160),
        label = "fieldContainer"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isError -> AuthPalette.ErrorInk
            isFocused -> AuthPalette.Bone
            else -> AuthPalette.Hairline
        },
        animationSpec = tween(160),
        label = "fieldBorder"
    )

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            interactionSource = interactionSource,
            label = {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            placeholder = if (placeholder.isNotEmpty()) {
                {
                    Text(
                        text = placeholder,
                        color = AuthPalette.Ash,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else null,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon ?: if (isValidTick) {
                {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Looks valid",
                        tint = AuthPalette.Bone.copy(alpha = 0.78f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else null,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            isError = isError,
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = AuthPalette.Bone,
                unfocusedTextColor = AuthPalette.Bone,
                focusedBorderColor = borderColor,
                unfocusedBorderColor = borderColor,
                focusedLabelColor = if (isError) AuthPalette.ErrorInk else AuthPalette.Bone,
                unfocusedLabelColor = AuthPalette.Silver,
                cursorColor = AuthPalette.Bone,
                focusedLeadingIconColor = AuthPalette.Bone,
                unfocusedLeadingIconColor = AuthPalette.Silver,
                focusedTrailingIconColor = AuthPalette.Bone,
                unfocusedTrailingIconColor = AuthPalette.Silver,
                errorBorderColor = AuthPalette.ErrorInk,
                errorLabelColor = AuthPalette.ErrorInk,
                errorLeadingIconColor = AuthPalette.ErrorInk,
                focusedContainerColor = containerColor,
                unfocusedContainerColor = containerColor
            ),
            modifier = Modifier.fillMaxWidth()
        )
        AnimatedVisibility(visible = isError && errorMessage != null) {
            Text(
                text = errorMessage.orEmpty(),
                color = AuthPalette.ErrorInk,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp)
            )
        }
    }
}

@Composable
private fun PasswordStrengthMeter(password: String) {
    if (password.isEmpty()) return
    val score = remember(password) {
        var s = 0
        if (password.length >= 6) s++
        if (password.length >= 9) s++
        if (password.any { it.isDigit() }) s++
        if (password.any { !it.isLetterOrDigit() || it.isUpperCase() }) s++
        s.coerceIn(1, 4)
    }
    val strengthLabel = when (score) {
        1 -> "Too short — minimum 6 characters"
        2 -> "Fair"
        3 -> "Strong"
        else -> "Very strong"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, start = 4.dp, end = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            for (bar in 1..4) {
                val active = bar <= score
                val barColor by animateColorAsState(
                    targetValue = if (active) AuthPalette.Bone else AuthPalette.Hairline,
                    animationSpec = tween(180),
                    label = "pwBar$bar"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(barColor)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = strengthLabel,
            style = MaterialTheme.typography.labelSmall,
            color = if (password.length < 6) AuthPalette.Silver else AuthPalette.BoneMuted,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun AuthPrimaryButton(
    text: String,
    onClick: () -> Unit,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Button(
        onClick = onClick,
        enabled = !isLoading,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .calmPressScale(interactionSource),
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AuthPalette.Bone,
            contentColor = AuthPalette.Obsidian,
            disabledContainerColor = AuthPalette.Hairline,
            disabledContentColor = AuthPalette.Silver
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
    ) {
        AnimatedContent(
            targetState = isLoading,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
            label = "authBtnContent"
        ) { loading ->
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = AuthPalette.Obsidian,
                    strokeWidth = 2.dp
                )
            } else {
                Text(
                    text = text,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.5.sp,
                    letterSpacing = 0.1.sp
                )
            }
        }
    }
}

@Composable
private fun AuthSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .calmPressScale(interactionSource),
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AuthPalette.HairlineBright),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AuthPalette.Charcoal,
            contentColor = AuthPalette.Bone
        )
    ) {
        Text(text = text, fontWeight = FontWeight.Medium, fontSize = 14.5.sp)
    }
}

@Composable
fun LoginScreen(
    authViewModel: AuthViewModel = viewModel(),
    initialTab: Int = 0,
    onNavigateBack: () -> Unit = {},
    onLoginSuccess: (String) -> Unit,
    onNeedsOrgRegistration: (String) -> Unit,
    onNavigateToRegister: () -> Unit
) {
    val uiState by authViewModel.uiState.collectAsState()

    LaunchedEffect(uiState.authenticatedRole, uiState.needsOrgRegistration) {
        val role = uiState.authenticatedRole ?: return@LaunchedEffect
        if (uiState.needsOrgRegistration) {
            authViewModel.resetNavigationFlags()
            onNeedsOrgRegistration(role)
        } else {
            authViewModel.resetNavigationFlags()
            onLoginSuccess(role)
        }
    }

    LoginScreenContent(
        uiState = uiState,
        initialTab = initialTab,
        onNavigateBack = onNavigateBack,
        onClearMessages = { authViewModel.clearMessages() },
        onLogin = { phoneOrEmail, password -> authViewModel.login(phoneOrEmail, password) },
        onRegisterAccount = { fullName, phone, email, password, role ->
            authViewModel.registerAccount(
                fullName = fullName,
                phoneNumber = phone,
                email = email,
                password = password,
                role = role
            )
        },
        onEnterDemoMode = { role -> authViewModel.enterDemoMode(role) },
        onNavigateToRoleGuide = onNavigateToRegister
    )
}

private data class RegisterRoleOption(
    val code: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

private val registrationRoleOptions = listOf(
    RegisterRoleOption(
        code = "INDIVIDUAL",
        title = "Individual / Household",
        subtitle = "Share extra cooked or packaged meals nearby",
        badge = "No FSSAI",
        icon = Icons.Default.Home
    ),
    RegisterRoleOption(
        code = "BUSINESS",
        title = "Business Donor",
        subtitle = "Restaurants, hotels, bakeries & caterers",
        badge = "FSSAI 14-digit",
        icon = Icons.Default.Storefront
    ),
    RegisterRoleOption(
        code = "ORGANIZATION",
        title = "Organization Donor",
        subtitle = "Campus kitchens, trusts & events",
        badge = "FSSAI 14-digit",
        icon = Icons.Default.Apartment
    ),
    RegisterRoleOption(
        code = "RECIPIENT",
        title = "NGO / Shelter",
        subtitle = "Claim verified surplus allocations safely",
        badge = "SFDO Verify",
        icon = Icons.Default.VolunteerActivism
    ),
    RegisterRoleOption(
        code = "VOLUNTEER",
        title = "Volunteer Responder",
        subtitle = "Dispatch & direct cold-chain neighborhood delivery",
        badge = "ID Verify",
        icon = Icons.AutoMirrored.Filled.DirectionsBike
    )
)

@Composable
internal fun LoginScreenContent(
    uiState: AuthUiState,
    initialTab: Int = 0,
    onNavigateBack: () -> Unit = {},
    onClearMessages: () -> Unit = {},
    onLogin: (String, String) -> Unit = { _, _ -> },
    onRegisterAccount: (String, String, String, String, String) -> Unit = { _, _, _, _, _ -> },
    onEnterDemoMode: (String) -> Unit = {},
    onNavigateToRoleGuide: () -> Unit = {}
) {
    val restoreLightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val reducedMotion = LocalReducedMotion.current
    val staticSnapshot = reducedMotion || LocalInspectionMode.current
    val focusManager = LocalFocusManager.current
    ObsidianSystemBars(restoreLightBars)

    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }
    // Five offline demo roles remain immediately discoverable on Sign In.
    var showSandboxSection by remember { mutableStateOf(true) }

    // Log-in state
    var phoneOrEmail by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    // Create account state
    var regFullName by remember { mutableStateOf("") }
    var regPhone by remember { mutableStateOf("+91") }
    var regEmail by remember { mutableStateOf("") }
    var regPassword by remember { mutableStateOf("") }
    var regRole by remember { mutableStateOf("INDIVIDUAL") }

    var showContent by remember { mutableStateOf(staticSnapshot) }
    LaunchedEffect(staticSnapshot) {
        if (!staticSnapshot) {
            delay(40L)
            showContent = true
        }
    }

    FoodBridgeTheme(darkTheme = true) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AuthPalette.Obsidian)
        ) {
            // Top monochrome kinetic atmosphere band
            AuthHeaderAtmosphere(
                reducedMotion = staticSnapshot,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
            ) {
                // ── Top Back & Brand Strip ───────────────────────────────────
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val backInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = backInteraction,
                                indication = null,
                                onClick = onNavigateBack
                            )
                            .calmPressScale(backInteraction),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(AuthPalette.Charcoal)
                                .border(1.dp, AuthPalette.Hairline, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to hero",
                                tint = AuthPalette.Bone,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FoodBridgeBridgeEmblem(
                            modifier = Modifier.size(18.dp),
                            color = AuthPalette.Bone,
                            progress = 1f,
                            strokeDp = 1.6.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "KERALA PORTAL",
                            style = MaterialTheme.typography.labelSmall,
                            color = AuthPalette.Silver,
                            letterSpacing = 1.5.sp
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showContent,
                    enter = if (reducedMotion) {
                        fadeIn(snap())
                    } else {
                        fadeIn(tween(340, easing = ExpoOutEasing)) +
                            slideInVertically(tween(380, easing = ExpoOutEasing)) { it / 8 }
                    }
                ) {
                    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                        Spacer(modifier = Modifier.height(6.dp))

                        // ── Spring-Sliding Segmented Switcher ─────────────────
                        AuthSegmentedControl(
                            options = listOf("Log In", "Create Account"),
                            selectedIndex = activeTab,
                            reducedMotion = reducedMotion,
                            onSelect = { idx ->
                                activeTab = idx
                                onClearMessages()
                            }
                        )

                        Spacer(modifier = Modifier.height(26.dp))

                        // ── Editorial Heading with Masked Switch Transition ──
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else {
                                    val forward = targetState > initialState
                                    (fadeIn(tween(240, easing = ExpoOutEasing)) +
                                        slideInVertically(tween(260, easing = ExpoOutEasing)) {
                                            if (forward) it / 3 else -it / 3
                                        }) togetherWith
                                        fadeOut(tween(120))
                                }
                            },
                            label = "authHeading"
                        ) { tab ->
                            Column {
                                Text(
                                    text = if (tab == 0) "Welcome back." else "Join the bridge.",
                                    style = MaterialTheme.typography.displaySmall,
                                    color = AuthPalette.Bone,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.9).sp,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (tab == 0) {
                                        "Sign in to coordinate pickups or explore any offline demo role immediately."
                                    } else {
                                        "Set up your verified donor, shelter, or volunteer account."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AuthPalette.Silver
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        // ── Error Banner ─────────────────────────────────────
                        AnimatedVisibility(
                            visible = uiState.errorMessage != null,
                            enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 3 },
                            exit = fadeOut(tween(140))
                        ) {
                            uiState.errorMessage?.let { err ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(AuthPalette.ErrorBg)
                                        .border(1.dp, AuthPalette.ErrorStroke, RoundedCornerShape(12.dp))
                                        .padding(14.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.ErrorOutline,
                                            contentDescription = "Error",
                                            tint = AuthPalette.ErrorInk,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = err,
                                            color = AuthPalette.ErrorInk,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                            }
                        }

                        // ── Directional Form Container ───────────────────────
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                if (reducedMotion) {
                                    fadeIn(snap()) togetherWith fadeOut(snap())
                                } else {
                                    val toCreate = targetState > initialState
                                    (fadeIn(tween(260, easing = ExpoOutEasing)) +
                                        slideInHorizontally(tween(300, easing = ExpoOutEasing)) {
                                            if (toCreate) it / 8 else -it / 8
                                        }) togetherWith
                                        (fadeOut(tween(140)) +
                                            slideOutHorizontally(tween(200)) {
                                                if (toCreate) -it / 10 else it / 10
                                            })
                                }
                            },
                            label = "authFormPager"
                        ) { tab ->
                            if (tab == 0) {
                                // ── Log In Form ──────────────────────────────
                                Column {
                                    ArchitecturalAuthField(
                                        value = phoneOrEmail,
                                        onValueChange = {
                                            phoneOrEmail = it
                                            onClearMessages()
                                        },
                                        label = "Phone number or email",
                                        placeholder = "+919847011111",
                                        leadingIcon = {
                                            Icon(Icons.Default.Phone, null, modifier = Modifier.size(18.dp))
                                        },
                                        isValidTick = phoneOrEmail.trim().length >= 8,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Email,
                                            imeAction = ImeAction.Next
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    ArchitecturalAuthField(
                                        value = password,
                                        onValueChange = {
                                            password = it
                                            onClearMessages()
                                        },
                                        label = "Password",
                                        leadingIcon = {
                                            Icon(Icons.Default.Lock, null, modifier = Modifier.size(18.dp))
                                        },
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { passwordVisible = !passwordVisible },
                                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                    contentDescription = "Toggle password visibility",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        },
                                        visualTransformation = if (passwordVisible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                focusManager.clearFocus()
                                                onLogin(phoneOrEmail, password)
                                            }
                                        )
                                    )

                                    Spacer(modifier = Modifier.height(24.dp))

                                    AuthPrimaryButton(
                                        text = "Log In",
                                        isLoading = uiState.isLoading,
                                        onClick = {
                                            focusManager.clearFocus()
                                            onLogin(phoneOrEmail, password)
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    AuthSecondaryButton(
                                        text = "View All 5 Roles & FSSAI Guide",
                                        onClick = onNavigateToRoleGuide
                                    )
                                }
                            } else {
                                // ── Create Account Form ──────────────────────
                                Column {
                                    ArchitecturalAuthField(
                                        value = regFullName,
                                        onValueChange = { regFullName = it; onClearMessages() },
                                        label = "Full name",
                                        placeholder = "e.g. Vineeth Krishnan",
                                        leadingIcon = {
                                            Icon(Icons.Default.Person, null, modifier = Modifier.size(18.dp))
                                        },
                                        isValidTick = regFullName.trim().length >= 3,
                                        keyboardOptions = KeyboardOptions(
                                            capitalization = KeyboardCapitalization.Words,
                                            imeAction = ImeAction.Next
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    ArchitecturalAuthField(
                                        value = regPhone,
                                        onValueChange = { regPhone = it; onClearMessages() },
                                        label = "Phone number",
                                        placeholder = "+919847012345",
                                        leadingIcon = {
                                            Icon(Icons.Default.Phone, null, modifier = Modifier.size(18.dp))
                                        },
                                        isValidTick = regPhone.trim().length >= 10,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Phone,
                                            imeAction = ImeAction.Next
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    ArchitecturalAuthField(
                                        value = regEmail,
                                        onValueChange = { regEmail = it; onClearMessages() },
                                        label = "Email (optional)",
                                        leadingIcon = {
                                            Icon(Icons.Default.Email, null, modifier = Modifier.size(18.dp))
                                        },
                                        isValidTick = regEmail.contains("@") && regEmail.contains("."),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Email,
                                            imeAction = ImeAction.Next
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                        )
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    ArchitecturalAuthField(
                                        value = regPassword,
                                        onValueChange = { regPassword = it; onClearMessages() },
                                        label = "Password (min 6 chars)",
                                        leadingIcon = {
                                            Icon(Icons.Default.Lock, null, modifier = Modifier.size(18.dp))
                                        },
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { passwordVisible = !passwordVisible },
                                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                    contentDescription = "Toggle password visibility",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        },
                                        visualTransformation = if (passwordVisible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = { focusManager.clearFocus() }
                                        )
                                    )
                                    PasswordStrengthMeter(password = regPassword)

                                    Spacer(modifier = Modifier.height(22.dp))

                                    Text(
                                        text = "ACCOUNT & DONOR CATEGORY",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AuthPalette.Silver,
                                        letterSpacing = 1.2.sp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        registrationRoleOptions.forEach { option ->
                                            val isSelected = regRole == option.code
                                            val roleBg by animateColorAsState(
                                                targetValue = if (isSelected) AuthPalette.GraphiteActive else AuthPalette.Charcoal,
                                                animationSpec = tween(180),
                                                label = "roleBg${option.code}"
                                            )
                                            val roleBorder by animateColorAsState(
                                                targetValue = if (isSelected) AuthPalette.Bone else AuthPalette.Hairline,
                                                animationSpec = tween(180),
                                                label = "roleBorder${option.code}"
                                            )

                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 62.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(roleBg)
                                                    .border(
                                                        width = if (isSelected) 1.5.dp else 1.dp,
                                                        color = roleBorder,
                                                        shape = RoundedCornerShape(14.dp)
                                                    )
                                                    .clickable {
                                                        regRole = option.code
                                                        onClearMessages()
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(36.dp)
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (isSelected) AuthPalette.Bone else AuthPalette.Graphite
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = option.icon,
                                                        contentDescription = null,
                                                        tint = if (isSelected) AuthPalette.Obsidian else AuthPalette.Silver,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    @OptIn(ExperimentalLayoutApi::class)
                                                    FlowRow(
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = option.title,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                                            color = AuthPalette.Bone
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .background(AuthPalette.Graphite)
                                                                .border(
                                                                    0.8.dp,
                                                                    AuthPalette.Hairline,
                                                                    RoundedCornerShape(6.dp)
                                                                )
                                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = option.badge,
                                                                fontSize = 10.sp,
                                                                color = AuthPalette.Silver
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = option.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontSize = 12.sp,
                                                        color = AuthPalette.Silver
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Icon(
                                                    imageVector = if (isSelected) {
                                                        Icons.Default.CheckCircle
                                                    } else {
                                                        Icons.Default.RadioButtonUnchecked
                                                    },
                                                    contentDescription = if (isSelected) "Selected" else null,
                                                    tint = if (isSelected) AuthPalette.Bone else AuthPalette.Ash,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    FoodBridgeLegalComplianceCard(
                                        donorCategory = when (regRole) {
                                            "INDIVIDUAL" -> "INDIVIDUAL"
                                            "ORGANIZATION" -> "ORGANIZATION"
                                            else -> "BUSINESS"
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(18.dp))
                                    AuthPrimaryButton(
                                        text = "Create Account",
                                        isLoading = uiState.isLoading,
                                        onClick = {
                                            focusManager.clearFocus()
                                            onRegisterAccount(
                                                regFullName,
                                                regPhone,
                                                regEmail,
                                                regPassword,
                                                regRole
                                            )
                                        }
                                    )
                                }
                            }
                        }

                        // ── Instant Demo Roles Section ───────────────────────
                        Spacer(modifier = Modifier.height(28.dp))
                        HorizontalDivider(color = AuthPalette.Hairline)
                        Spacer(modifier = Modifier.height(6.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { showSandboxSection = !showSandboxSection }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp)
                            ) {
                                Text(
                                    text = "Explore Offline Demo Roles",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AuthPalette.Bone,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = "Instant access to 5 roles · no account or password required",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AuthPalette.Silver
                                )
                            }
                            Icon(
                                imageVector = if (showSandboxSection) {
                                    Icons.Default.ExpandLess
                                } else {
                                    Icons.Default.ExpandMore
                                },
                                contentDescription = if (showSandboxSection) {
                                    "Collapse offline demo roles"
                                } else {
                                    "Expand offline demo roles"
                                },
                                tint = AuthPalette.Silver,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        AnimatedVisibility(
                            visible = showSandboxSection,
                            enter = if (reducedMotion) {
                                fadeIn(snap())
                            } else {
                                fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 8 }
                            },
                            exit = fadeOut(if (reducedMotion) snap() else tween(140))
                        ) {
                            Column {
                                Spacer(modifier = Modifier.height(8.dp))

                                Text(
                                    text = "OPTIONAL SERVER TEST ACCOUNTS",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AuthPalette.Ash,
                                    letterSpacing = 1.sp,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    listOf(
                                        Triple("Household", "+919847066666", "home123"),
                                        Triple("Business", "+919847011111", "donor123"),
                                        Triple("Shelter", "+919847022222", "shelter123"),
                                        Triple("Admin", "+919847000000", "admin123")
                                    ).forEach { (label, phone, pwd) ->
                                        Box(
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clickable {
                                                    activeTab = 0
                                                    phoneOrEmail = phone
                                                    password = pwd
                                                    onClearMessages()
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(AuthPalette.Charcoal)
                                                    .border(1.dp, AuthPalette.Hairline, RoundedCornerShape(50))
                                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = AuthPalette.BoneMuted
                                                )
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                val demoPersonas = listOf(
                                    DemoPersonaItem(
                                        name = "Anjali Menon",
                                        subtitle = "Individual Donor · Kowdiar",
                                        badge = "Household",
                                        icon = Icons.Default.Home,
                                        roleKey = "INDIVIDUAL"
                                    ),
                                    DemoPersonaItem(
                                        name = "Biju Thomas",
                                        subtitle = "Business Donor · Azad Kitchen, Palayam",
                                        badge = "Business",
                                        icon = Icons.Default.Restaurant,
                                        roleKey = "DONOR"
                                    ),
                                    DemoPersonaItem(
                                        name = "Fr. Mathews George",
                                        subtitle = "Recipient · Karunalayam Trust, Pattom",
                                        badge = "Shelter",
                                        icon = Icons.Default.VolunteerActivism,
                                        roleKey = "RECIPIENT"
                                    ),
                                    DemoPersonaItem(
                                        name = "Vineeth Krishnan",
                                        subtitle = "Volunteer · Kazhakkoottam",
                                        badge = "Volunteer",
                                        icon = Icons.Default.DirectionsCar,
                                        roleKey = "VOLUNTEER"
                                    ),
                                    DemoPersonaItem(
                                        name = "Nithya Rajendran",
                                        subtitle = "Admin · Food Safety Officer",
                                        badge = "Admin",
                                        icon = Icons.Default.Shield,
                                        roleKey = "ADMIN"
                                    )
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    demoPersonas.forEach { persona ->
                                        EditorialDemoPersonaCard(
                                            name = persona.name,
                                            role = persona.subtitle,
                                            badge = persona.badge,
                                            icon = persona.icon,
                                            onClick = { onEnterDemoMode(persona.roleKey) }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.navigationBarsPadding())
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

private data class DemoPersonaItem(
    val name: String,
    val subtitle: String,
    val badge: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val roleKey: String
)

/** Tactile monochrome demo persona card for offline role exploration. */
@Composable
private fun EditorialDemoPersonaCard(
    name: String,
    role: String,
    badge: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 62.dp)
            .calmPressScale(interactionSource)
            .clip(RoundedCornerShape(14.dp))
            .background(AuthPalette.Charcoal)
            .border(1.dp, AuthPalette.Hairline, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(AuthPalette.Graphite),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = AuthPalette.BoneMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = name,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.5.sp,
                        color = AuthPalette.Bone,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(AuthPalette.Graphite)
                            .border(0.8.dp, AuthPalette.Hairline, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AuthPalette.BoneMuted
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = role,
                    fontSize = 12.sp,
                    color = AuthPalette.Silver,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = "Open $name demo",
                tint = AuthPalette.Silver,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

// ==========================================
// 4. ROLE & DONOR CATEGORY SELECTION SCREEN
// ==========================================
@Composable
fun RoleSelectionScreen(
    onRoleSelected: (String) -> Unit,
    onNavigateBack: () -> Unit = {}
) {
    var selectedRole by remember { mutableStateOf("INDIVIDUAL") }
    val selectedCategory = when (selectedRole) {
        "INDIVIDUAL" -> "INDIVIDUAL"
        "ORGANIZATION" -> "ORGANIZATION"
        else -> "BUSINESS"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Choose Role",
                subtitle = "Step 1 of 3",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    EditorialPillButton(
                        text = when (selectedRole) {
                            "INDIVIDUAL" -> "Continue as Individual"
                            "BUSINESS" -> "Continue as Business Donor"
                            "ORGANIZATION" -> "Continue as Organization Donor"
                            "RECIPIENT" -> "Continue as NGO / Shelter"
                            else -> "Continue as Volunteer"
                        },
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        onClick = { onRoleSelected(selectedRole) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "How would you like to help?",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Select how you participate in FoodBridge. Each path adapts fields for accessibility and food safety.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(18.dp))

            val cards = listOf(
                Triple("INDIVIDUAL", "Individual / Household", "Share homemade or unopened packaged food directly — no FSSAI number collected on app"),
                Triple("BUSINESS", "Business Donor", "Restaurants, caterers & bakeries — 14-digit FSSAI licence required"),
                Triple("ORGANIZATION", "Organization Donor", "Trusts, institutions & events — 14-digit FSSAI licence required"),
                Triple("RECIPIENT", "NGO / Recipient Shelter", "Verified kitchens & shelters claiming surplus food distributions"),
                Triple("VOLUNTEER", "Volunteer Responder", "Direct community & NGO-assisted neighborhood deliveries")
            )

            cards.forEach { (code, title, desc) ->
                val isSelected = selectedRole == code
                val icon = when (code) {
                    "INDIVIDUAL" -> Icons.Default.Home
                    "BUSINESS" -> Icons.Default.Storefront
                    "ORGANIZATION" -> Icons.Default.Apartment
                    "RECIPIENT" -> Icons.Default.VolunteerActivism
                    else -> Icons.AutoMirrored.Filled.DirectionsBike
                }
                val badge = when (code) {
                    "INDIVIDUAL" -> "No FSSAI on App"
                    "BUSINESS", "ORGANIZATION" -> "FSSAI Required"
                    "RECIPIENT" -> "Verified Kitchens"
                    else -> "Community Action"
                }
                RoleOptionCard(
                    title = title,
                    description = desc,
                    badge = badge,
                    icon = icon,
                    isSelected = isSelected,
                    onClick = { selectedRole = code }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            Spacer(modifier = Modifier.height(6.dp))
            FoodBridgeLegalComplianceCard(donorCategory = selectedCategory)
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun RoleOptionCard(
    title: String,
    description: String,
    badge: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 72.dp),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(
                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(3.dp))
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (isSelected) "$title selected" else null,
                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// ==========================================
// 5. ORGANIZATION / BUSINESS REGISTRATION
// ==========================================
@Composable
fun OrgRegistrationScreen(
    role: String,
    donorCategory: String = "BUSINESS",
    authViewModel: AuthViewModel = viewModel(),
    onRegistered: () -> Unit,
    onNavigateBack: () -> Unit = {}
) {
    val uiState by authViewModel.uiState.collectAsState()
    val effectiveRole = role.uppercase()
    val effectiveCategory = remember(effectiveRole, donorCategory) {
        when {
            effectiveRole == "ORGANIZATION" -> "ORGANIZATION"
            effectiveRole == "BUSINESS" -> "BUSINESS"
            effectiveRole == "RECIPIENT" -> "RECIPIENT"
            donorCategory.uppercase() == "ORGANIZATION" -> "ORGANIZATION"
            else -> "BUSINESS"
        }
    }

    var orgName by remember { mutableStateOf("") }
    var orgType by remember(effectiveCategory) {
        mutableStateOf(
            when (effectiveCategory) {
                "BUSINESS" -> "RESTAURANT"
                "ORGANIZATION" -> "TRUST"
                else -> "SHELTER"
            }
        )
    }
    var address by remember { mutableStateOf(GeocoderService.DEFAULT_TRIVANDRUM_CENTER.displayName) }
    var selectedLat by remember { mutableStateOf(GeocoderService.DEFAULT_TRIVANDRUM_CENTER.latitude) }
    var selectedLon by remember { mutableStateOf(GeocoderService.DEFAULT_TRIVANDRUM_CENTER.longitude) }
    var phone by remember { mutableStateOf("+91") }
    var fssaiOrDarpan by remember { mutableStateOf("") }
    var hasColdStorage by remember { mutableStateOf(true) }
    var hasDeepFreeze by remember { mutableStateOf(false) }
    var acceptsNonVeg by remember { mutableStateOf(true) }

    LaunchedEffect(uiState.orgRegistrationCompleted) {
        if (uiState.orgRegistrationCompleted) {
            authViewModel.resetNavigationFlags()
            onRegistered()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = when (effectiveCategory) {
                    "BUSINESS" -> "Business Registration"
                    "ORGANIZATION" -> "Organization Donor"
                    else -> "NGO / Shelter Setup"
                },
                subtitle = "Step 2 of 3 • Verification",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = when (effectiveCategory) {
                    "BUSINESS" -> "Business & FSSAI Details"
                    "ORGANIZATION" -> "Donating Organization Details"
                    else -> "Recipient Kitchen & Storage Details"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (effectiveCategory == "RECIPIENT")
                    "Verified NGOs and shelters help ensure surplus food reaches community members safely."
                else
                    "Commercial kitchens and food-donating organizations must declare a valid 14-digit FSSAI registration number.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(14.dp))
            FoodBridgeLegalComplianceCard(donorCategory = effectiveCategory)
            Spacer(modifier = Modifier.height(14.dp))

            uiState.errorMessage?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Error",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            OutlinedTextField(
                value = orgName,
                onValueChange = { orgName = it; authViewModel.clearMessages() },
                label = { Text(if (effectiveCategory == "BUSINESS") "Business / Kitchen Name" else "Legal Organization Name") },
                placeholder = { Text("e.g. Azad Kitchen / Karunalayam Trust") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            val orgTypeOptions = when (effectiveCategory) {
                "BUSINESS" -> listOf("RESTAURANT", "CATERER", "BAKERY")
                "ORGANIZATION" -> listOf("TRUST", "INSTITUTION", "COMMUNITY_KITCHEN")
                else -> listOf("SHELTER", "ORPHANAGE", "FOOD_BANK")
            }
            Text("Category", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                orgTypeOptions.forEach { opt ->
                    FilterChip(
                        selected = orgType == opt,
                        onClick = { orgType = opt },
                        label = { Text(opt.replace("_", " "), fontSize = 11.sp) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it; authViewModel.clearMessages() },
                label = { Text("Authorized Contact Phone") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(12.dp))

            val isDonorOrg = effectiveCategory != "RECIPIENT"
            OutlinedTextField(
                value = fssaiOrDarpan,
                onValueChange = { fssaiOrDarpan = it; authViewModel.clearMessages() },
                label = { Text(if (isDonorOrg) "FSSAI Licence / Registration (14 digits)" else "NGO Darpan ID") },
                placeholder = { Text(if (isDonorOrg) "e.g. 11322007000123" else "e.g. KL/2023/0349182") },
                supportingText = {
                    Text(
                        if (isDonorOrg) "Required for Business & Organization donors (14 digits)."
                        else "Required for NGO / Shelter verification."
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                singleLine = true
            )

            Spacer(modifier = Modifier.height(14.dp))
            Text("Pin Kitchen / Pickup Location", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(6.dp))
            FoodBridgeMapPicker(
                latitude = selectedLat,
                longitude = selectedLon,
                addressText = address,
                showPrivacyCircleHint = false,
                onLocationSelected = { lat, lon, resolved ->
                    selectedLat = lat
                    selectedLon = lon
                    address = resolved
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = address,
                onValueChange = { address = it; authViewModel.clearMessages() },
                label = { Text("Confirmed Address") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            )

            if (!isDonorOrg) {
                Spacer(modifier = Modifier.height(16.dp))
                Text("Storage Equipment & Dietary Profile", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Checkbox(
                        checked = hasColdStorage,
                        onCheckedChange = { hasColdStorage = it },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Commercial cold storage / refrigeration (<4°C)", style = MaterialTheme.typography.bodySmall)
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Checkbox(
                        checked = hasDeepFreeze,
                        onCheckedChange = { hasDeepFreeze = it },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Deep freeze facilities (<-18°C)", style = MaterialTheme.typography.bodySmall)
                }

                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Checkbox(
                        checked = acceptsNonVeg,
                        onCheckedChange = { acceptsNonVeg = it },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Accepts non-vegetarian cooked food donations", style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(modifier = Modifier.height(22.dp))

            EditorialPillButton(
                text = "Submit Registration for Verification",
                isLoading = uiState.isLoading,
                onClick = {
                    authViewModel.registerOrganization(
                        role = if (isDonorOrg) "DONOR" else "RECIPIENT",
                        orgName = orgName,
                        orgType = orgType,
                        address = address,
                        phone = phone,
                        fssaiOrDarpan = fssaiOrDarpan,
                        hasColdStorage = hasColdStorage,
                        hasDeepFreeze = hasDeepFreeze,
                        acceptsNonVeg = acceptsNonVeg,
                        donorCategory = effectiveCategory,
                        latitude = selectedLat,
                        longitude = selectedLon
                    )
                }
            )
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

// ==========================================
// 5B. VOLUNTEER ONBOARDING & VEHICLE PROFILE SCREEN
// ==========================================
@Composable
fun VolunteerRegistrationScreen(
    authViewModel: AuthViewModel = viewModel(),
    onRegistered: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by authViewModel.uiState.collectAsState()

    var vehicleType by remember { mutableStateOf("TWO_WHEELER") }
    var capacityText by remember { mutableStateOf("25") }
    var radiusText by remember { mutableStateOf("12") }
    var idDocumentType by remember { mutableStateOf("DRIVING_LICENSE") }
    var idDocumentRef by remember { mutableStateOf("") }
    var serviceAddress by remember { mutableStateOf("Kazhakkoottam, Thiruvananthapuram") }
    var serviceLat by remember { mutableDoubleStateOf(8.5686) }
    var serviceLon by remember { mutableDoubleStateOf(76.8731) }

    LaunchedEffect(uiState.orgRegistrationCompleted) {
        if (uiState.orgRegistrationCompleted) {
            authViewModel.resetNavigationFlags()
            onRegistered()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Volunteer Onboarding",
                subtitle = "Safety & Dispatch Setup",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = CardDefaults.outlinedCardBorder().copy(
                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    EditorialPillButton(
                        text = "Submit for Volunteer Verification",
                        icon = Icons.Default.VerifiedUser,
                        isLoading = uiState.isLoading,
                        enabled = !uiState.isLoading,
                        onClick = {
                            authViewModel.registerVolunteerProfile(
                                vehicleType = vehicleType,
                                capacityText = capacityText,
                                radiusText = radiusText,
                                latitude = serviceLat,
                                longitude = serviceLon,
                                idDocumentType = idDocumentType,
                                idDocumentUrl = idDocumentRef
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Complete your Responder Profile",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Verified volunteers can claim food directly for vulnerable communities and assist NGOs with pickups.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            uiState.errorMessage?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Text("Transport Vehicle", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("TWO_WHEELER" to "Bike", "CAR" to "Car", "VAN" to "Van", "BICYCLE" to "Cycle").forEach { (code, label) ->
                    FilterChip(
                        selected = vehicleType == code,
                        onClick = { vehicleType = code },
                        label = { Text(label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = capacityText,
                    onValueChange = { capacityText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Max Capacity (kg)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = radiusText,
                    onValueChange = { radiusText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Radius (km)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            Text("Verification ID Type", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DRIVING_LICENSE" to "Driving Licence", "AADHAAR_REF" to "Gov ID Reference").forEach { (code, label) ->
                    FilterChip(
                        selected = idDocumentType == code,
                        onClick = { idDocumentType = code },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = idDocumentRef,
                onValueChange = { idDocumentRef = it; authViewModel.clearMessages() },
                label = { Text("Document ID / Verification Link") },
                placeholder = { Text("e.g. KL07-2019001234 or URL") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Text("Service Area Center", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            FoodBridgeMapPicker(
                latitude = serviceLat,
                longitude = serviceLon,
                addressText = serviceAddress,
                onLocationSelected = { lat, lon, resolved ->
                    serviceLat = lat
                    serviceLon = lon
                    if (resolved.isNotBlank()) serviceAddress = resolved
                }
            )
            OutlinedTextField(
                value = serviceAddress,
                onValueChange = { serviceAddress = it },
                label = { Text("Base Neighborhood / Area") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

// ==========================================
// 6. VERIFICATION PENDING SCREEN
// ==========================================
@Composable
fun VerificationPendingScreen(
    authViewModel: AuthViewModel = viewModel(),
    onProceedToDashboard: () -> Unit,
    onBackToLogin: () -> Unit = {}
) {
    val uiState by authViewModel.uiState.collectAsState()
    val session by RetrofitClient.sessionManager.session.collectAsState()
    val status = uiState.verificationStatus ?: session?.verificationStatus ?: "PENDING"
    val orgName = uiState.organizationName ?: session?.organizationName ?: "Your Organization"

    LaunchedEffect(Unit) {
        if (session?.isDemoOffline == false) {
            authViewModel.refreshVerificationStatus()
        }
    }

    val isVerified = status.uppercase() == "VERIFIED"
    val isRejected = status.uppercase() == "REJECTED"

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Verification Status",
                subtitle = orgName,
                showRoleSwitcher = false
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            isVerified -> SuccessGreenContainer
                            isRejected -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.tertiaryContainer
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        isVerified -> Icons.Default.Verified
                        isRejected -> Icons.Default.Cancel
                        else -> Icons.Default.HourglassTop
                    },
                    contentDescription = "Verification status $status",
                    tint = when {
                        isVerified -> SuccessGreenText
                        isRejected -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onTertiaryContainer
                    },
                    modifier = Modifier.size(40.dp)
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = when {
                    isVerified -> "Organization Verified!"
                    isRejected -> "Verification Declined"
                    else -> "Verification Under Review"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Status: $status • $orgName",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = when {
                    isVerified -> "Your credentials have been approved by a FoodBridge Food Safety Officer. You can now publish or claim surplus food."
                    isRejected -> "Your submission requires updated FSSAI or NGO Darpan documentation. Contact support or re-register."
                    else -> "To guarantee food safety and cold-chain compliance, an administrator verifies FSSAI certificates and NGO registration credentials before matching surplus food."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )

            uiState.errorMessage?.let {
                Spacer(modifier = Modifier.height(12.dp))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(modifier = Modifier.height(20.dp))
            SafetyDisclaimerCard()
            Spacer(modifier = Modifier.height(24.dp))

            OutlinedButton(
                onClick = { authViewModel.refreshVerificationStatus() },
                enabled = !uiState.isLoading,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (uiState.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Refresh Verification Status", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onProceedToDashboard,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = if (isVerified) "Enter Dashboard" else "Continue to Dashboard",
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onBackToLogin) {
                Text("Sign Out & Switch Account", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
