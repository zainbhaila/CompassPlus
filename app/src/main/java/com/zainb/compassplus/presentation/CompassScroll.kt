package com.zainb.compassplus.presentation

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnLayoutInfo
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val DIAL_ITEM_INDEX = 0
private const val ACTIONS_CENTER_ITEM_INDEX = 2
private const val FIRST_CARD_ITEM_INDEX = 4
private const val POSITIONAL_SNAP_FRACTION = 0.25f
private const val LARGE_ITEM_PADDING_FRACTION = 0.23f

/**
 * Crown travel needed to step one section, as a fraction of [CompassSnapMetrics.sectionStride].
 *
 * At `1f` the crown moves roughly as far as the content it advances past, which is the ratio a
 * non-snapping list would give. Lower values make each section cheaper to reach and the list feel
 * quicker; this is the knob to turn if the crown feels too fast or too slow.
 */
private const val ROTARY_STEP_FRACTION = 1f

/** Rotary events further apart than this start a new gesture rather than continuing the last. */
private const val ROTARY_GESTURE_GAP_MS = 120L

/** Caps how far a single rotary event can jump, so a fast flick still animates through sections. */
private const val MAX_SECTIONS_PER_ROTARY_EVENT = 1

/** Duration of the short correction pass that settles any residual after the main animation. */
private const val SNAP_SETTLE_DURATION_MS = 110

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
    val haptics = LocalHapticFeedback.current
    return remember(state, haptics, defaultActionHeightPx, defaultSpacingPx) {
        CompassSectionRotaryBehavior(
            state = state,
            defaultActionHeightPx = defaultActionHeightPx,
            defaultSpacingPx = defaultSpacingPx,
            haptics = haptics,
        )
    }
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

/**
 * Steps the list one snap section per unit of crown travel.
 *
 * This deliberately does not go through [androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults.snapBehavior]
 * and [androidx.wear.compose.foundation.rotary.RotarySnapLayoutInfoProvider]. That contract exposes
 * a single `averageItemSize`, which the library uses for two different things: how far to scroll per
 * item, and how much crown rotation one item costs. Those can share a value only when items are of
 * similar height. Here the dial is a whole viewport tall while the items under it are a fraction of
 * that, so any single value is wrong for one of the two uses - either the dial never quite centres,
 * or leaving it takes several times the crown travel every other section needs.
 *
 * Splitting them is what this class is for: crown cost comes from [CompassSnapMetrics.sectionStride],
 * which is uniform across sections, while the scroll distance is measured per section by
 * [CompassSnapMetrics.clampedDistanceToItemCenter].
 */
private class CompassSectionRotaryBehavior(
    private val state: TransformingLazyColumnState,
    private val defaultActionHeightPx: Float,
    private val defaultSpacingPx: Float,
    private val haptics: HapticFeedback,
) : RotaryScrollableBehavior {
    private var snapJob: Job = CompletableDeferred(Unit)

    /** Crown travel not yet spent on a section step. */
    private var accumulatedDelta = 0f
    private var previousEventTimeMillis = 0L

    /** Section the in-flight animation is heading for, so a fast turn counts steps from there. */
    private var pendingSection = -1

    override suspend fun CoroutineScope.performScroll(
        timestampMillis: Long,
        delta: Float,
        inputDeviceId: Int,
        orientation: Orientation,
    ) {
        // A new gesture spends no leftover travel from the last one. The running animation is
        // deliberately left alone: cancelling it here would abandon the list between two sections
        // with nothing to finish the job, since this event may not reach the step threshold.
        if (timestampMillis - previousEventTimeMillis > ROTARY_GESTURE_GAP_MS) {
            accumulatedDelta = 0f
        }
        previousEventTimeMillis = timestampMillis
        accumulatedDelta += delta

        val metrics = state.compassSnapMetrics(defaultActionHeightPx, defaultSpacingPx)
        val sectionCount = metrics.snapItemIndices.size
        if (sectionCount <= 1) {
            accumulatedDelta = 0f
            return
        }

        val stepDistance = metrics.sectionStride * ROTARY_STEP_FRACTION
        if (stepDistance <= 0f || abs(accumulatedDelta) < stepDistance) return

        val steps = (accumulatedDelta / stepDistance).toInt()
            .coerceIn(-MAX_SECTIONS_PER_ROTARY_EVENT, MAX_SECTIONS_PER_ROTARY_EVENT)
        if (steps == 0) return
        accumulatedDelta -= steps * stepDistance

        // Count from the pending target while an animation is still running, otherwise a fast turn
        // would keep re-measuring from wherever the list happens to be and lose steps.
        val origin = pendingSection.takeIf { snapJob.isActive && it in 0 until sectionCount }
            ?: metrics.currentSection
        val target = (origin + steps).coerceIn(0, sectionCount - 1)
        // Already at the end of the list. The platform behaviour is to stay silent here rather than
        // tick against a wall, so there is nothing to do.
        if (target == origin) return

        pendingSection = target
        haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
        snapJob.cancel()
        snapJob = launch {
            state.animateToSection(target, defaultActionHeightPx, defaultSpacingPx)
        }
    }
}

/**
 * Scrolls so the section at [section] sits in the viewport centre.
 *
 * Two passes, matching [CompassSectionSnapFlingBehavior]: the distance to an item that has not been
 * laid out yet can only be estimated, and scrolling towards it is what makes it measurable, so a
 * short second pass settles whatever the first one left over.
 */
private suspend fun TransformingLazyColumnState.animateToSection(
    section: Int,
    defaultActionHeightPx: Float,
    defaultSpacingPx: Float,
) {
    val itemIndex = compassSnapMetrics(defaultActionHeightPx, defaultSpacingPx)
        .snapItemIndices.getOrNull(section) ?: return

    val distance = compassSnapMetrics(defaultActionHeightPx, defaultSpacingPx)
        .clampedDistanceToItemCenter(itemIndex)
    if (abs(distance) > 1f) {
        animateScrollBy(
            value = distance,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
                visibilityThreshold = 0.5f,
            ),
        )
    }

    val residual = compassSnapMetrics(defaultActionHeightPx, defaultSpacingPx)
        .clampedDistanceToItemCenter(itemIndex)
    if (abs(residual) > 1f) {
        animateScrollBy(
            value = residual,
            animationSpec = tween(
                durationMillis = SNAP_SETTLE_DURATION_MS,
                easing = FastOutSlowInEasing,
            ),
        )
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
     * Crown travel that counts as one section step, the same for every section.
     *
     * Stepping off the dial should cost no more rotation than stepping between two cards, even
     * though the dial is a whole viewport tall, so this is deliberately independent of how far the
     * list actually has to scroll. It tracks the height of the items below the dial, which is the
     * cadence the list mostly scrolls at.
     */
    val sectionStride: Float
        get() = fallbackItemHeight + defaultSpacingPx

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
