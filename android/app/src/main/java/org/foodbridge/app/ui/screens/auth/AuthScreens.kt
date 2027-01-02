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

/**
 * FoodBridge PRD v2.0 (§10) Editorial Auth Palette.
 * Calm, warm, human-centered Forest Green & Warm Ivory tokens with WCAG AA (>= 4.5:1) contrast.
 */
private object AuthPalette {
    val WarmIvory = Color(0xFFF7F5EF)
    val IvorySurface = Color(0xFFFFFFFF)
    val IvorySoft = Color(0xFFEFEDE5)
    val ForestGreen = Color(0xFF244C3A)
    val ForestDeep = Color(0xFF1A3A2C)
    val ForestSoft = Color(0xFFE7EFEA)
    val Sage = Color(0xFFA7B99E)
    val SageMist = Color(0xFFC9D5C3)
    val SageSoft = Color(0xFFEDF1EA)
    val Harvest = Color(0xFFE7B873)
    val HarvestSoft = Color(0xFFFBF1DE)
    val HarvestInk = Color(0xFF6B4A14)
    val Charcoal = Color(0xFF252923)
    val CharcoalMuted = Color(0xFF4E564C)
    val CharcoalSoft = Color(0xFF5D665B)
    val Divider = Color(0xFFD9DED6)
    val DividerStrong = Color(0xFFBFC8BA)
    val ErrorInk = Color(0xFF8E2424)
    val ErrorBg = Color(0xFFFDF2F2)
    val ErrorStroke = Color(0xFFEAC2C2)
}

private val ExpoOutEasing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
private val SmoothEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/**
 * Sets system bar icon appearance for full-bleed auth screens (light icons on Forest Green
 * splash, dark icons on Warm Ivory onboarding/login) and restores the host appearance on exit.
 */
@Composable
private fun AuthSystemBars(lightBars: Boolean, restoreLightBars: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        DisposableEffect(lightBars, restoreLightBars) {
            val window = (view.context as? Activity)?.window
            val controller = window?.let { WindowCompat.getInsetsController(it, view) }
            controller?.isAppearanceLightStatusBars = lightBars
            controller?.isAppearanceLightNavigationBars = lightBars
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
    color: Color = AuthPalette.WarmIvory,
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
// 1. SPLASH SCREEN — Editorial Forest Green
// ==========================================
@Composable
fun SplashScreen(
    authViewModel: AuthViewModel = viewModel(),
    onDestinationResolved: (StartupDestination) -> Unit
) {
    val restoreLightBars = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val reducedMotion = LocalReducedMotion.current

    AuthSystemBars(lightBars = false, restoreLightBars = restoreLightBars)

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

    FoodBridgeTheme(darkTheme = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AuthPalette.ForestGreen),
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
                        .background(AuthPalette.ForestDeep)
                        .border(1.dp, AuthPalette.Sage.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    FoodBridgeBridgeEmblem(
                        modifier = Modifier.size(38.dp),
                        color = AuthPalette.WarmIvory,
                        progress = strokeReveal.value,
                        strokeDp = 2.2.dp
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                Text(
                    text = "FOODBRIDGE",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AuthPalette.WarmIvory,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 4.5.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Surplus food coordination",
                    style = MaterialTheme.typography.bodySmall,
                    color = AuthPalette.SageMist,
                    letterSpacing = 0.6.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(34.dp))

                // Calm single hairline leader wipe in Harvest on Forest Green
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(2.dp)
                        .clip(CircleShape)
                        .background(AuthPalette.ForestDeep)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(wipeProgress.value)
                            .background(AuthPalette.Harvest)
                    )
                }
            }
        }
    }
}

// ==========================================
// 2. ONBOARDING HERO SCREEN — Calm Editorial Hero
// ==========================================

/**
 * Calm, architectural vector illustration for the FoodBridge hero banner.
 * Uses only flat PRD v2.0 tokens — no pulsing dots, no fake telemetry, no gradients.
 */
