package tw.edu.irika.nttueclass.ui.motion

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import kotlin.math.roundToInt

/**
 * Navigation Compose transition presets adhering to Material 3 motion guidelines.
 *
 * - Top-level tab switches use a crisp 180ms crossfade.
 * - Drill-in routes use subtle horizontal slides (8% enter, -4% parallax exit).
 * - Modal routes rise subtly from below (6% vertical offset).
 * - Pass/barcode routes render immediately with zero delay for fast gate scanning.
 */
object NavTransitions {

    fun topLevelEnter(reducedMotion: Boolean = false): EnterTransition =
        fadeIn(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = if (reducedMotion) MotionTokens.ReducedFade else MotionTokens.TabCrossfade
            )
        )

    fun topLevelExit(reducedMotion: Boolean = false): ExitTransition =
        fadeOut(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = if (reducedMotion) MotionTokens.ReducedFade else MotionTokens.TabCrossfade
            )
        )

    fun drillInEnter(reducedMotion: Boolean = false): EnterTransition {
        if (reducedMotion) {
            return fadeIn(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))
        }
        return slideInHorizontally(
            animationSpec = MotionTokens.slideOffsetSpec(
                durationMs = MotionTokens.Medium,
                easing = MotionTokens.EmphasizedDecelerate
            ),
            initialOffsetX = { fullWidth -> (fullWidth * MotionTokens.DrillInSlideFraction).roundToInt() }
        ) + fadeIn(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = MotionTokens.Medium,
                easing = MotionTokens.EmphasizedDecelerate
            )
        )
    }

    fun drillInExit(reducedMotion: Boolean = false): ExitTransition {
        if (reducedMotion) {
            return fadeOut(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))
        }
        return slideOutHorizontally(
            animationSpec = MotionTokens.slideOffsetSpec(
                durationMs = MotionTokens.DrillInExit,
                easing = MotionTokens.StandardEasing
            ),
            targetOffsetX = { fullWidth -> -(fullWidth * MotionTokens.DrillInParallaxFraction).roundToInt() }
        ) + fadeOut(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = MotionTokens.DrillInExit,
                easing = MotionTokens.StandardEasing
            )
        )
    }

    fun drillInPopEnter(reducedMotion: Boolean = false): EnterTransition {
        if (reducedMotion) {
            return fadeIn(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))
        }
        return slideInHorizontally(
            animationSpec = MotionTokens.slideOffsetSpec(
                durationMs = MotionTokens.DrillInPopEnter,
                easing = MotionTokens.EmphasizedDecelerate
            ),
            initialOffsetX = { fullWidth -> -(fullWidth * MotionTokens.DrillInParallaxFraction).roundToInt() }
        ) + fadeIn(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = MotionTokens.DrillInPopEnter,
                easing = MotionTokens.EmphasizedDecelerate
            )
        )
    }

    fun drillInPopExit(reducedMotion: Boolean = false): ExitTransition {
        if (reducedMotion) {
            return fadeOut(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))
        }
        return slideOutHorizontally(
            animationSpec = MotionTokens.slideOffsetSpec(
                durationMs = MotionTokens.DrillInPopExit,
                easing = MotionTokens.EmphasizedAccelerate
            ),
            targetOffsetX = { fullWidth -> (fullWidth * MotionTokens.DrillInSlideFraction).roundToInt() }
        ) + fadeOut(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = MotionTokens.DrillInPopExit,
                easing = MotionTokens.EmphasizedAccelerate
            )
        )
    }

    fun modalUpEnter(reducedMotion: Boolean = false): EnterTransition {
        if (reducedMotion) return EnterTransition.None
        return slideInVertically(
            animationSpec = MotionTokens.slideOffsetSpec(
                durationMs = MotionTokens.ModalEnter,
                easing = MotionTokens.EmphasizedDecelerate
            ),
            initialOffsetY = { fullHeight -> (fullHeight * MotionTokens.ModalSlideFraction).roundToInt() }
        ) + fadeIn(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = MotionTokens.ModalEnter,
                easing = MotionTokens.EmphasizedDecelerate
            )
        )
    }

    fun modalUpExit(reducedMotion: Boolean = false): ExitTransition {
        if (reducedMotion) return ExitTransition.None
        return slideOutVertically(
            animationSpec = MotionTokens.slideOffsetSpec(
                durationMs = MotionTokens.ModalExit,
                easing = MotionTokens.EmphasizedAccelerate
            ),
            targetOffsetY = { fullHeight -> (fullHeight * MotionTokens.ModalSlideFraction).roundToInt() }
        ) + fadeOut(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = MotionTokens.ModalExit,
                easing = MotionTokens.EmphasizedAccelerate
            )
        )
    }

    /** Zero-delay enter transition so barcode/pass content is immediately scannable. */
    fun passEnter(): EnterTransition = EnterTransition.None

    fun passExit(reducedMotion: Boolean = false): ExitTransition {
        if (reducedMotion) return ExitTransition.None
        return fadeOut(
            animationSpec = MotionTokens.fadeSpec(
                durationMs = MotionTokens.Fast,
                easing = MotionTokens.EmphasizedAccelerate
            )
        )
    }
}
