package tw.edu.irika.nttueclass.ui.motion

import android.graphics.Matrix
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val PressInSpec = tween<Float>(
    durationMillis = MotionTokens.ReducedFade,
    easing = MotionTokens.StandardEasing
)

private val ReleaseOutSpec = tween<Float>(
    durationMillis = MotionTokens.Fast,
    easing = MotionTokens.StandardEasing
)

private val SyncSpinSpec = infiniteRepeatable<Float>(
    animation = tween(
        durationMillis = MotionTokens.SyncSpinCycle,
        easing = LinearEasing
    ),
    repeatMode = RepeatMode.Restart
)

private val ShimmerAnimSpec = infiniteRepeatable<Float>(
    animation = tween(
        durationMillis = MotionTokens.ShimmerCycle,
        easing = LinearEasing
    ),
    repeatMode = RepeatMode.Restart
)

/**
 * Theme-resolved colors for shimmer placeholders.
 */
@Immutable
data class ShimmerColors(
    val base: Color,
    val highlight: Color
)

/**
 * Shared shimmer animation phase (`0f..1f`) provided by [ProvideShimmerPhase].
 * Reading [State.value] inside draw phase keeps recomposition cost at zero.
 * `null` indicates reduced motion or no active provider (renders static fill).
 */
val LocalShimmerPhase = compositionLocalOf<State<Float>?> { null }

/**
 * Shared light/dark-aware shimmer colors provided by [ProvideShimmerPhase].
 */
val LocalShimmerColors = compositionLocalOf<ShimmerColors?> { null }

/**
 * Provides a single shared shimmer animation clock and resolved theme colors
 * for all descendant [shimmerLoading] modifiers.
 */
@Composable
fun ProvideShimmerPhase(content: @Composable () -> Unit) {
    val reducedMotion = LocalReducedMotion.current
    val baseColor = MaterialTheme.colorScheme.surfaceVariant
    // Lerping toward onSurface produces a clean lighter sheen in dark mode and a crisp cool sheen in light mode.
    val highlightColor = lerp(baseColor, MaterialTheme.colorScheme.onSurface, 0.09f)
    val colors = remember(baseColor, highlightColor) {
        ShimmerColors(base = baseColor, highlight = highlightColor)
    }

    if (reducedMotion) {
        CompositionLocalProvider(
            LocalShimmerPhase provides null,
            LocalShimmerColors provides colors,
            content = content
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "shimmer")
    val phaseState = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = ShimmerAnimSpec,
        label = "shimmerProgress"
    )

    CompositionLocalProvider(
        LocalShimmerPhase provides phaseState,
        LocalShimmerColors provides colors,
        content = content
    )
}

/**
 * Scales the element subtly on press using a [LayoutModifierNode] and a GPU-composited layer.
 * Allocates no layer while idle and causes zero recompositions on touch events.
 * Disabled automatically when [LocalReducedMotion] is enabled.
 */
fun Modifier.pressScaleFeedback(
    interactionSource: InteractionSource,
    pressedScale: Float = MotionTokens.PressScale
): Modifier = this then PressScaleElement(interactionSource, pressedScale)

private data class PressScaleElement(
    val interactionSource: InteractionSource,
    val pressedScale: Float
) : ModifierNodeElement<PressScaleNode>() {
    override fun create(): PressScaleNode = PressScaleNode(interactionSource, pressedScale)

    override fun update(node: PressScaleNode) {
        node.update(interactionSource, pressedScale)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "pressScaleFeedback"
        properties["interactionSource"] = interactionSource
        properties["pressedScale"] = pressedScale
    }
}

