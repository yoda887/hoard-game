package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import androidx.compose.foundation.Canvas
import com.example.game.model.HudSnapshot
import com.example.game.model.OnboardingHint
import com.example.ui.theme.AmberGlow
import com.example.ui.theme.AmberSun
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.MeadowLight
import com.example.ui.theme.ParchmentCream
import com.example.ui.theme.ShepherdDogCyan
import com.example.ui.theme.ShepherdDogCyanLight
import com.example.ui.theme.TimberDark
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Diegetic, capsule-free landscape HUD:
 * - Projected wooden gate signboards + floating "+1" / "x2!" combo popups
 * - Diegetic Sun-to-Moon sunset arc at top-center (zero utility capsules!)
 * - Spring-bouncing floating sheep counter & live combo chain at top-left
 * - Edge-of-screen pulsing Wolf Head icon + directional pointer
 * - Dual virtual joysticks + Whistle/Bark + Golden Horn & Swift Gallop boosters (from Level 3)
 * - Soft contextual pulse hints that disappear immediately once acted upon (no rail arrows)
 */
@Composable
fun GameHudOverlay(
    hud: HudSnapshot,
    goldenHornCount: Int,
    swiftGallopCount: Int,
    onShepherdJoystick: (Float, Float) -> Unit,
    onDogJoystick: (Float, Float) -> Unit,
    onBark: () -> Unit,
    onWhistle: () -> Unit,
    onGoldenHorn: () -> Unit,
    onSwiftGallop: () -> Unit,
    onPause: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current

    val counterScale = remember { Animatable(1f) }
    LaunchedEffect(hud.pennedSheep) {
        if (hud.pennedSheep > 0) {
            counterScale.snapTo(1.36f)
            counterScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    val comboScale = remember { Animatable(1f) }
    LaunchedEffect(hud.comboCount) {
        if (hud.comboCount >= 2) {
            comboScale.snapTo(1.45f)
            comboScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "hud_pulse")
    val dangerPulse by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "danger_alpha"
    )
    val hintPulse by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 760, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hint_scale"
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullWidthPx = with(density) { maxWidth.toPx() }
        val fullHeightPx = with(density) { maxHeight.toPx() }

        // 1. Diegetic 3D-projected wooden gate signboards
        for (sign in hud.projectedPenSigns) {
            if (!sign.visible) continue
            val px = (sign.screenX * fullWidthPx).roundToInt()
            val py = (sign.screenY * fullHeightPx).roundToInt()
            val isFull = sign.count >= sign.capacity
            Box(
                modifier = Modifier
                    .offset { IntOffset(px - 26.dp.roundToPx(), py - 14.dp.roundToPx()) }
                    .background(
                        brush = Brush.verticalGradient(
                            if (isFull) listOf(Color(0xE8396B3D), Color(0xE8264829))
                            else listOf(Color(0xE8634224), Color(0xE8422B17))
                        ),
                        shape = RoundedCornerShape(6.dp)
                    )
                    .border(
                        width = 1.4.dp,
                        color = if (isFull) MeadowLight else Color(0xCC9C6E3B),
                        shape = RoundedCornerShape(6.dp)
                    )
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${sign.count}/${sign.capacity}",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        shadow = Shadow(Color(0xCC120A04), Offset(0f, 1.5f), 3f)
                    ),
                    color = if (isFull) MeadowLight else ParchmentCream
                )
            }
        }

        // 2. Floating golden "+1" / "x2!" / "x3!" popups rising from 3D corral entrance
        for (pop in hud.projectedPopups) {
            val px = (pop.screenX * fullWidthPx).roundToInt()
            val py = (pop.screenY * fullHeightPx).roundToInt()
            val alpha = (1f - pop.progress).coerceIn(0f, 1f)
            val baseSize = if (pop.isCombo) 29.sp else 24.sp
            val scale = 0.85f + (1f - (pop.progress - 0.2f).coerceIn(0f, 1f)) * (if (pop.isCombo) 0.55f else 0.42f)
            Text(
                text = pop.label,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = baseSize,
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(Color(0xEE1A1004), Offset(0f, 3f), 8f)
                ),
                color = if (pop.isCombo) Color(0xFFFFE066) else AmberGlow,
                modifier = Modifier
                    .offset { IntOffset(px - 20.dp.roundToPx(), py - 16.dp.roundToPx()) }
                    .scale(scale)
                    .alpha(alpha)
            )
        }

        // 3. Screen-edge pulsing red danger vignette + Wolf Head directional marker
        if (hud.wolfNearbyWarning) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val radius = maxOf(size.width, size.height) * 0.72f
                drawRect(
                    brush = Brush.radialGradient(
                        0.60f to Color.Transparent,
                        1.0f to CrimsonAlert.copy(alpha = 0.30f * dangerPulse),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = radius
                    )
                )
            }

            hud.wolfDirectionAngleRad?.let { angleRad ->
                EdgeWolfMarker(
                    angleRad = angleRad,
                    pulse = dangerPulse,
                    fullWidthPx = fullWidthPx,
                    fullHeightPx = fullHeightPx
                )
            }
        }

        // 4. Safe-Area Controls Layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 18.dp, vertical = 10.dp)
        ) {
            // TOP-LEFT: Capsule-free floating sheep counter + floating Combo indicator
            val sheepDesc = stringResource(R.string.hud_penned)
            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .scale(counterScale.value)
                        .semantics { contentDescription = sheepDesc }
                ) {
                    CasualArtBadge(
                        imageRes = R.drawable.ui_btn_sheep_1797477553635,
                        contentDescription = null,
                        size = 38.dp,
                        borderColor = AmberGlow,
                        borderWidth = 2.dp
                    )
                    Text(
                        text = "${hud.pennedSheep}/${hud.totalSheep - hud.lostSheep}",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            shadow = Shadow(
                                color = Color(0xDD140E08),
                                offset = Offset(0f, 3f),
                                blurRadius = 8f
                            )
                        ),
                        color = ParchmentCream
                    )
                }

                if (hud.comboCount >= 2 && hud.comboTimerRatio > 0f) {
                    Column(
                        horizontalAlignment = Alignment.Start,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .scale(comboScale.value)
                    ) {
                        Text(
                            text = "x${hud.comboCount}",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                shadow = Shadow(Color(0xEE1A1004), Offset(0f, 2f), 6f)
                            ),
                            color = AmberGlow
                        )
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0x66140E08))
                        ) {
                            Box(
                                modifier = Modifier
                                    .width((52f * hud.comboTimerRatio).dp)
                                    .height(4.dp)
                                    .background(AmberGlow)
                            )
                        }
                    }
                }
            }

            // TOP-CENTER: Diegetic Sun-to-Moon Sunset Horizon Arc (no capsule!)
            SunsetHorizonArc(
                duskProgress = hud.duskProgress,
                remainingSec = hud.sunsetRemainingSec,
                pulse = dangerPulse,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 2.dp)
            )

            // TOP-RIGHT: Compact Minimap + Floating Pause Button
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                PastureMinimap(hud = hud, height = 56.dp)

                Surface(
                    color = TimberDark.copy(alpha = 0.72f),
                    shape = CircleShape,
                    border = BorderStroke(1.4.dp, AmberGlow.copy(alpha = 0.45f))
                ) {
                    IconButton(
                        onClick = onPause,
                        modifier = Modifier.testTag("pause_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Pause,
                            contentDescription = stringResource(R.string.cd_pause),
                            tint = ParchmentCream,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            // BOTTOM-LEFT: Shepherd Joystick + Circular Whistle + (Level 3+) Golden Horn Booster
            Row(
                modifier = Modifier.align(Alignment.BottomStart),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier.scale(
                        if (hud.contextualHint == OnboardingHint.MOVE_JOYSTICKS) hintPulse else 1f
                    )
                ) {
                    VirtualJoystick(
                        label = stringResource(R.string.joystick_shepherd),
                        accentColor = AmberSun,
                        tag = "shepherd_joystick",
                        size = 116.dp,
                        onMove = onShepherdJoystick
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    if (hud.boostersUnlocked) {
                        val hornActive = hud.goldenHornActiveRatio > 0.01f
                        val hornCanTap = goldenHornCount > 0 && !hornActive
                        CasualMedallionButton(
                            imageRes = R.drawable.ui_btn_horn_1797477550773,
                            contentDescription = stringResource(R.string.cd_golden_horn),
                            borderColor = AmberGlow,
                            tag = "booster_golden_horn_button",
                            size = 50.dp,
                            enabled = hornCanTap,
                            ringProgress = if (hornActive) hud.goldenHornActiveRatio else null,
                            ringColor = AmberGlow,
                            countBadge = goldenHornCount,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onGoldenHorn()
                            },
                            modifier = Modifier.scale(
                                if (hud.contextualHint == OnboardingHint.TRY_BOOSTER && hornCanTap) hintPulse else 1f
                            )
                        )
                    }

                    val whistleReady = hud.whistleCooldownRatio <= 0.01f
                    CasualMedallionButton(
                        imageRes = R.drawable.ui_btn_whistle_1797477551610,
                        contentDescription = stringResource(R.string.cd_whistle),
                        borderColor = AmberGlow,
                        tag = "whistle_button",
                        size = 54.dp,
                        enabled = whistleReady,
                        ringProgress = if (!whistleReady) 1f - hud.whistleCooldownRatio else null,
                        ringColor = AmberGlow,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onWhistle()
                        }
                    )
                }
            }

            // BOTTOM-RIGHT: (Level 3+) Swift Gallop Booster + Circular Bark + Dog Joystick
            Row(
                modifier = Modifier.align(Alignment.BottomEnd),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    if (hud.boostersUnlocked) {
                        val gallopActive = hud.swiftGallopActiveRatio > 0.01f
                        val gallopCanTap = swiftGallopCount > 0 && !gallopActive
                        CasualMedallionButton(
                            imageRes = R.drawable.ui_btn_gallop_1797477552131,
                            contentDescription = stringResource(R.string.cd_swift_gallop),
                            borderColor = Color(0xFFFFD166),
                            tag = "booster_swift_gallop_button",
                            size = 50.dp,
                            enabled = gallopCanTap,
                            ringProgress = if (gallopActive) hud.swiftGallopActiveRatio else null,
                            ringColor = Color(0xFFFFD166),
                            countBadge = swiftGallopCount,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onSwiftGallop()
                            },
                            modifier = Modifier.scale(
                                if (hud.contextualHint == OnboardingHint.TRY_BOOSTER && gallopCanTap) hintPulse else 1f
                            )
                        )
                    }

                    val barkReady = hud.barkCooldownRatio <= 0.01f
                    CasualMedallionButton(
                        imageRes = R.drawable.ui_btn_bark_1797477550781,
                        contentDescription = stringResource(R.string.cd_bark),
                        borderColor = ShepherdDogCyanLight,
                        tag = "bark_button",
                        size = 54.dp,
                        enabled = barkReady,
                        ringProgress = if (!barkReady) 1f - hud.barkCooldownRatio else null,
                        ringColor = ShepherdDogCyanLight,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onBark()
                        },
                        modifier = Modifier.scale(
                            if (hud.contextualHint == OnboardingHint.BARK_WOLF) hintPulse else 1f
                        )
                    )
                }

                Box(
                    modifier = Modifier.scale(
                        if (hud.contextualHint == OnboardingHint.MOVE_JOYSTICKS) hintPulse else 1f
                    )
                ) {
                    VirtualJoystick(
                        label = stringResource(R.string.joystick_dog),
                        accentColor = ShepherdDogCyan,
                        tag = "dog_joystick",
                        size = 116.dp,
                        onMove = onDogJoystick
                    )
                }
            }
        }
    }
}

