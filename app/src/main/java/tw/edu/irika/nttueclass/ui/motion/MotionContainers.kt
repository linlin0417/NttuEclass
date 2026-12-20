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

private val NoSizeAnimationTransform = SizeTransform(clip = false) { _, _ -> snap() }

private val ReducedFadeIn = fadeIn(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))
private val ReducedFadeOut = fadeOut(animationSpec = MotionTokens.fadeSpec(MotionTokens.ReducedFade))

private val StateFadeIn = fadeIn(animationSpec = MotionTokens.fadeSpec(MotionTokens.TabCrossfade))
private val StateFadeOut = fadeOut(animationSpec = MotionTokens.fadeSpec(MotionTokens.TabCrossfade))

private val TabSlideInSpec = MotionTokens.slideOffsetSpec(
    durationMs = MotionTokens.TabCrossfade,
    easing = MotionTokens.EmphasizedDecelerate
)
private val TabFadeInSpec = MotionTokens.fadeSpec(
    durationMs = MotionTokens.TabCrossfade,
    easing = MotionTokens.EmphasizedDecelerate
)
private val TabSlideOutSpec = MotionTokens.slideOffsetSpec(
    durationMs = MotionTokens.Fast,
    easing = MotionTokens.EmphasizedAccelerate
)
private val TabFadeOutSpec = MotionTokens.fadeSpec(
    durationMs = MotionTokens.Fast,
    easing = MotionTokens.EmphasizedAccelerate
)

private val TabForwardEnter = slideInHorizontally(
    animationSpec = TabSlideInSpec,
    initialOffsetX = { fullWidth -> (fullWidth * MotionTokens.DrillInSlideFraction).roundToInt() }
) + fadeIn(animationSpec = TabFadeInSpec)

private val TabForwardExit = slideOutHorizontally(
    animationSpec = TabSlideOutSpec,
    targetOffsetX = { fullWidth -> -(fullWidth * MotionTokens.DrillInParallaxFraction).roundToInt() }
) + fadeOut(animationSpec = TabFadeOutSpec)

private val TabBackwardEnter = slideInHorizontally(
    animationSpec = TabSlideInSpec,
    initialOffsetX = { fullWidth -> -(fullWidth * MotionTokens.DrillInSlideFraction).roundToInt() }
) + fadeIn(animationSpec = TabFadeInSpec)

private val TabBackwardExit = slideOutHorizontally(
    animationSpec = TabSlideOutSpec,
    targetOffsetX = { fullWidth -> (fullWidth * MotionTokens.DrillInParallaxFraction).roundToInt() }
) + fadeOut(animationSpec = TabFadeOutSpec)

private val ExpandEnterTransition = expandVertically(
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

private val ExpandExitTransition = shrinkVertically(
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

    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            val enter = if (reducedMotion) ReducedFadeIn else StateFadeIn
            val exit = if (reducedMotion) ReducedFadeOut else StateFadeOut
            (enter togetherWith exit).using(NoSizeAnimationTransform)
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
                (ReducedFadeIn togetherWith ReducedFadeOut).using(NoSizeAnimationTransform)
            } else if (targetState > initialState) {
                (TabForwardEnter togetherWith TabForwardExit).using(NoSizeAnimationTransform)
            } else {
                (TabBackwardEnter togetherWith TabBackwardExit).using(NoSizeAnimationTransform)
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
        enter = if (reducedMotion) ReducedFadeIn else ExpandEnterTransition,
        exit = if (reducedMotion) ReducedFadeOut else ExpandExitTransition,
        content = content
    )
}
