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

        val layoutInfo = state.layoutInfo
        val snapItems = compassSnapItemIndices(layoutInfo.totalItemsCount)
        if (snapItems.isEmpty()) return 0f

        val distances = snapItems.map { itemIndex ->
            clampedDistanceToItemCenter(
                state = state,
                targetItemIndex = itemIndex,
                defaultActionHeightPx = defaultActionHeightPx,
                defaultSpacingPx = defaultSpacingPx,
            )
        }
        val targetItemIndex = selectCompassSnapTarget(
            snapItemIndices = snapItems,
            distancesPx = distances,
            initialVelocityPx = initialVelocity,
            velocityThresholdPx = velocityThresholdPx,
            lastScrolledForward = state.lastScrolledForward,
            lastScrolledBackward = state.lastScrolledBackward,
        )

        val initialDistance = clampedDistanceToItemCenter(
            state = state,
            targetItemIndex = targetItemIndex,
            defaultActionHeightPx = defaultActionHeightPx,
            defaultSpacingPx = defaultSpacingPx,
        )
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

        // Settle any tiny residual once off-screen items have entered the measured layout.
        val residual = clampedDistanceToItemCenter(
            state = state,
            targetItemIndex = targetItemIndex,
            defaultActionHeightPx = defaultActionHeightPx,
            defaultSpacingPx = defaultSpacingPx,
        )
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
    private fun snapItems(): List<Int> = compassSnapItemIndices(state.layoutInfo.totalItemsCount)

    override val totalItemCount: Int
        get() = snapItems().size

    override val currentItemIndex: Int
        get() {
            val items = snapItems()
            if (items.isEmpty()) return 0
            var bestSection = 0
            var bestAbsDistance = Float.MAX_VALUE
            items.forEachIndexed { sectionIndex, itemIndex ->
                val dist = abs(
                    clampedDistanceToItemCenter(
                        state = state,
                        targetItemIndex = itemIndex,
                        defaultActionHeightPx = defaultActionHeightPx,
                        defaultSpacingPx = defaultSpacingPx,
                    ),
                )
                if (dist < bestAbsDistance) {
                    bestAbsDistance = dist
                    bestSection = sectionIndex
                }
            }
            return bestSection
        }

    override val currentItemOffset: Float
        get() {
            val items = snapItems()
            if (items.isEmpty()) return 0f
            val section = currentItemIndex.coerceIn(0, items.lastIndex)
            val distance = clampedDistanceToItemCenter(
                state = state,
                targetItemIndex = items[section],
                defaultActionHeightPx = defaultActionHeightPx,
                defaultSpacingPx = defaultSpacingPx,
            )
            // RotarySnapHandler scrolls by `-currentItemOffset` to center the current section.
            return -distance
        }

    override val averageItemSize: Float
        get() {
            val info = state.layoutInfo
            val viewportHeight = info.viewportSize.height.toFloat()
            if (viewportHeight <= 0f) return defaultActionHeightPx * 3f
            val section = currentItemIndex
            return if (section <= 1) {
                // Distance between the full-screen dial and the 3-button actions section.
                viewportHeight * 0.5f + defaultActionHeightPx * 1.5f + defaultSpacingPx * 2f
            } else {
                estimateNonFaceItemHeight(info, defaultActionHeightPx) + defaultSpacingPx
            }
        }
}

private fun clampedDistanceToItemCenter(
    state: TransformingLazyColumnState,
    targetItemIndex: Int,
    defaultActionHeightPx: Float,
    defaultSpacingPx: Float,
): Float {
    val rawDistance = estimateDistanceToItemCenter(
        layoutInfo = state.layoutInfo,
        anchorIndex = state.anchorItemIndex,
        anchorScrollOffset = state.anchorItemScrollOffset,
        targetItemIndex = targetItemIndex,
        defaultActionHeightPx = defaultActionHeightPx,
        defaultSpacingPx = defaultSpacingPx,
    )
    if (rawDistance > 0f) {
        if (!state.canScrollForward) return 0f
        val info = state.layoutInfo
        val lastVisible = info.visibleItems.lastOrNull()
        if (lastVisible != null && lastVisible.index == info.totalItemsCount - 1) {
            val viewportHeight = info.viewportSize.height.toFloat()
            val minBottomPadding = viewportHeight * LARGE_ITEM_PADDING_FRACTION
            val maxRemainingForward =
                (lastVisible.offset + lastVisible.transformedHeight - (viewportHeight - minBottomPadding))
                    .coerceAtLeast(0f)
            return rawDistance.coerceAtMost(maxRemainingForward)
        }
    } else if (rawDistance < 0f && !state.canScrollBackward) {
        return 0f
    }
    return rawDistance
}

private fun estimateDistanceToItemCenter(
    layoutInfo: TransformingLazyColumnLayoutInfo,
    anchorIndex: Int,
    anchorScrollOffset: Int,
    targetItemIndex: Int,
    defaultActionHeightPx: Float,
    defaultSpacingPx: Float,
): Float {
    val baseDistance = -anchorScrollOffset.toFloat()
    if (targetItemIndex == anchorIndex) return baseDistance

    val visibleByIndex = layoutInfo.visibleItems.associateBy { it.index }
    val viewportHeight = layoutInfo.viewportSize.height.toFloat()
    val fallbackItemHeight = estimateNonFaceItemHeight(layoutInfo, defaultActionHeightPx)

    fun itemHeight(index: Int): Float {
        visibleByIndex[index]?.let { return it.measuredHeight.toFloat() }
        return if (index == DIAL_ITEM_INDEX && viewportHeight > 0f) {
            viewportHeight
        } else {
            fallbackItemHeight
        }
    }

    var stepSum = 0f
    if (targetItemIndex > anchorIndex) {
        for (i in anchorIndex until targetItemIndex) {
            stepSum += itemHeight(i) * 0.5f + defaultSpacingPx + itemHeight(i + 1) * 0.5f
        }
        return baseDistance + stepSum
    } else {
        for (i in anchorIndex downTo targetItemIndex + 1) {
            stepSum += itemHeight(i) * 0.5f + defaultSpacingPx + itemHeight(i - 1) * 0.5f
        }
        return baseDistance - stepSum
    }
}

private fun estimateNonFaceItemHeight(
    layoutInfo: TransformingLazyColumnLayoutInfo,
    defaultActionHeightPx: Float,
): Float {
    val nonFaceVisible = layoutInfo.visibleItems.filter { it.index > DIAL_ITEM_INDEX }
    if (nonFaceVisible.isEmpty()) return defaultActionHeightPx
    return nonFaceVisible.sumOf { it.measuredHeight }.toFloat() / nonFaceVisible.size
}
