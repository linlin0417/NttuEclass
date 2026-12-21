package tw.edu.irika.nttueclass.ui.motion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Material 3 [LinearProgressIndicator] with smooth progress interpolation.
 * Updates instantaneously when [LocalReducedMotion] is enabled.
 */
@Composable
fun SmoothLinearProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val coerced = progress.coerceIn(0f, 1f)
    val reducedMotion = LocalReducedMotion.current
    val animatedProgress by animateFloatAsState(
        targetValue = coerced,
        animationSpec = if (reducedMotion) {
            snap()
        } else {
            tween(
                durationMillis = MotionTokens.Medium,
                easing = MotionTokens.StandardEasing
            )
        },
        label = "smoothLinearProgress"
    )

    LinearProgressIndicator(
        progress = { if (reducedMotion) coerced else animatedProgress },
        modifier = modifier
    )
}

/**
 * Reusable shimmer placeholder rectangle obeying [LocalReducedMotion].
 */
@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    Box(modifier = modifier.shimmerLoading(cornerRadius = cornerRadius))
}

/**
 * Skeleton placeholder matching the Dashboard layout (greeting card, next class card,
 * quick summary cards, and latest notices).
 */
@Composable
fun DashboardSkeleton(modifier: Modifier = Modifier) {
    ProvideShimmerPhase {
        Column(
            modifier = modifier
                .fillMaxSize()
                .clearAndSetSemantics { contentDescription = "載入中" }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Greeting card
            SkeletonCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.55f).height(22.dp))
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.75f).height(14.dp))
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    SkeletonBox(
                        modifier = Modifier.size(44.dp),
                        cornerRadius = 22.dp
                    )
                }
            }

            // Next class card
            SkeletonCard {
                SkeletonBox(modifier = Modifier.width(84.dp).height(20.dp), cornerRadius = 10.dp)
                Spacer(modifier = Modifier.height(10.dp))
                SkeletonBox(modifier = Modifier.fillMaxWidth(0.72f).height(20.dp))
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SkeletonBox(modifier = Modifier.width(96.dp).height(14.dp))
                    SkeletonBox(modifier = Modifier.width(72.dp).height(14.dp))
                }
            }

            // Quick cards row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(2) {
                    SkeletonCard(modifier = Modifier.weight(1f)) {
                        SkeletonBox(modifier = Modifier.size(32.dp), cornerRadius = 10.dp)
                        Spacer(modifier = Modifier.height(12.dp))
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.5f).height(20.dp))
                        Spacer(modifier = Modifier.height(6.dp))
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.78f).height(12.dp))
                    }
                }
            }

            // Latest notices section
            SkeletonBox(modifier = Modifier.width(104.dp).height(18.dp))
            SkeletonCard {
                repeat(3) { index ->
                    if (index > 0) Spacer(modifier = Modifier.height(14.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.85f).height(15.dp))
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.45f).height(12.dp))
                    }
                }
            }
        }
    }
}

/**
 * Skeleton placeholder matching the default Timetable DayTimelineView layout
 * (controls bar and period rows) with minimal LayoutNodes and shader instances.
 */
@Composable
fun TimetableSkeleton(modifier: Modifier = Modifier) {
    ProvideShimmerPhase {
        Column(
            modifier = modifier
                .fillMaxSize()
                .clearAndSetSemantics { contentDescription = "載入中" }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Controls bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBox(modifier = Modifier.width(136.dp).height(34.dp), cornerRadius = 17.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBox(modifier = Modifier.size(34.dp), cornerRadius = 17.dp)
                    SkeletonBox(modifier = Modifier.size(34.dp), cornerRadius = 17.dp)
                }
            }

            // Period rows matching DayTimelineView (left time slot + single full-width card)
            repeat(7) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(76.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SkeletonBox(
                        modifier = Modifier.width(68.dp).height(48.dp),
                        cornerRadius = 8.dp
                    )
                    SkeletonBox(
                        modifier = Modifier.weight(1f).height(76.dp),
                        cornerRadius = 10.dp
                    )
                }
            }
        }
    }
}

/**
 * Skeleton placeholder matching the Course list cards.
 */
@Composable
fun CourseListSkeleton(modifier: Modifier = Modifier) {
    ProvideShimmerPhase {
        Column(
            modifier = modifier
                .fillMaxSize()
                .clearAndSetSemantics { contentDescription = "載入中" }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(5) {
                SkeletonCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SkeletonBox(modifier = Modifier.width(72.dp).height(18.dp), cornerRadius = 9.dp)
                        SkeletonBox(modifier = Modifier.width(52.dp).height(14.dp))
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    SkeletonBox(modifier = Modifier.fillMaxWidth(0.7f).height(18.dp))
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SkeletonBox(modifier = Modifier.width(88.dp).height(13.dp))
                        SkeletonBox(modifier = Modifier.width(104.dp).height(13.dp))
                    }
                }
            }
        }
    }
}

/**
 * Skeleton placeholder matching the Task filter chips and task cards.
 */
@Composable
fun TaskListSkeleton(modifier: Modifier = Modifier) {
    ProvideShimmerPhase {
        Column(
            modifier = modifier
                .fillMaxSize()
                .clearAndSetSemantics { contentDescription = "載入中" }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Filter chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SkeletonBox(modifier = Modifier.width(64.dp).height(32.dp), cornerRadius = 16.dp)
                SkeletonBox(modifier = Modifier.width(80.dp).height(32.dp), cornerRadius = 16.dp)
                SkeletonBox(modifier = Modifier.width(72.dp).height(32.dp), cornerRadius = 16.dp)
                SkeletonBox(modifier = Modifier.width(68.dp).height(32.dp), cornerRadius = 16.dp)
            }

            // Task cards
            repeat(5) {
                SkeletonCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SkeletonBox(modifier = Modifier.size(20.dp), cornerRadius = 6.dp)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SkeletonBox(modifier = Modifier.fillMaxWidth(0.78f).height(16.dp))
                            SkeletonBox(modifier = Modifier.fillMaxWidth(0.52f).height(12.dp))
                        }
                        SkeletonBox(modifier = Modifier.width(56.dp).height(22.dp), cornerRadius = 11.dp)
                    }
                }
            }
        }
    }
}

private val SKELETON_CARD_SHAPE = RoundedCornerShape(16.dp)

@Composable
private fun SkeletonCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SKELETON_CARD_SHAPE,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}
