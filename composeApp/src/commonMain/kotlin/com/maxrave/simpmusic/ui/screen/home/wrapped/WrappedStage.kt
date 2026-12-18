package com.maxrave.simpmusic.ui.screen.home.wrapped

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.viewModel.WrappedCard
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * What makes the reel a show: the app's own black with the logo's light moving on it, and content
 * that comes in piece by piece. Cards only ever say WHICH piece they are.
 */
internal object WrappedColors {
    val Ground = Color(0xFF07060B)
    val Red = Color(0xFFFF1A3C)
    val Pink = Color(0xFFF00A8C)
    val Violet = Color(0xFF8B1BFA)

    /** The one flat accent, light enough to read as small text on [Ground]. */
    val Accent = Color(0xFFFF5C93)

    /** The logo's sweep, left to right. */
    val Sweep = listOf(Red, Pink, Violet)

    /** The same sweep a step darker, for areas with white text on them. */
    val Fill = listOf(Color(0xFFD00A2E), Color(0xFFB8047A), Color(0xFF6A12D6))
}

private val LocalWrappedCard = compositionLocalOf { WrappedCard.OPENING }

/** Whether the card around is the one being watched. Null outside the reel, where nothing moves in. */
private val LocalWrappedOnStage = compositionLocalOf<Boolean?> { null }

/** The app's theme in the colours of [card]. */
@Composable
internal fun WrappedCardTheme(
    card: WrappedCard,
    onStage: Boolean? = null,
    content: @Composable () -> Unit,
) {
    val typography = MaterialTheme.typography
    val base = MaterialTheme.colorScheme
    val scheme =
        remember(base) {
            fun raised(alpha: Float) = RAISED.copy(alpha = alpha).compositeOver(WrappedColors.Ground)
            base.copy(
                primary = WrappedColors.Accent,
                onPrimary = INK,
                secondaryContainer = raised(0.2f),
                onSecondaryContainer = Color.White,
                background = WrappedColors.Ground,
                onBackground = Color.White,
                surface = WrappedColors.Ground,
                onSurface = Color.White,
                onSurfaceVariant = CAPTION,
                outlineVariant = Color.White.copy(alpha = 0.28f),
                surfaceContainerHighest = raised(0.26f),
                surfaceContainerHigh = raised(0.19f),
                surfaceContainer = raised(0.13f),
                surfaceContainerLow = raised(0.07f),
            )
        }
    MaterialTheme(
        colorScheme = scheme,
        // The app's captions are a muted grey made for a neutral page; on these grounds they need to be near white.
        typography =
            remember(typography) {
                typography.copy(
                    bodySmall = typography.bodySmall.copy(color = CAPTION),
                    bodyMedium = typography.bodyMedium.copy(color = CAPTION),
                )
            },
    ) {
        CompositionLocalProvider(
            LocalWrappedCard provides card,
            LocalWrappedOnStage provides onStage,
            content = content,
        )
    }
}

/**
 * The card's ground: black, with the logo's red and violet drifting in from the sides as they do on
 * the app icon, and one of the logo's own shapes moving in front of them.
 *
 * Reaches above and below the card, under the header and the footer, so it belongs to the page and
 * slides in with it instead of leaving two bars behind.
 */
@Composable
internal fun Modifier.wrappedGround(): Modifier {
    val card = LocalWrappedCard.current
    val turn =
        rememberInfiniteTransition(label = "wrappedGround").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(GROUND_TURN_MS, easing = LinearEasing)),
            label = "wrappedGround",
        )
    return drawBehind {
        val over = WrappedTokens.HeaderHeight.toPx() * 2
        clipRect(top = -over, bottom = size.height + over) {
            drawRect(WrappedColors.Ground, Offset(0f, -over), Size(size.width, size.height + over * 2))
            val angle = turn.value * FULL_TURN
            // Every card starts somewhere else on the round, so no two look the same.
            val drift = angle + card.ordinal * 1.3f
            glow(WrappedColors.Red, 0.42f, Offset(size.width * (0.02f + 0.16f * cos(drift)), size.height * (0.28f + 0.22f * sin(drift))))
            glow(WrappedColors.Violet, 0.50f, Offset(size.width * (0.98f - 0.16f * cos(drift)), size.height * (0.72f - 0.22f * sin(drift))))
            glow(WrappedColors.Pink, 0.16f, Offset(size.width * (0.5f + 0.3f * sin(drift * 2)), size.height * (0.5f + 0.3f * cos(drift))))
            when (card.ordinal % 3) {
                0 -> orbits(angle)
                1 -> equalizer(angle)
                else -> pulses(turn.value)
            }
        }
    }
}

