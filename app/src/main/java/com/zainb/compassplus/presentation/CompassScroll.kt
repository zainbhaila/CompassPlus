package com.zainb.compassplus.presentation

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnLayoutInfo
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.RotarySnapLayoutInfoProvider
import kotlin.math.abs

private const val DIAL_ITEM_INDEX = 0
private const val ACTIONS_CENTER_ITEM_INDEX = 2
private const val FIRST_CARD_ITEM_INDEX = 4
private const val POSITIONAL_SNAP_FRACTION = 0.25f
private const val LARGE_ITEM_PADDING_FRACTION = 0.23f

/**
 * Returns the item indices in [CompassScreen]'s list that act as snap stops:
 * - `0`: the full-screen compass dial
 * - `2`: the middle button (`Calibrate`), centering `[Bearing lock, Calibrate, Settings]` as one section
 * - `4+`: each sensor/location item below the three action buttons
 */
internal fun compassSnapItemIndices(totalItems: Int): List<Int> = when {
    totalItems <= 0 -> emptyList()
    totalItems == 1 -> listOf(DIAL_ITEM_INDEX)
    totalItems <= FIRST_CARD_ITEM_INDEX -> listOf(
        DIAL_ITEM_INDEX,
        minOf(ACTIONS_CENTER_ITEM_INDEX, totalItems - 1),
    )
    else -> buildList(totalItems - 2) {
        add(DIAL_ITEM_INDEX)
        add(ACTIONS_CENTER_ITEM_INDEX)
        for (index in FIRST_CARD_ITEM_INDEX until totalItems) {
            add(index)
        }
    }
}

internal fun selectCompassSnapTarget(
    snapItemIndices: List<Int>,
    distancesPx: List<Float>,
    initialVelocityPx: Float,
    velocityThresholdPx: Float,
    lastScrolledForward: Boolean,
    lastScrolledBackward: Boolean,
): Int {
    if (snapItemIndices.isEmpty()) return 0
    if (snapItemIndices.size == 1) return snapItemIndices[0]

    val lowerSection = distancesPx.indexOfLast { it <= 0.5f }.coerceAtLeast(0)
    val upperSection = distancesPx.indexOfFirst { it >= -0.5f }.let {
        if (it == -1) distancesPx.lastIndex else it
    }

    if (lowerSection >= upperSection) {
        return snapItemIndices[lowerSection]
    }

    if (initialVelocityPx >= velocityThresholdPx) {
        return snapItemIndices[upperSection]
    }
    if (initialVelocityPx <= -velocityThresholdPx) {
        return snapItemIndices[lowerSection]
    }

    val lowerDist = distancesPx[lowerSection]
    val upperDist = distancesPx[upperSection]
    val span = upperDist - lowerDist
    if (span <= 1f) return snapItemIndices[lowerSection]

    return when {
        lastScrolledForward ->
            if (-lowerDist >= span * POSITIONAL_SNAP_FRACTION) {
                snapItemIndices[upperSection]
            } else {
                snapItemIndices[lowerSection]
            }
        lastScrolledBackward ->
            if (upperDist >= span * POSITIONAL_SNAP_FRACTION) {
                snapItemIndices[lowerSection]
            } else {
                snapItemIndices[upperSection]
            }
        else ->
            if (abs(lowerDist) <= abs(upperDist)) {
                snapItemIndices[lowerSection]
            } else {
                snapItemIndices[upperSection]
            }
    }
}

@Composable
internal fun rememberCompassSnapFlingBehavior(
    state: TransformingLazyColumnState,
): FlingBehavior {
    val density = LocalDensity.current
    val defaultActionHeightPx = with(density) { 52.dp.toPx() }
    val defaultSpacingPx = with(density) { 6.dp.toPx() }
    val velocityThresholdPx = with(density) { 260.dp.toPx() }
    val maxSnapVelocityPx = with(density) { 1800.dp.toPx() }
    return remember(
        state,
        defaultActionHeightPx,
        defaultSpacingPx,
        velocityThresholdPx,
        maxSnapVelocityPx,
    ) {
        CompassSectionSnapFlingBehavior(
            state = state,
            defaultActionHeightPx = defaultActionHeightPx,
            defaultSpacingPx = defaultSpacingPx,
            velocityThresholdPx = velocityThresholdPx,
            maxSnapVelocityPx = maxSnapVelocityPx,
        )
    }
}