@Composable
private fun FoodBridgeHeroIllustration(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val outerArch = remember { Path() }
    val innerArch = remember { Path() }
    val roadPath = remember { Path() }
    val measure = remember { PathMeasure() }
    val drawn = remember { Path() }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val t = progress.coerceIn(0f, 1f)

        // Quiet sage horizon lines
        drawLine(
            color = AuthPalette.Sage.copy(alpha = 0.24f * t),
            start = Offset(0f, h * 0.78f),
            end = Offset(w, h * 0.78f),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = AuthPalette.Sage.copy(alpha = 0.14f * t),
            start = Offset(w * 0.08f, h * 0.89f),
            end = Offset(w * 0.92f, h * 0.89f),
            strokeWidth = 1.dp.toPx()
        )

        // Warm Harvest sun disc
        drawCircle(
            color = AuthPalette.Harvest.copy(alpha = 0.92f * t),
            radius = min(w, h) * 0.16f,
            center = Offset(w * 0.76f, h * 0.28f)
        )

        // Flat sage hill silhouettes behind bridge
        drawCircle(
            color = AuthPalette.ForestDeep.copy(alpha = 0.65f * t),
            radius = w * 0.36f,
            center = Offset(w * 0.20f, h * 1.18f)
        )
        drawCircle(
            color = AuthPalette.Sage.copy(alpha = 0.18f * t),
            radius = w * 0.30f,
            center = Offset(w * 0.82f, h * 1.14f)
        )

        // Main architectural bridge arches connecting donor -> volunteer -> recipient
        outerArch.reset()
        outerArch.moveTo(w * 0.10f, h * 0.78f)
        outerArch.quadraticBezierTo(w * 0.50f, h * 0.08f, w * 0.90f, h * 0.78f)

        innerArch.reset()
        innerArch.moveTo(w * 0.24f, h * 0.78f)
        innerArch.quadraticBezierTo(w * 0.50f, h * 0.34f, w * 0.76f, h * 0.78f)

        roadPath.reset()
        roadPath.moveTo(w * 0.06f, h * 0.78f)
        roadPath.lineTo(w * 0.94f, h * 0.78f)

        val strokeMain = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val strokeThin = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

        measure.setPath(outerArch, false)
        drawn.reset()
        measure.getSegment(0f, measure.length * t, drawn, true)
        drawPath(drawn, color = AuthPalette.WarmIvory, style = strokeMain)

        measure.setPath(innerArch, false)
        drawn.reset()
        measure.getSegment(0f, measure.length * t, drawn, true)
        drawPath(drawn, color = AuthPalette.Sage.copy(alpha = 0.85f), style = strokeThin)

        measure.setPath(roadPath, false)
        drawn.reset()
        measure.getSegment(0f, measure.length * t, drawn, true)
        drawPath(drawn, color = AuthPalette.WarmIvory.copy(alpha = 0.72f), style = strokeThin)

        // Three calm anchor points: donor, volunteer, recipient
        if (t > 0.6f) {
            val nodeAlpha = ((t - 0.6f) / 0.4f).coerceIn(0f, 1f)
            listOf(
                Offset(w * 0.14f, h * 0.78f) to AuthPalette.WarmIvory,
                Offset(w * 0.50f, h * 0.43f) to AuthPalette.Harvest,
                Offset(w * 0.86f, h * 0.78f) to AuthPalette.WarmIvory
            ).forEach { (pt, color) ->
                drawCircle(color = AuthPalette.ForestGreen, radius = 6.5.dp.toPx(), center = pt)
                drawCircle(color = color.copy(alpha = nodeAlpha), radius = 4.2.dp.toPx(), center = pt)
            }
        }
    }
}

