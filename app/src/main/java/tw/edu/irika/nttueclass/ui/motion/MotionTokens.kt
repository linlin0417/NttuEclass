package tw.edu.irika.nttueclass.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset

/**
 * Shared timing, easing, and geometry tokens for the NttuEclass Material 3 motion system.
 *
 * All transitions should prefer GPU-composited properties (alpha, translation, scale, rotation)
 * and reference these tokens rather than hardcoding durations or curves.
 */
object MotionTokens {
    // Duration constants (ms)
    const val Instant = 0
    const val ReducedFade = 90
    const val Fast = 150
    const val TabCrossfade = 180
    const val Medium = 260
    const val Slow = 360
    const val ShimmerCycle = 1200
    const val SyncSpinCycle = 850

    // Derived navigation transition durations (ms)
    internal const val DrillInExit = 200
    internal const val DrillInPopEnter = 220
    internal const val DrillInPopExit = 240
    internal const val ModalEnter = 220
    internal const val ModalExit = 180

    // Material 3 easing curves
    val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
    val StandardEasing: Easing = CubicBezierEasing(0.2f, 0.0f, 0.0f, 1.0f)

    // Slide fractions
    const val DrillInSlideFraction = 0.08f
    internal const val DrillInParallaxFraction = 0.04f
    const val ModalSlideFraction = 0.06f

    // Interactive press scale
    const val PressScale = 0.97f

    fun fadeSpec(
        durationMs: Int = TabCrossfade,
        easing: Easing = StandardEasing
    ): TweenSpec<Float> = tween(
        durationMillis = durationMs,
        easing = easing
    )

    fun slideOffsetSpec(
        durationMs: Int = Medium,
        easing: Easing = EmphasizedDecelerate
    ): TweenSpec<IntOffset> = tween(
        durationMillis = durationMs,
        easing = easing
    )
}