@Composable
internal fun rememberCompassRotarySnapBehavior(
    state: TransformingLazyColumnState,
): RotaryScrollableBehavior {
    val density = LocalDensity.current
    val defaultActionHeightPx = with(density) { 52.dp.toPx() }
    val defaultSpacingPx = with(density) { 6.dp.toPx() }
    val provider = remember(state, defaultActionHeightPx, defaultSpacingPx) {
        CompassSectionRotarySnapLayoutInfoProvider(
            state = state,
            defaultActionHeightPx = defaultActionHeightPx,
            defaultSpacingPx = defaultSpacingPx,
        )
    }
    return RotaryScrollableDefaults.snapBehavior(
        scrollableState = state,
        layoutInfoProvider = provider,
        snapSensitivity = RotaryScrollableDefaults.LowSnapSensitivity,
    )
}

private class CompassSectionSnapFlingBehavior(
    private val state: TransformingLazyColumnState,
    private val defaultActionHeightPx: Float,
    private val defaultSpacingPx: Float,
    private val velocityThresholdPx: Float,
    private val maxSnapVelocityPx: Float,
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (initialVelocity.isNaN()) return 0f
        if (
            (initialVelocity < 0f && !state.canScrollBackward) ||
            (initialVelocity > 0f && !state.canScrollForward)
        ) {
            return initialVelocity
        }

        val metrics = state.compassSnapMetrics(defaultActionHeightPx, defaultSpacingPx)
        val snapItems = metrics.snapItemIndices
        if (snapItems.isEmpty()) return 0f

        val targetItemIndex = selectCompassSnapTarget(
            snapItemIndices = snapItems,
            distancesPx = metrics.sectionDistances,
            initialVelocityPx = initialVelocity,
            velocityThresholdPx = velocityThresholdPx,
            lastScrolledForward = state.lastScrolledForward,
            lastScrolledBackward = state.lastScrolledBackward,
        )

        val initialDistance = metrics.sectionDistance(snapItems.indexOf(targetItemIndex))
        if (abs(initialDistance) <= 0.5f) return 0f

        val alignedVelocity = if (initialDistance * initialVelocity > 0f) {
            initialVelocity.coerceIn(-maxSnapVelocityPx, maxSnapVelocityPx)
        } else {
            0f
        }

        val anim = AnimationState(initialValue = 0f, initialVelocity = alignedVelocity)
        var prevValue = 0f
        anim.animateTo(
            targetValue = initialDistance,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
                visibilityThreshold = 0.5f,
            ),
        ) {
            val clamped = if (initialDistance > 0f) {
                value.coerceIn(prevValue, initialDistance)
            } else {
                value.coerceIn(initialDistance, prevValue)
            }
            val delta = clamped - prevValue
            if (delta != 0f) {
                val consumed = scrollBy(delta)
                prevValue = clamped
                if (abs(delta - consumed) > 0.5f) {
                    cancelAnimation()
                }
            }
        }

        // Settle any tiny residual once off-screen items have entered the measured layout. This
        // needs a fresh snapshot, since the animation above changed the layout it was based on.
        val residual = state.compassSnapMetrics(defaultActionHeightPx, defaultSpacingPx)
            .clampedDistanceToItemCenter(targetItemIndex)
        if (
            abs(residual) > 1f &&
            ((residual > 0f && state.canScrollForward) || (residual < 0f && state.canScrollBackward))
        ) {
            var settled = 0f
            AnimationState(0f).animateTo(
                targetValue = residual,
                animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
            ) {
                val delta = value - settled
                settled = value
                val consumed = scrollBy(delta)
                if (abs(delta - consumed) > 0.5f) {
                    cancelAnimation()
                }
            }
        }

        return 0f
    }
}