private fun DrawScope.glow(
    color: Color,
    strength: Float,
    centre: Offset,
) {
    val radius = size.height * 0.55f
    drawCircle(
        brush =
            Brush.radialGradient(
                0f to color.copy(alpha = strength),
                0.35f to color.copy(alpha = strength * 0.45f),
                0.7f to color.copy(alpha = strength * 0.1f),
                1f to color.copy(alpha = 0f),
                center = centre,
                radius = radius,
            ),
        radius = radius,
        center = centre,
    )
}

/** The logo's two loops, turning around each other. */
private fun DrawScope.orbits(angle: Float) {
    val centre = Offset(size.width * 0.5f, size.height * 0.36f)
    val loop = Size(size.width * 1.15f, size.width * 0.55f)
    val brush = Brush.linearGradient(WrappedColors.Sweep, Offset(0f, 0f), Offset(size.width, size.height * 0.6f))
    for (index in 0..1) {
        // One turns a full round, the other goes back one, so both close the loop.
        rotate(degrees = angle / FULL_TURN * 360f * (if (index == 0) 1 else -1) + index * 50f, pivot = centre) {
            drawOval(
                brush = brush,
                topLeft = centre - Offset(loop.width / 2, loop.height / 2),
                size = loop,
                alpha = 0.34f,
                style = Stroke(width = (if (index == 0) 9.dp else 3.dp).toPx()),
            )
        }
    }
}

/** The logo's sound bars along the foot of the card. */
private fun DrawScope.equalizer(angle: Float) {
    val step = size.width / BAR_COUNT
    val foot = size.height + WrappedTokens.FooterHeight.toPx()
    val brush = Brush.horizontalGradient(WrappedColors.Sweep)
    repeat(BAR_COUNT) { index ->
        val height = size.height * 0.34f * barLevel(index, angle)
        drawRoundRect(
            brush = brush,
            topLeft = Offset(step * (index + 0.22f), foot - height),
            size = Size(step * 0.56f, height + step),
            cornerRadius = CornerRadius(step * 0.28f),
            alpha = 0.20f,
        )
    }
}

/** Rings of sound running outwards and fading. */
private fun DrawScope.pulses(turn: Float) {
    val centre = Offset(size.width * 0.5f, size.height * 0.34f)
    val brush = Brush.linearGradient(WrappedColors.Sweep, Offset(0f, 0f), Offset(size.width, size.height * 0.7f))
    repeat(PULSE_COUNT) { index ->
        val out = (index.toFloat() / PULSE_COUNT + turn * PULSE_STEPS) % 1f
        drawCircle(
            brush = brush,
            radius = size.width * (0.2f + 0.95f * out),
            center = centre,
            alpha = 0.36f * (1f - out) * (out * 6f).coerceAtMost(1f),
            style = Stroke(2.5.dp.toPx()),
        )
    }
}

/** 0..1, different for every bar, and back where it began after a full turn. */
private fun barLevel(
    index: Int,
    angle: Float,
): Float = 0.25f + 0.75f * abs(sin(angle * (9 + index * 5 % 7) + index * 1.7f)) * (0.6f + 0.4f * sin(angle * 3 + index))