/**
 * Diegetic Sun-to-Moon sunset arc floating cleanly over the top horizon (no capsule!).
 * Visually communicates remaining daylight without reading text; displays urgent shadowed seconds only in final 15s.
 */
@Composable
private fun SunsetHorizonArc(
    duskProgress: Float,
    remainingSec: Float,
    pulse: Float,
    modifier: Modifier = Modifier
) {
    val desc = stringResource(R.string.cd_sunset_arc)
    val urgent = remainingSec <= 15f
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .semantics { contentDescription = desc }
            .scale(if (urgent) 0.98f + 0.06f * pulse else 1f)
    ) {
        Canvas(
            modifier = Modifier
                .width(136.dp)
                .height(32.dp)
        ) {
            val w = size.width
            val h = size.height
            val p = duskProgress.coerceIn(0f, 1f)

            // Soft shadowed sky arc path
            drawArc(
                color = Color(0x88140E08),
                startAngle = 195f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(10.dp.toPx(), 6.dp.toPx()),
                size = Size(w - 20.dp.toPx(), h * 1.9f),
                style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
            )
            // Remaining daylight golden-to-coral gradient arc
            drawArc(
                brush = Brush.horizontalGradient(
                    listOf(AmberGlow, Color(0xFFFF8844), Color(0xFF6B7FD7))
                ),
                startAngle = 195f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(10.dp.toPx(), 6.dp.toPx()),
                size = Size(w - 20.dp.toPx(), h * 1.9f),
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )

            // Moving Sun / Twilight Moon disc along the arc
            val angleDeg = 195f + 150f * p
            val angleRad = (angleDeg * PI / 180.0).toFloat()
            val rx = (w - 20.dp.toPx()) * 0.5f
            val ry = (h * 1.9f) * 0.5f
            val cx = w * 0.5f
            val cy = 6.dp.toPx() + ry
            val orbX = cx + cos(angleRad) * rx
            val orbY = cy + sin(angleRad) * ry

            val orbColor = when {
                p < 0.55f -> AmberGlow
                p < 0.85f -> Color(0xFFFF7A3D)
                else -> Color(0xFFD8E4FF)
            }
            // Glow halo + dark contrast outline so the Sun/Moon orb passes grayscale & sunlight readability
            drawCircle(
                color = orbColor.copy(alpha = 0.36f),
                radius = 11.5.dp.toPx(),
                center = Offset(orbX, orbY)
            )
            drawCircle(
                color = Color(0xDD140E08),
                radius = 7.6.dp.toPx(),
                center = Offset(orbX, orbY)
            )
            drawCircle(
                color = orbColor,
                radius = 6.2.dp.toPx(),
                center = Offset(orbX, orbY)
            )
            // Crescent cutout when nearing nightfall
            if (p >= 0.85f) {
                drawCircle(
                    color = Color(0xFF1D223B),
                    radius = 4.8.dp.toPx(),
                    center = Offset(orbX + 2.6.dp.toPx(), orbY - 1.4.dp.toPx())
                )
            }
        }

        if (urgent) {
            Text(
                text = "${remainingSec.roundToInt().coerceAtLeast(0)}",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(Color(0xEE180A06), Offset(0f, 2f), 6f)
                ),
                color = Color(0xFFFF9B6A)
            )
        }
    }
}

