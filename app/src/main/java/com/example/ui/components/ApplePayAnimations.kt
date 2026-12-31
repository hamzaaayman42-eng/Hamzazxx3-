package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Contactless
import androidx.compose.material.icons.rounded.SouthWest
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.BankingAccent400
import com.example.ui.theme.BankingAccent600
import com.example.ui.theme.BankingAccent800
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Calm, Apple Pay–style concentric ripple indicator for active Pay & Receive waiting states.
 * Pure visual polish with zero technical transport labels.
 */
@Composable
fun ContactlessRippleIndicator(
    isReceiveMode: Boolean = false,
    isConnecting: Boolean = false,
    size: Dp = 156.dp,
    accentColor: Color = BankingAccent400,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "contactless_ripple")
    val duration = if (isConnecting) 1200 else 2100

    val ring0 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = duration, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ring0",
    )
    val ring1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = duration, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset(duration / 3),
        ),
        label = "ring1",
    )
    val ring2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = duration, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
            initialStartOffset = androidx.compose.animation.core.StartOffset((duration * 2) / 3),
        ),
        label = "ring2",
    )
    val hubPulse by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.05f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isConnecting) 550 else 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "hub_pulse",
    )

    val centerIcon: ImageVector = if (isReceiveMode) Icons.Rounded.SouthWest else Icons.Rounded.Contactless

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxRadius = this.size.minDimension / 2f
            val minRadius = maxRadius * 0.34f
            val strokeWidth = if (isConnecting) 3.dp.toPx() else 2.2.dp.toPx()

            listOf(ring0, ring1, ring2).forEach { progress ->
                val radius = minRadius + (maxRadius - minRadius) * progress
                val alpha = (1f - progress) * if (isConnecting) 0.72f else 0.48f
                drawCircle(
                    color = accentColor.copy(alpha = alpha.coerceIn(0f, 1f)),
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokeWidth),
                )
            }

            // Subtle inner glow disk
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.28f),
                        accentColor.copy(alpha = 0.0f),
                    ),
                    center = center,
                    radius = maxRadius * 0.62f,
                ),
                radius = maxRadius * 0.62f,
                center = center,
            )
        }

        // Sleek circular center hub
        Box(
            modifier = Modifier
                .size(size * 0.46f)
                .scale(hubPulse)
                .clip(CircleShape)
                .background(
                    brush = Brush.linearGradient(
                        colors = listOf(BankingAccent600, BankingAccent800),
                    ),
                )
                .border(
                    width = 1.5.dp,
                    color = Color.White.copy(alpha = 0.26f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = centerIcon,
                contentDescription = contentDescription,
                tint = Color.White,
                modifier = Modifier.size(size * 0.22f),
            )
        }
    }
}

/**
 * Apple Pay–inspired animated completion checkmark:
 * 1) Draws outer circle stroke smoothly (0° -> 360°)
 * 2) Fills disk gently with muted deep banking emerald
 * 3) Draws crisp white checkmark with PathMeasure
 * 4) Finishes with a calm spring settle bounce + one-shot haptic confirmation
 */
@Composable
fun ApplePayCheckmark(
    size: Dp = 112.dp,
    ringColor: Color = BankingAccent600,
    fillColor: Color = BankingAccent600,
    checkColor: Color = Color.White,
    triggerHaptics: Boolean = true,
    contentDescription: String? = null,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val circleProgress = remember { Animatable(0f) }
    val fillAlpha = remember { Animatable(0f) }
    val checkProgress = remember { Animatable(0f) }
    val bounceScale = remember { Animatable(0.84f) }

    LaunchedEffect(Unit) {
        if (triggerHaptics) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        launch {
            circleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            )
        }
        launch {
            bounceScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
        delay(220L)
        launch {
            fillAlpha.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            )
        }
        delay(100L)
        checkProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .scale(bounceScale.value),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = 4.5.dp.toPx()
            val radius = (this.size.minDimension - strokePx * 2f) / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // Soft outer halo pulse
            if (fillAlpha.value > 0.01f) {
                drawCircle(
                    color = fillColor.copy(alpha = 0.14f * fillAlpha.value),
                    radius = this.size.minDimension / 2f,
                    center = center,
                )
            }

            // Filled circle
            if (fillAlpha.value > 0.01f) {
                drawCircle(
                    color = fillColor.copy(alpha = fillAlpha.value),
                    radius = radius,
                    center = center,
                )
            }

            // Sweeping outer ring
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * circleProgress.value,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f),
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            // Animated checkmark drawn via PathMeasure
            if (checkProgress.value > 0.01f) {
                val w = this.size.width
                val h = this.size.height
                val fullCheck = Path().apply {
                    moveTo(w * 0.29f, h * 0.51f)
                    lineTo(w * 0.44f, h * 0.66f)
                    lineTo(w * 0.72f, h * 0.36f)
                }
                val measure = PathMeasure()
                measure.setPath(fullCheck, false)
                val partialCheck = Path()
                measure.getSegment(0f, measure.length * checkProgress.value, partialCheck, true)

                drawPath(
                    path = partialCheck,
                    color = checkColor,
                    style = Stroke(
                        width = (this.size.minDimension * 0.072f).coerceAtLeast(3.dp.toPx()),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * Subtle breathing emerald glow frame wrapped around VirtualCardView during active Pay/Receive.
 */
@Composable
fun CardTapPulse(
    active: Boolean,
    cornerRadius: Dp = 20.dp,
    glowColor: Color = BankingAccent400,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "card_tap_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.20f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "card_glow_alpha",
    )

    Box(
        modifier = modifier.then(
            if (active) {
                Modifier.border(
                    width = 2.dp,
                    color = glowColor.copy(alpha = pulseAlpha),
                    shape = RoundedCornerShape(cornerRadius),
                )
            } else {
                Modifier
            }
        ),
    ) {
        content()
    }
}
