package com.zainb.compassplus.presentation

import org.junit.Assert.assertEquals
import org.junit.Test

class CompassScrollTest {
    @Test
    fun snapIndicesGroupThreeActionButtonsIntoSingleSection() {
        // [face(0), bearing(1), calibrate(2), settings(3)] -> only dial (0) and actions center (2)
        assertEquals(listOf(0, 2), compassSnapItemIndices(4))
        // With barometer, altimeter, and coordinates cards below settings -> [0, 2, 4, 5, 6]
        assertEquals(listOf(0, 2, 4, 5, 6), compassSnapItemIndices(7))
    }

    @Test
    fun flingStepsCleanlyBetweenDialActionsSectionAndCards() {
        val snapItems = listOf(0, 2, 4, 5)
        // Scrolled slightly past dial (item 0 at -40px, actions section item 2 at +360px)
        val betweenDialAndActions = listOf(-40f, 360f, 640f, 800f)

        assertEquals(
            2,
            selectCompassSnapTarget(
                snapItemIndices = snapItems,
                distancesPx = betweenDialAndActions,
                initialVelocityPx = 600f,
                velocityThresholdPx = 500f,
                lastScrolledForward = true,
                lastScrolledBackward = false,
            ),
        )

        // Scrolled slightly past actions section toward first card (item 2 at -30px, item 4 at +250px)
        val betweenActionsAndCard = listOf(-430f, -30f, 250f, 410f)
        assertEquals(
            4,
            selectCompassSnapTarget(
                snapItemIndices = snapItems,
                distancesPx = betweenActionsAndCard,
                initialVelocityPx = 600f,
                velocityThresholdPx = 500f,
                lastScrolledForward = true,
                lastScrolledBackward = false,
            ),
        )
        assertEquals(
            2,
            selectCompassSnapTarget(
                snapItemIndices = snapItems,
                distancesPx = betweenActionsAndCard,
                initialVelocityPx = -600f,
                velocityThresholdPx = 500f,
                lastScrolledForward = false,
                lastScrolledBackward = true,
            ),
        )
    }

    @Test
    fun slowDragUsesPositionalThresholdWithoutIndividualButtonStops() {
        val snapItems = listOf(0, 2, 4)

        // Small nudge on dial (< 25% of 400px span) settles back to dial (0)
        assertEquals(
            0,
            selectCompassSnapTarget(
                snapItemIndices = snapItems,
                distancesPx = listOf(-60f, 340f, 620f),
                initialVelocityPx = 0f,
                velocityThresholdPx = 500f,
                lastScrolledForward = true,
                lastScrolledBackward = false,
            ),
        )

        // Drag >= 25% of 400px span advances to actions section (2)
        assertEquals(
            2,
            selectCompassSnapTarget(
                snapItemIndices = snapItems,
                distancesPx = listOf(-110f, 290f, 570f),
                initialVelocityPx = 0f,
                velocityThresholdPx = 500f,
                lastScrolledForward = true,
                lastScrolledBackward = false,
            ),
        )
    }
}
