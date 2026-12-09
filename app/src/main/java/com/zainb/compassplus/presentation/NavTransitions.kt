package com.zainb.compassplus.presentation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.navigation3.ui.NavDisplay

/*
 * Wear's SwipeDismissableSceneStrategy transitions (compose-navigation3 1.7.2), with one change:
 * every outgoing screen fades all the way out. The stock forward exit stops at 60% alpha and the
 * stock pop exit never fades, so when a back transition is cut short the outgoing screen lingers
 * as a half-visible ghost over the destination. Motion, scale and timing are otherwise unchanged.
 *
 * Applied as NavEntry metadata because the scene's own metadata outranks NavDisplay's defaults,
 * and an entry's metadata outranks the scene's. Only used from API 36, where the strategy hands
 * transitions to NavDisplay; older releases animate inside SwipeToDismissBox and ignore these.
 */

private val Enter =
    slideInHorizontally(initialOffsetX = { it / 2 }, animationSpec = spring(0.8f, 300f)) +
        scaleIn(initialScale = 0.8f, animationSpec = spring(1f, 500f)) +
        fadeIn(animationSpec = spring(1f, 1500f))

private val Exit =
    scaleOut(targetScale = 0.85f, animationSpec = spring(1f, 150f)) +
        slideOutHorizontally(targetOffsetX = { -it / 2 }, animationSpec = spring(0.8f, 200f)) +
        fadeOut(animationSpec = spring(1f, 1400f))

private val PopEnter =
    scaleIn(initialScale = 0.8f, animationSpec = tween(easing = LinearEasing)) +
        slideInHorizontally(initialOffsetX = { -it / 2 }, animationSpec = tween(easing = LinearEasing)) +
        fadeIn(initialAlpha = 0.5f, animationSpec = tween(easing = LinearEasing))

private val PopExit =
    slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(easing = LinearEasing)) +
        scaleOut(targetScale = 0.8f, animationSpec = tween(easing = LinearEasing)) +
        fadeOut(animationSpec = tween(easing = LinearEasing))

internal val WearNavTransitions: Map<String, Any> =
    NavDisplay.transitionSpec { Enter togetherWith Exit } +
        NavDisplay.popTransitionSpec { PopEnter togetherWith PopExit } +
        NavDisplay.predictivePopTransitionSpec { PopEnter togetherWith PopExit }