@Composable
private fun HeroValueRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(AuthPalette.SageSoft),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AuthPalette.ForestGreen,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = AuthPalette.Charcoal
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = AuthPalette.CharcoalMuted,
                lineHeight = 18.sp
            )
        }
    }
}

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
                fadeIn(tween(360, delayMillis = delayMs, easing = ExpoOutEasing)) +
                    slideInVertically(
                        animationSpec = tween(480, delayMillis = delayMs, easing = ExpoOutEasing),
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
    AuthSystemBars(lightBars = true, restoreLightBars = restoreLightBars)

    val handleCreateAccount = onCreateAccount ?: onGetStarted
    val handleLogIn = onLogIn ?: onGetStarted

    val heroProgress = remember { Animatable(if (staticSnapshot) 1f else 0f) }
    var revealed by remember { mutableStateOf(staticSnapshot) }

    LaunchedEffect(staticSnapshot) {
        if (staticSnapshot) {
            heroProgress.snapTo(1f)
            revealed = true
            return@LaunchedEffect
        }
        revealed = true
        heroProgress.animateTo(1f, tween(820, easing = ExpoOutEasing))
    }

    val createInteraction = remember { MutableInteractionSource() }
    val loginInteraction = remember { MutableInteractionSource() }

    FoodBridgeTheme(darkTheme = false) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(AuthPalette.WarmIvory)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val viewportHeight = maxHeight

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = viewportHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Clean Brand Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(AuthPalette.ForestGreen),
                            contentAlignment = Alignment.Center
                        ) {
                            FoodBridgeBridgeEmblem(
                                modifier = Modifier.size(18.dp),
                                color = AuthPalette.WarmIvory,
                                progress = 1f,
                                strokeDp = 1.6.dp
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "FoodBridge",
                            style = MaterialTheme.typography.titleMedium,
                            color = AuthPalette.Charcoal,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp
                        )
                    }

                    // Forest Green Editorial Hero Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(AuthPalette.ForestGreen)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 22.dp)
                        ) {
                            FoodBridgeHeroIllustration(
                                progress = heroProgress.value,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(152.dp)
                            )

                            Spacer(modifier = Modifier.height(14.dp))

                            MaskedBaselineReveal(revealed, delayMs = 60, reducedMotion = reducedMotion) {
                                Text(
                                    text = "Surplus food,\nshared with dignity.",
                                    fontSize = 32.sp,
                                    lineHeight = 36.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.8).sp,
                                    color = AuthPalette.WarmIvory,
                                    modifier = Modifier.semantics { heading() }
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            MaskedBaselineReveal(revealed, delayMs = 140, reducedMotion = reducedMotion) {
                                Text(
                                    text = "Connect extra meals from kitchens and homes with nearby shelters, eligible households, and volunteers.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AuthPalette.WarmIvory.copy(alpha = 0.86f),
                                    lineHeight = 21.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Three calm hairline-separated value propositions
                    HeroValueRow(
                        icon = Icons.Default.PhotoCamera,
                        title = "List in minutes",
                        description = "Add a photo, confirm food details and timing, and choose who can claim."
                    )
                    HorizontalDivider(color = AuthPalette.Divider, thickness = 1.dp)
                    HeroValueRow(
                        icon = Icons.Default.Balance,
                        title = "Matched transparently",
                        description = "Ranked by distance, urgency, and capacity with clear rules."
                    )
                    HorizontalDivider(color = AuthPalette.Divider, thickness = 1.dp)
                    HeroValueRow(
                        icon = Icons.Default.Lock,
                        title = "Private by default",
                        description = "No public individual directory. Exact addresses unlock only for active pickups."
                    )
                }

                // Bottom Primary Actions
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = handleCreateAccount,
                        interactionSource = createInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 54.dp)
                            .calmPressScale(createInteraction),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AuthPalette.ForestGreen,
                            contentColor = AuthPalette.WarmIvory
                        ),
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp)
                    ) {
                        Text(
                            text = "Create Account",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = handleLogIn,
                        interactionSource = loginInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 52.dp)
                            .calmPressScale(loginInteraction),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AuthPalette.Divider),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = AuthPalette.IvorySurface,
                            contentColor = AuthPalette.ForestGreen
                        )
                    ) {
                        Text(
                            text = "Log In",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.5.sp
                        )
                    }
                }
            }
        }
    }
}

// ==========================================
// 3. LOGIN & ACCOUNT CREATION SCREEN — Warm Ivory Editorial
// ==========================================

@Composable
private fun AuthHeaderAtmosphere(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.background(AuthPalette.WarmIvory))
}