/** The logo's sound bars as a piece of their own, dancing around a middle line. */
@Composable
internal fun WrappedEqualizer(modifier: Modifier = Modifier) {
    val angle =
        rememberInfiniteTransition(label = "wrappedEqualizer").animateFloat(
            initialValue = 0f,
            targetValue = FULL_TURN,
            animationSpec = infiniteRepeatable(tween(GROUND_TURN_MS, easing = LinearEasing)),
            label = "wrappedEqualizer",
        )
    Canvas(modifier) {
        val step = size.width / BAR_COUNT
        val brush = Brush.horizontalGradient(WrappedColors.Sweep)
        repeat(BAR_COUNT) { index ->
            // Higher towards the middle, the way the bars stand in the logo.
            val arch = 1f - 0.7f * abs(index - (BAR_COUNT - 1) / 2f) / (BAR_COUNT / 2f)
            val height = (size.height * arch * barLevel(index, angle.value)).coerceAtLeast(step * 0.5f)
            drawRoundRect(
                brush = brush,
                topLeft = Offset(step * (index + 0.25f), (size.height - height) / 2),
                size = Size(step * 0.5f, height),
                cornerRadius = CornerRadius(step * 0.25f),
            )
        }
    }
}

/** Hangs a picture in the air: a slight [tilt] and a slow bob. Stands still outside the reel. */
@Composable
internal fun Modifier.wrappedFloat(tilt: Float = 0f): Modifier {
    if (LocalWrappedOnStage.current == null) return graphicsLayer { rotationZ = tilt }
    val angle =
        rememberInfiniteTransition(label = "wrappedFloat").animateFloat(
            initialValue = 0f,
            targetValue = FULL_TURN,
            animationSpec = infiniteRepeatable(tween(FLOAT_TURN_MS, easing = LinearEasing)),
            label = "wrappedFloat",
        )
    return graphicsLayer {
        rotationZ = tilt + 1.6f * sin(angle.value)
        translationY = 6.dp.toPx() * cos(angle.value)
    }
}

/** Lets a piece of the card rise into place, the [step]th one to do so. */
@Composable
internal fun Modifier.wrappedReveal(step: Int): Modifier {
    val shown = stageProgress(step) ?: return this
    return graphicsLayer {
        alpha = shown.value.coerceIn(0f, 1f)
        translationY = (1f - shown.value) * REVEAL_RISE.toPx()
    }
}

/** The same for a drawing: it springs up to its size. */
@Composable
internal fun Modifier.wrappedPop(step: Int): Modifier {
    val shown = stageProgress(step) ?: return this
    return graphicsLayer {
        alpha = shown.value.coerceIn(0f, 1f)
        val scale = 0.6f + 0.4f * shown.value
        scaleX = scale
        scaleY = scale
    }
}

/** Counts up to [target] while the card comes in. */
@Composable
internal fun wrappedCountUp(target: Long): Long {
    val onStage = LocalWrappedOnStage.current ?: return target
    val share = remember { Animatable(0f) }
    LaunchedEffect(onStage) {
        if (onStage) share.animateTo(1f, tween(COUNT_UP_MS, easing = FastOutSlowInEasing)) else share.snapTo(0f)
    }
    return (target * share.value.toDouble()).toLong()
}

@Composable
private fun stageProgress(step: Int): Animatable<Float, AnimationVector1D>? {
    val onStage = LocalWrappedOnStage.current ?: return null
    val shown = remember { Animatable(0f) }
    LaunchedEffect(onStage) {
        if (onStage) {
            delay(step * REVEAL_STEP_MS)
            shown.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 180f))
        } else {
            shown.snapTo(0f)
        }
    }
    return shown
}

private val INK = Color(0xFF120B1F)
private val RAISED = Color(0xFFC9A6FF)
private val CAPTION = Color.White.copy(alpha = 0.88f)

private val FULL_TURN = 2 * PI.toFloat()
private const val GROUND_TURN_MS = 40_000
private const val FLOAT_TURN_MS = 6_000
private const val BAR_COUNT = 19
private const val PULSE_COUNT = 6
private const val PULSE_STEPS = 5
private const val REVEAL_STEP_MS = 140L
private val REVEAL_RISE = 56.dp
private const val COUNT_UP_MS = 1_600