private class CompassSectionRotarySnapLayoutInfoProvider(
    private val state: TransformingLazyColumnState,
    private val defaultActionHeightPx: Float,
    private val defaultSpacingPx: Float,
) : RotarySnapLayoutInfoProvider {
    // Each property takes a single layout snapshot, so one rotary event measures one consistent
    // layout instead of re-reading `layoutInfo` for every section.
    private fun metrics(): CompassSnapMetrics =
        state.compassSnapMetrics(defaultActionHeightPx, defaultSpacingPx)

    override val totalItemCount: Int
        get() = compassSnapItemIndices(state.layoutInfo.totalItemsCount).size

    override val currentItemIndex: Int
        get() = metrics().currentSection

    override val currentItemOffset: Float
        get() {
            val metrics = metrics()
            if (metrics.snapItemIndices.isEmpty()) return 0f
            // RotarySnapHandler scrolls by `-currentItemOffset` to center the current section.
            return -metrics.sectionDistance(metrics.currentSection)
        }

    override val averageItemSize: Float
        get() {
            val metrics = metrics()
            val forward = when {
                state.lastScrolledForward -> true
                state.lastScrolledBackward -> false
                else -> null
            }
            return metrics.sectionStride(metrics.currentSection, forward)
        }
}

/**
 * An immutable view of one [TransformingLazyColumnState] layout pass, used to measure how far each
 * snap section sits from the viewport centre. Distances are computed once per instance and reused,
 * so a single scroll or rotary event walks the visible items only once.
 */