private class PressScaleNode(
    private var interactionSource: InteractionSource,
    private var pressedScale: Float
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean = false

    private val scaleAnim = Animatable(1f)
    private var collectJob: Job? = null
    private var animJob: Job? = null
    private var pressCount: Int = 0
    private var useLayer: Boolean by mutableStateOf(false)

    override fun onAttach() {
        pressCount = 0
        useLayer = false
        if (scaleAnim.value != 1f) {
            animJob = coroutineScope.launch {
                scaleAnim.snapTo(1f)
            }
        }
        startCollecting()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        animJob?.cancel()
        animJob = null
        pressCount = 0
        useLayer = false
    }

    fun update(newInteractionSource: InteractionSource, newPressedScale: Float) {
        val scaleChanged = pressedScale != newPressedScale
        pressedScale = newPressedScale

        if (interactionSource != newInteractionSource) {
            interactionSource = newInteractionSource
            collectJob?.cancel()
            pressCount = 0
            if (isAttached) {
                animateToTarget(pressed = false)
                startCollecting()
            }
        } else if (scaleChanged && pressCount > 0 && isAttached) {
            animateToTarget(pressed = true)
        }
    }

    private fun startCollecting() {
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressCount++
                        if (pressCount == 1) {
                            animateToTarget(pressed = true)
                        }
                    }

                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> {
                        pressCount = (pressCount - 1).coerceAtLeast(0)
                        if (pressCount == 0) {
                            animateToTarget(pressed = false)
                        }
                    }
                }
            }
        }
    }

    private fun animateToTarget(pressed: Boolean) {
        if (!isAttached) return
        if (currentValueOf(LocalReducedMotion)) {
            animJob?.cancel()
            if (scaleAnim.value != 1f) {
                animJob = coroutineScope.launch {
                    scaleAnim.snapTo(1f)
                    useLayer = false
                }
            } else {
                animJob = null
                useLayer = false
            }
            return
        }

        val target = if (pressed) pressedScale else 1f
        if (target == scaleAnim.value && !scaleAnim.isRunning) {
            if (!pressed) useLayer = false
            return
        }

        animJob?.cancel()
        useLayer = true
        val spec = if (pressed) PressInSpec else ReleaseOutSpec
        animJob = coroutineScope.launch {
            scaleAnim.animateTo(targetValue = target, animationSpec = spec)
            if (!pressed && pressCount == 0 && scaleAnim.value == 1f) {
                useLayer = false
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val reducedMotion = currentValueOf(LocalReducedMotion)
        return layout(placeable.width, placeable.height) {
            if (useLayer && !reducedMotion) {
                placeable.placeWithLayer(0, 0) {
                    val s = scaleAnim.value
                    if (s != 1f) {
                        scaleX = s
                        scaleY = s
                    }
                }
            } else {
                placeable.place(0, 0)
            }
        }
    }
}

/**
 * Draws a GPU-friendly shimmer skeleton sweep directly with `drawRoundRect` and a cached
 * [LinearGradientShader] matrix transform (zero [androidx.compose.ui.graphics.Path], zero
 * stencil clip, zero recomposition).
 *
 * Wrap skeleton containers with [ProvideShimmerPhase] to share a single animation clock across
 * all placeholders. When [LocalReducedMotion] is enabled or no phase is provided, renders a
 * static rounded rectangle.
 */
fun Modifier.shimmerLoading(
    cornerRadius: Dp = 12.dp
): Modifier = this then ShimmerElement(cornerRadius)

private data class ShimmerElement(
    val cornerRadius: Dp
) : ModifierNodeElement<ShimmerNode>() {
    override fun create(): ShimmerNode = ShimmerNode(cornerRadius)

    override fun update(node: ShimmerNode) {
        if (node.cornerRadius != cornerRadius) {
            node.cornerRadius = cornerRadius
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "shimmerLoading"
        properties["cornerRadius"] = cornerRadius
    }
}

private class ShimmerNode(
    var cornerRadius: Dp
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean = false

    private var cachedSize: Size = Size.Unspecified
    private var cachedBaseColor: Color = Color.Unspecified
    private var cachedHighlightColor: Color = Color.Unspecified
    private var cachedCornerRadiusDp: Dp = Dp.Unspecified
    private var cachedDensity: Float = Float.NaN
    private var cachedCornerRadius: CornerRadius = CornerRadius.Zero
    private var cachedShader: Shader? = null
    private val shimmerPaint: Paint = Paint().apply { isAntiAlias = true }
    private var bandWidth: Float = 0f
    private var travelDistance: Float = 0f
    private val shaderMatrix = Matrix()

    override fun ContentDrawScope.draw() {
        if (size.isEmpty()) {
            drawContent()
            return
        }

        val densityValue = currentValueOf(LocalDensity).density
        if (cachedCornerRadiusDp != cornerRadius || cachedDensity != densityValue) {
            cachedCornerRadiusDp = cornerRadius
            cachedDensity = densityValue
            cachedCornerRadius = CornerRadius(cornerRadius.toPx())
        }

        val resolvedColors = currentValueOf(LocalShimmerColors)
        val baseColor = resolvedColors?.base ?: currentValueOf(LocalContentColor).copy(alpha = 0.12f)
        val phaseState = currentValueOf(LocalShimmerPhase)
        val reducedMotion = currentValueOf(LocalReducedMotion)

        if (reducedMotion || phaseState == null || resolvedColors == null) {
            drawRoundRect(
                color = baseColor,
                cornerRadius = cachedCornerRadius
            )
            drawContent()
            return
        }

        val highlightColor = resolvedColors.highlight
        if (
            cachedShader == null ||
            cachedSize != size ||
            cachedBaseColor != baseColor ||
            cachedHighlightColor != highlightColor
        ) {
            cachedSize = size
            cachedBaseColor = baseColor
            cachedHighlightColor = highlightColor
            val width = size.width.coerceAtLeast(1f)
            val height = size.height.coerceAtLeast(1f)
            bandWidth = width.coerceAtLeast(160f) * 0.9f
            travelDistance = width + bandWidth
            cachedShader = LinearGradientShader(
                from = Offset.Zero,
                to = Offset(bandWidth, height * 0.35f),
                colors = listOf(baseColor, highlightColor, baseColor),
                tileMode = TileMode.Clamp
            )
        }

        val shader = cachedShader
        if (shader != null) {
            val translateX = -bandWidth + travelDistance * phaseState.value
            shaderMatrix.setTranslate(translateX, 0f)
            shader.setLocalMatrix(shaderMatrix)
            // Re-bind after setLocalMatrix so android.graphics.Paint picks up the updated native shader.
            shimmerPaint.shader = shader
            drawIntoCanvas { canvas ->
                canvas.drawRoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = size.height,
                    radiusX = cachedCornerRadius.x,
                    radiusY = cachedCornerRadius.y,
                    paint = shimmerPaint
                )
            }
        } else {
            drawRoundRect(
                color = baseColor,
                cornerRadius = cachedCornerRadius
            )
        }

        drawContent()
    }
}

/**
 * Rotates a sync icon smoothly while [isSyncing] is true using a [LayoutModifierNode].
 * Allocates no layer and runs no animation when idle or when [LocalReducedMotion] is enabled.
 */
fun Modifier.rotatingSyncIcon(isSyncing: Boolean): Modifier =
    this then RotatingSyncElement(isSyncing)

private data class RotatingSyncElement(
    val isSyncing: Boolean
) : ModifierNodeElement<RotatingSyncNode>() {
    override fun create(): RotatingSyncNode = RotatingSyncNode(isSyncing)

    override fun update(node: RotatingSyncNode) {
        node.update(isSyncing)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "rotatingSyncIcon"
        properties["isSyncing"] = isSyncing
    }
}

private class RotatingSyncNode(
    private var isSyncing: Boolean
) : Modifier.Node(), LayoutModifierNode, CompositionLocalConsumerModifierNode {
    override val shouldAutoInvalidate: Boolean = false

    private val angleAnim = Animatable(0f)
    private var spinJob: Job? = null
    private var isSpinning: Boolean = false
    private var useLayer: Boolean by mutableStateOf(false)

    override fun onAttach() {
        updateSpinState()
    }

    override fun onDetach() {
        isSpinning = false
        spinJob?.cancel()
        spinJob = null
        useLayer = false
    }

    fun update(newIsSyncing: Boolean) {
        if (isSyncing == newIsSyncing) return
        isSyncing = newIsSyncing
        updateSpinState()
    }

    private fun updateSpinState() {
        if (!isAttached) return
        val shouldSpin = isSyncing && !currentValueOf(LocalReducedMotion)
        if (shouldSpin) {
            if (isSpinning && spinJob?.isActive == true) return
            spinJob?.cancel()
            isSpinning = true
            useLayer = true
            spinJob = coroutineScope.launch {
                angleAnim.snapTo(0f)
                angleAnim.animateTo(
                    targetValue = 360f,
                    animationSpec = SyncSpinSpec
                )
            }
        } else {
            isSpinning = false
            spinJob?.cancel()
            if (angleAnim.value != 0f) {
                spinJob = coroutineScope.launch {
                    angleAnim.snapTo(0f)
                    useLayer = false
                }
            } else {
                spinJob = null
                useLayer = false
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        val reducedMotion = currentValueOf(LocalReducedMotion)
        return layout(placeable.width, placeable.height) {
            if (useLayer && !reducedMotion) {
                placeable.placeWithLayer(0, 0) {
                    val angle = angleAnim.value
                    if (angle != 0f) {
                        rotationZ = angle
                    }
                }
            } else {
                placeable.place(0, 0)
            }
        }
    }
}
