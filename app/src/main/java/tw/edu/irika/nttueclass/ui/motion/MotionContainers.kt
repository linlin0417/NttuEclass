package tw.edu.irika.nttueclass.ui.motion

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlin.math.roundToInt

/**
 * Smoothly crossfades between discrete UI states (e.g. Loading / Error / Empty / Success)
 * without animating layout container size.
 */
@Composable
fun <T> MotionStateContent(
    targetState: T,
    modifier: Modifier = Modifier,
    contentKey: (T) -> Any? = { it },
    label: String = "MotionStateContent",
    content: @Composable AnimatedContentScope.(T) -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val durationMs = if (reducedMotion) MotionTokens.ReducedFade else MotionTokens.TabCrossfade

    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(animationSpec = MotionTokens.fadeSpec(durationMs)) togetherWith
                fadeOut(animationSpec = MotionTokens.fadeSpec(durationMs)))
                .using(SizeTransform(clip = false) { _, _ -> snap() })
        },
        contentKey = contentKey,
        label = label,
        content = content
    )
}

/**
 * Directional horizontal slide + fade between indexed tabs.
 * Falls back to a short pure fade when [LocalReducedMotion] is enabled.
 */
@Composable
fun MotionTabContent(
    selectedTab: Int,
    modifier: Modifier = Modifier,
    label: String = "MotionTabContent",
    content: @Composable AnimatedContentScope.(Int) -> Unit
) {
    val reducedMotion = LocalReducedMotion.current

    AnimatedContent(
        targetState = selectedTab,
        modifier = modifier,
        transitionSpec = {
            if (reducedMotion) {
                (fadeIn(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade)) togetherWith
                    fadeOut(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade)))
                    .using(SizeTransform(clip = false) { _, _ -> snap() })
            } else {
                val forward = targetState > initialState
                val enter = slideInHorizontally(
                    animationSpec = MotionTokens.slideOffsetSpec(
                        durationMs = MotionTokens.TabCrossfade,
                        easing = MotionTokens.EmphasizedDecelerate
                    ),
                    initialOffsetX = { fullWidth ->
                        val offset = (fullWidth * MotionTokens.DrillInSlideFraction).roundToInt()
                        if (forward) offset else -offset
                    }
                ) + fadeIn(
                    animationSpec = MotionTokens.fadeSpec(
                        durationMs = MotionTokens.TabCrossfade,
                        easing = MotionTokens.EmphasizedDecelerate
                    )
                )
                val exit = slideOutHorizontally(
                    animationSpec = MotionTokens.slideOffsetSpec(
                        durationMs = MotionTokens.Fast,
                        easing = MotionTokens.EmphasizedAccelerate
                    ),
                    targetOffsetX = { fullWidth ->
                        val offset = (fullWidth * MotionTokens.DrillInParallaxFraction).roundToInt()
                        if (forward) -offset else offset
                    }
                ) + fadeOut(
                    animationSpec = MotionTokens.fadeSpec(
                        durationMs = MotionTokens.Fast,
                        easing = MotionTokens.EmphasizedAccelerate
                    )
                )
                (enter togetherWith exit)
                    .using(SizeTransform(clip = false) { _, _ -> snap() })
            }
        },
        label = label,
        content = content
    )
}

/**
 * Expand/collapse visibility container with Material 3 easing.
 * Falls back to a short pure fade when [LocalReducedMotion] is enabled.
 */
@Composable
fun MotionExpandable(
    visible: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable AnimatedVisibilityScope.() -> Unit
) {
    val reducedMotion = LocalReducedMotion.current

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reducedMotion) {
            fadeIn(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))
        } else {
            expandVertically(
                animationSpec = tween(
                    durationMillis = MotionTokens.Medium,
                    easing = MotionTokens.EmphasizedDecelerate
                )
            ) + fadeIn(
                animationSpec = MotionTokens.fadeSpec(
                    durationMs = MotionTokens.Fast,
                    easing = MotionTokens.EmphasizedDecelerate
                )
            )
        },
        exit = if (reducedMotion) {
            fadeOut(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))
        } else {
            shrinkVertically(
                animationSpec = tween(
                    durationMillis = MotionTokens.Fast,
                    easing = MotionTokens.EmphasizedAccelerate
                )
            ) + fadeOut(
                animationSpec = MotionTokens.fadeSpec(
                    durationMs = MotionTokens.Fast,
                    easing = MotionTokens.EmphasizedAccelerate
                )
            )
        },
        content = content
    )
}
