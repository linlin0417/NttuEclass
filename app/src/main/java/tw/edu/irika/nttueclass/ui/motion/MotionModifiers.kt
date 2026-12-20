package tw.edu.irika.nttueclass.ui.motion

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Scales the element subtly on press using a GPU-composited [graphicsLayer].
 * Disabled automatically when [LocalReducedMotion] is enabled.
 */
fun Modifier.pressScaleFeedback(
    interactionSource: InteractionSource,
    pressedScale: Float = MotionTokens.PressScale
): Modifier = composed {
    if (LocalReducedMotion.current) return@composed this

    val isPressed by interactionSource.collectIsPressedAsState()
    val scaleState = animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = tween(
            durationMillis = if (isPressed) MotionTokens.ReducedFade else MotionTokens.Fast,
            easing = MotionTokens.StandardEasing
        ),
        label = "pressScale"
    )

    graphicsLayer {
        val scale = scaleState.value
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Draws a GPU-friendly shimmer skeleton sweep using [drawWithCache].
 * When [LocalReducedMotion] is enabled, renders a static muted rounded rectangle without
 * creating an infinite animation.
 */
fun Modifier.shimmerLoading(
    cornerRadius: Dp = 12.dp
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val baseColor = MaterialTheme.colorScheme.surfaceVariant
    // Lerping toward onSurface produces a clean lighter sheen in dark mode and a crisp cool sheen in light mode.
    val highlightColor = lerp(baseColor, MaterialTheme.colorScheme.onSurface, 0.09f)

    if (reducedMotion) {
        return@composed drawWithCache {
            val radius = CornerRadius(cornerRadius.toPx())
            onDrawBehind {
                drawRoundRect(
                    color = baseColor,
                    cornerRadius = radius
                )
            }
        }
    }

    val transition = rememberInfiniteTransition(label = "shimmer")
    val progressState = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = MotionTokens.ShimmerCycle,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerProgress"
    )

    drawWithCache {
        val width = size.width.coerceAtLeast(1f)
        val height = size.height.coerceAtLeast(1f)
        val bandWidth = width.coerceAtLeast(160f) * 0.9f
        val radiusPx = cornerRadius.toPx()
        val radius = CornerRadius(radiusPx)
        val clipPath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    cornerRadius = radius
                )
            )
        }
        val shimmerBrush = Brush.linearGradient(
            colors = listOf(baseColor, highlightColor, baseColor),
            start = Offset.Zero,
            end = Offset(bandWidth, height * 0.35f)
        )
        val travelDistance = width + bandWidth

        onDrawBehind {
            drawRoundRect(
                color = baseColor,
                cornerRadius = radius
            )
            val translateX = -bandWidth + travelDistance * progressState.value
            clipPath(clipPath) {
                translate(left = translateX) {
                    drawRect(
                        brush = shimmerBrush,
                        topLeft = Offset.Zero,
                        size = size.copy(width = bandWidth)
                    )
                }
            }
        }
    }
}

/**
 * Rotates a sync icon smoothly while [isSyncing] is true.
 * Creates no infinite animation when idle or when [LocalReducedMotion] is enabled.
 */
fun Modifier.rotatingSyncIcon(isSyncing: Boolean): Modifier = composed {
    if (!isSyncing || LocalReducedMotion.current) return@composed this

    val transition = rememberInfiniteTransition(label = "syncSpin")
    val angleState = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = MotionTokens.SyncSpinCycle,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "syncAngle"
    )

    graphicsLayer {
        rotationZ = angleState.value
    }
}