@Composable
private fun EdgeWolfMarker(
    angleRad: Float,
    pulse: Float,
    fullWidthPx: Float,
    fullHeightPx: Float
) {
    val density = LocalDensity.current
    val markerSizeDp = 62.dp
    val markerSizePx = with(density) { markerSizeDp.toPx() }
    val marginX = with(density) { 44.dp.toPx() }
    val marginY = with(density) { 38.dp.toPx() }

    val cx = fullWidthPx * 0.5f
    val cy = fullHeightPx * 0.5f
    val halfW = (cx - marginX).coerceAtLeast(40f)
    val halfH = (cy - marginY).coerceAtLeast(40f)

    val dirX = cos(angleRad)
    val dirY = sin(angleRad)
    val tx = if (abs(dirX) > 0.001f) halfW / abs(dirX) else Float.MAX_VALUE
    val ty = if (abs(dirY) > 0.001f) halfH / abs(dirY) else Float.MAX_VALUE
    val t = minOf(tx, ty)

    val edgeX = (cx + dirX * t - markerSizePx * 0.5f).roundToInt()
    val edgeY = (cy + dirY * t - markerSizePx * 0.5f).roundToInt()
    val wolfDesc = stringResource(R.string.wolf_short_alert)

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset { IntOffset(edgeX, edgeY) }
            .size(markerSizeDp)
            .scale(0.92f + 0.14f * pulse)
            .semantics { contentDescription = wolfDesc }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val center = Offset(w * 0.5f, h * 0.5f)
            val deg = (angleRad * 180.0 / PI).toFloat()

            drawCircle(
                color = CrimsonAlert.copy(alpha = 0.34f * pulse),
                radius = w * 0.48f,
                center = center
            )

            rotate(degrees = deg, pivot = center) {
                val pointer = Path().apply {
                    moveTo(w * 0.99f, h * 0.50f)
                    lineTo(w * 0.79f, h * 0.35f)
                    lineTo(w * 0.84f, h * 0.50f)
                    lineTo(w * 0.79f, h * 0.65f)
                    close()
                }
                drawPath(pointer, color = AmberGlow.copy(alpha = 0.75f + 0.25f * pulse))
            }
        }

        Image(
            painter = painterResource(id = R.drawable.ui_icon_wolf_1797477578179),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .border(2.dp, CrimsonAlert, CircleShape)
        )
    }
}