/**
 * Physical spring-sliding capsule control for Log In / Create Account.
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
            .background(AuthPalette.IvorySoft)
            .border(1.dp, AuthPalette.Divider, RoundedCornerShape(14.dp))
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
                .background(AuthPalette.ForestGreen)
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, label ->
                val isSelected = selectedIndex == index
                val labelColor by animateColorAsState(
                    targetValue = if (isSelected) AuthPalette.WarmIvory else AuthPalette.CharcoalMuted,
                    animationSpec = if (reducedMotion) snap() else tween(180),
                    label = "authTabText$index"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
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
        targetValue = if (isFocused) AuthPalette.IvorySurface else AuthPalette.IvorySurface,
        animationSpec = tween(160),
        label = "fieldContainer"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isError -> AuthPalette.ErrorInk
            isFocused -> AuthPalette.ForestGreen
            else -> AuthPalette.Divider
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
                        color = AuthPalette.CharcoalSoft,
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
                        tint = AuthPalette.ForestGreen,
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
                focusedTextColor = AuthPalette.Charcoal,
                unfocusedTextColor = AuthPalette.Charcoal,
                focusedBorderColor = borderColor,
                unfocusedBorderColor = borderColor,
                focusedLabelColor = if (isError) AuthPalette.ErrorInk else AuthPalette.ForestGreen,
                unfocusedLabelColor = AuthPalette.CharcoalSoft,
                cursorColor = AuthPalette.ForestGreen,
                focusedLeadingIconColor = AuthPalette.ForestGreen,
                unfocusedLeadingIconColor = AuthPalette.CharcoalSoft,
                focusedTrailingIconColor = AuthPalette.ForestGreen,
                unfocusedTrailingIconColor = AuthPalette.CharcoalSoft,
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
                    targetValue = when {
                        !active -> AuthPalette.Divider
                        score == 1 -> AuthPalette.Harvest
                        else -> AuthPalette.ForestGreen
                    },
                    animationSpec = tween(180),
                    label = "pwBar$bar"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(barColor)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = strengthLabel,
            style = MaterialTheme.typography.labelSmall,
            color = if (password.length < 6) AuthPalette.HarvestInk else AuthPalette.CharcoalMuted,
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
            .defaultMinSize(minHeight = 56.dp)
            .calmPressScale(interactionSource),
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AuthPalette.ForestGreen,
            contentColor = AuthPalette.WarmIvory,
            disabledContainerColor = AuthPalette.Divider,
            disabledContentColor = AuthPalette.CharcoalSoft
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
                    color = AuthPalette.WarmIvory,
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
            .defaultMinSize(minHeight = 50.dp)
            .calmPressScale(interactionSource),
        interactionSource = interactionSource,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AuthPalette.DividerStrong),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AuthPalette.IvorySurface,
            contentColor = AuthPalette.ForestGreen
        )
    ) {
        Text(text = text, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
    }
}

@Composable
private fun IndividualRecipientConsentCard(
    consentAccepted: Boolean,
    onConsentChange: (Boolean) -> Unit,
    showError: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(AuthPalette.SageSoft)
            .border(
                width = 1.dp,
                color = if (showError && !consentAccepted) AuthPalette.ErrorInk else AuthPalette.Sage,
                shape = RoundedCornerShape(14.dp)
            )
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = null,
                tint = AuthPalette.ForestGreen,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Private & Mediated Onboarding",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = AuthPalette.Charcoal
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "• Your name, phone number, and exact address are NEVER shown publicly or listed in any directory.",
            style = MaterialTheme.typography.bodySmall,
            color = AuthPalette.CharcoalMuted,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = "• Only your approximate neighborhood area is used for transparent, rules-based matching.",
            style = MaterialTheme.typography.bodySmall,
            color = AuthPalette.CharcoalMuted,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = "• Drop-off details are shared strictly with authorized pickup participants for an active delivery.",
            style = MaterialTheme.typography.bodySmall,
            color = AuthPalette.CharcoalMuted,
            lineHeight = 18.sp
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { onConsentChange(!consentAccepted) }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = consentAccepted,
                onCheckedChange = onConsentChange,
                colors = CheckboxDefaults.colors(
                    checkedColor = AuthPalette.ForestGreen,
                    checkmarkColor = AuthPalette.WarmIvory,
                    uncheckedColor = AuthPalette.CharcoalSoft
                )
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "I understand my identity and exact address remain private, and I consent to mediated eligibility review.",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = AuthPalette.Charcoal
            )
        }
        if (showError && !consentAccepted) {
            Text(
                text = "Please accept the privacy and consent disclosure to continue.",
                style = MaterialTheme.typography.labelSmall,
                color = AuthPalette.ErrorInk,
                modifier = Modifier.padding(start = 12.dp, top = 2.dp)
            )
        }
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
        title = "Individual / Household Donor",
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
        title = "Recipient Organization",
        subtitle = "NGOs & shelters claiming surplus allocations",
        badge = "Org Verify",
        icon = Icons.Default.VolunteerActivism
    ),
    RegisterRoleOption(
        code = "INDIVIDUAL_RECIPIENT",
        title = "Individual Recipient",
        subtitle = "Eligible person or household · private & mediated onboarding",
        badge = "Private Profile",
        icon = Icons.Default.Shield
    ),
    RegisterRoleOption(
        code = "VOLUNTEER",
        title = "Volunteer Responder",
        subtitle = "Pickup & delivery coordination in your neighborhood",
        badge = "ID Review",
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
    AuthSystemBars(lightBars = true, restoreLightBars = restoreLightBars)

    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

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
    var recipientConsentAccepted by remember { mutableStateOf(false) }
    var recipientConsentError by remember { mutableStateOf(false) }

    var showContent by remember { mutableStateOf(staticSnapshot) }
    LaunchedEffect(staticSnapshot) {
        if (!staticSnapshot) {
            delay(40L)
            showContent = true
        }
    }

    FoodBridgeTheme(darkTheme = false) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AuthPalette.WarmIvory)
        ) {
            // Calm architectural Sage horizon header band
            AuthHeaderAtmosphere(
                reducedMotion = staticSnapshot,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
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
                                .background(AuthPalette.IvorySurface)
                                .border(1.dp, AuthPalette.Divider, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to welcome",
                                tint = AuthPalette.Charcoal,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FoodBridgeBridgeEmblem(
                            modifier = Modifier.size(18.dp),
                            color = AuthPalette.ForestGreen,
                            progress = 1f,
                            strokeDp = 1.6.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "FoodBridge",
                            style = MaterialTheme.typography.titleSmall,
                            color = AuthPalette.Charcoal,
                            fontWeight = FontWeight.Bold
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
                                    text = if (tab == 0) "Welcome back." else "Join FoodBridge.",
                                    style = MaterialTheme.typography.displaySmall,
                                    color = AuthPalette.Charcoal,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = (-0.9).sp,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (tab == 0) {
                                        "Sign in to list food, claim pickups, or coordinate deliveries."
                                    } else {
                                        "Choose how you participate — donor, organization, individual recipient, or volunteer."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AuthPalette.CharcoalMuted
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
                                        text = "Compare Roles & Privacy Guide",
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
                                        text = "ACCOUNT ROLE & PATHWAY",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AuthPalette.ForestGreen,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 1.2.sp
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        registrationRoleOptions.forEach { option ->
                                            val isSelected = regRole == option.code
                                            val roleBg by animateColorAsState(
                                                targetValue = if (isSelected) AuthPalette.ForestSoft else AuthPalette.IvorySurface,
                                                animationSpec = tween(180),
                                                label = "roleBg${option.code}"
                                            )
                                            val roleBorder by animateColorAsState(
                                                targetValue = if (isSelected) AuthPalette.ForestGreen else AuthPalette.Divider,
                                                animationSpec = tween(180),
                                                label = "roleBorder${option.code}"
                                            )

                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .defaultMinSize(minHeight = 64.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(roleBg)
                                                    .border(
                                                        width = if (isSelected) 1.5.dp else 1.dp,
                                                        color = roleBorder,
                                                        shape = RoundedCornerShape(14.dp)
                                                    )
                                                    .clickable {
                                                        regRole = option.code
                                                        recipientConsentError = false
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
                                                            if (isSelected) AuthPalette.ForestGreen else AuthPalette.IvorySoft
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = option.icon,
                                                        contentDescription = null,
                                                        tint = if (isSelected) AuthPalette.WarmIvory else AuthPalette.CharcoalMuted,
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
                                                            color = AuthPalette.Charcoal
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(6.dp))
                                                                .background(
                                                                    if (option.code == "INDIVIDUAL_RECIPIENT") AuthPalette.SageSoft else AuthPalette.IvorySoft
                                                                )
                                                                .border(
                                                                    0.8.dp,
                                                                    if (option.code == "INDIVIDUAL_RECIPIENT") AuthPalette.Sage else AuthPalette.Divider,
                                                                    RoundedCornerShape(6.dp)
                                                                )
                                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = option.badge,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                color = AuthPalette.CharcoalMuted
                                                            )
                                                        }
                                                    }
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = option.subtitle,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        fontSize = 12.sp,
                                                        color = AuthPalette.CharcoalSoft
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
                                                    tint = if (isSelected) AuthPalette.ForestGreen else AuthPalette.DividerStrong,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                    if (regRole == "INDIVIDUAL_RECIPIENT") {
                                        IndividualRecipientConsentCard(
                                            consentAccepted = recipientConsentAccepted,
                                            onConsentChange = {
                                                recipientConsentAccepted = it
                                                if (it) recipientConsentError = false
                                            },
                                            showError = recipientConsentError
                                        )
                                    } else {
                                        FoodBridgeLegalComplianceCard(
                                            donorCategory = when (regRole) {
                                                "INDIVIDUAL" -> "INDIVIDUAL"
                                                "ORGANIZATION" -> "ORGANIZATION"
                                                else -> "BUSINESS"
                                            }
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(18.dp))
                                    AuthPrimaryButton(
                                        text = "Create Account",
                                        isLoading = uiState.isLoading,
                                        onClick = {
                                            focusManager.clearFocus()
                                            if (regRole == "INDIVIDUAL_RECIPIENT" && !recipientConsentAccepted) {
                                                recipientConsentError = true
                                                return@AuthPrimaryButton
                                            }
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

                        Spacer(modifier = Modifier.navigationBarsPadding())
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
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
                            "INDIVIDUAL" -> "Continue as Individual Donor"
                            "BUSINESS" -> "Continue as Business Donor"
                            "ORGANIZATION" -> "Continue as Organization Donor"
                            "RECIPIENT" -> "Continue as Recipient Organization"
                            "INDIVIDUAL_RECIPIENT" -> "Continue as Individual Recipient"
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
                Triple("INDIVIDUAL", "Individual / Household Donor", "Share homemade or unopened packaged food directly — no FSSAI number collected on app"),
                Triple("BUSINESS", "Business Donor", "Restaurants, caterers & bakeries — 14-digit FSSAI licence required"),
                Triple("ORGANIZATION", "Organization Donor", "Trusts, institutions & events — 14-digit FSSAI licence required"),
                Triple("RECIPIENT", "Recipient Organization (NGO / Shelter)", "Organizations & shelters requesting surplus allocations through review"),
                Triple("INDIVIDUAL_RECIPIENT", "Individual Recipient", "Eligible person or household — private, mediated onboarding (identity & exact address never public)"),
                Triple("VOLUNTEER", "Volunteer Responder", "Community & organization-assisted neighborhood pickup and delivery")
            )

            cards.forEach { (code, title, desc) ->
                val isSelected = selectedRole == code
                val icon = when (code) {
                    "INDIVIDUAL" -> Icons.Default.Home
                    "BUSINESS" -> Icons.Default.Storefront
                    "ORGANIZATION" -> Icons.Default.Apartment
                    "RECIPIENT" -> Icons.Default.VolunteerActivism
                    "INDIVIDUAL_RECIPIENT" -> Icons.Default.Lock
                    else -> Icons.AutoMirrored.Filled.DirectionsBike
                }
                val badge = when (code) {
                    "INDIVIDUAL" -> "No FSSAI on App"
                    "BUSINESS", "ORGANIZATION" -> "FSSAI Required"
                    "RECIPIENT" -> "Org Review"
                    "INDIVIDUAL_RECIPIENT" -> "Private Profile"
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
            if (selectedRole == "INDIVIDUAL_RECIPIENT") {
                Surface(
                    color = AuthPalette.SageSoft,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AuthPalette.Sage),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = AuthPalette.ForestGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Individual recipient profiles are strictly private. Your identity, phone number, and exact address are never displayed publicly or listed in any directory. Only authorized pickup participants see drop-off details for an active delivery.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AuthPalette.CharcoalMuted,
                            lineHeight = 18.sp
                        )
                    }
                }
            } else {
                FoodBridgeLegalComplianceCard(donorCategory = selectedCategory)
            }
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
                    "Reviewed NGOs and shelters help coordinate surplus food distributions transparently."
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
                text = "Reviewed volunteers coordinate pickups for organizations and authorized deliveries with task-scoped recipient details.",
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
                placeholder = { Text("e.g. KL01-2019001234 or URL") },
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
                    isVerified -> "Documentation Reviewed"
                    isRejected -> "Review Declined"
                    else -> "Review Pending"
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
                    isVerified -> "Your submitted documentation has been reviewed. You can now coordinate surplus food listings or requests."
                    isRejected -> "Your submission requires updated FSSAI or organization registration documentation. Contact support or re-register."
                    else -> "To support accountability and handling transparency, an administrator reviews submitted FSSAI or registration credentials before full access. FoodBridge does not certify or guarantee food safety."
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