private class CompassSnapMetrics(
    private val layoutInfo: TransformingLazyColumnLayoutInfo,
    private val anchorIndex: Int,
    private val anchorScrollOffset: Int,
    private val canScrollForward: Boolean,
    private val canScrollBackward: Boolean,
    private val defaultActionHeightPx: Float,
    private val defaultSpacingPx: Float,
) {
    val snapItemIndices: List<Int> = compassSnapItemIndices(layoutInfo.totalItemsCount)

    private val viewportHeight: Float = layoutInfo.viewportSize.height.toFloat()

    /** Mean measured height of the on-screen items below the dial, for items not yet measured. */
    private val fallbackItemHeight: Float = run {
        var sum = 0
        var count = 0
        layoutInfo.visibleItems.forEach { item ->
            if (item.index > DIAL_ITEM_INDEX) {
                sum += item.measuredHeight
                count++
            }
        }
        if (count == 0) defaultActionHeightPx else sum.toFloat() / count
    }

    /** Signed scroll distance to centre each entry of [snapItemIndices]. */
    val sectionDistances: List<Float> by
        lazy(LazyThreadSafetyMode.NONE) {
            snapItemIndices.map { clampedDistanceToItemCenter(it) }
        }

    /** Index into [snapItemIndices] of the section nearest the viewport centre. */
    val currentSection: Int by
        lazy(LazyThreadSafetyMode.NONE) {
            var bestSection = 0
            var bestAbsDistance = Float.MAX_VALUE
            sectionDistances.forEachIndexed { sectionIndex, distance ->
                val absDistance = abs(distance)
                if (absDistance < bestAbsDistance) {
                    bestAbsDistance = absDistance
                    bestSection = sectionIndex
                }
            }
            bestSection
        }

    fun sectionDistance(section: Int): Float = sectionDistances.getOrElse(section) { 0f }

    /**
     * Distance between the centre of [section] and the neighbour it is moving towards.
     *
     * `RotarySnapHandler` multiplies this by the number of sections it wants to cross, so a stride
     * taken from the wrong neighbour badly misses: the dial sits half a viewport from the buttons,
     * while the cards below are only one card apart. [sectionDistances] already holds the exact
     * gap between every pair of section centres, so measure the stride rather than estimate it.
     *
     * When the direction is not yet known, prefer the nearer neighbour. Stopping short is corrected
     * on the following frame, whereas overshooting carries the list past the target and back.
     */
    fun sectionStride(section: Int, forward: Boolean?): Float {
        val distances = sectionDistances
        if (section !in distances.indices) return fallbackStride
        val forwardStride = (section + 1)
            .takeIf { it <= distances.lastIndex }
            ?.let { distances[it] - distances[section] }
        val backwardStride = (section - 1)
            .takeIf { it >= 0 }
            ?.let { distances[section] - distances[it] }
        val stride = when (forward) {
            true -> forwardStride ?: backwardStride
            false -> backwardStride ?: forwardStride
            null -> listOfNotNull(forwardStride, backwardStride).minOrNull()
        }
        return stride?.takeIf { it > 1f } ?: fallbackStride
    }

    /** Used only before anything has been measured, or at a list too short to have neighbours. */
    private val fallbackStride: Float
        get() = if (viewportHeight <= 0f) {
            defaultActionHeightPx * 3f
        } else {
            fallbackItemHeight + defaultSpacingPx
        }

    /** Scroll distance that centres [targetItemIndex], clamped so it cannot overrun the ends. */
    fun clampedDistanceToItemCenter(targetItemIndex: Int): Float {
        val rawDistance = estimateDistanceToItemCenter(targetItemIndex)
        if (rawDistance > 0f) {
            if (!canScrollForward) return 0f
            val lastVisible = layoutInfo.visibleItems.lastOrNull()
            if (lastVisible != null && lastVisible.index == layoutInfo.totalItemsCount - 1) {
                val minBottomPadding = viewportHeight * LARGE_ITEM_PADDING_FRACTION
                val maxRemainingForward =
                    (
                        lastVisible.offset + lastVisible.transformedHeight -
                            (viewportHeight - minBottomPadding)
                        ).coerceAtLeast(0f)
                return rawDistance.coerceAtMost(maxRemainingForward)
            }
        } else if (rawDistance < 0f && !canScrollBackward) {
            return 0f
        }
        return rawDistance
    }

    private fun measuredHeight(index: Int): Int? {
        layoutInfo.visibleItems.forEach { if (it.index == index) return it.measuredHeight }
        return null
    }

    private fun itemHeight(index: Int): Float {
        measuredHeight(index)?.let { return it.toFloat() }
        return if (index == DIAL_ITEM_INDEX && viewportHeight > 0f) {
            viewportHeight
        } else {
            fallbackItemHeight
        }
    }

    private fun estimateDistanceToItemCenter(targetItemIndex: Int): Float {
        val baseDistance = -anchorScrollOffset.toFloat()
        if (targetItemIndex == anchorIndex) return baseDistance

        var stepSum = 0f
        return if (targetItemIndex > anchorIndex) {
            for (i in anchorIndex until targetItemIndex) {
                stepSum += itemHeight(i) * 0.5f + defaultSpacingPx + itemHeight(i + 1) * 0.5f
            }
            baseDistance + stepSum
        } else {
            for (i in anchorIndex downTo targetItemIndex + 1) {
                stepSum += itemHeight(i) * 0.5f + defaultSpacingPx + itemHeight(i - 1) * 0.5f
            }
            baseDistance - stepSum
        }
    }
}

private fun TransformingLazyColumnState.compassSnapMetrics(
    defaultActionHeightPx: Float,
    defaultSpacingPx: Float,
): CompassSnapMetrics = CompassSnapMetrics(
    layoutInfo = layoutInfo,
    anchorIndex = anchorItemIndex,
    anchorScrollOffset = anchorItemScrollOffset,
    canScrollForward = canScrollForward,
    canScrollBackward = canScrollBackward,
    defaultActionHeightPx = defaultActionHeightPx,
    defaultSpacingPx = defaultSpacingPx,
)
