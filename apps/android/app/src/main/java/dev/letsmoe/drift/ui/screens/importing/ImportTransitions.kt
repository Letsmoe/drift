package dev.letsmoe.drift.ui.screens.importing

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import dev.letsmoe.drift.importing.ImportState
import dev.letsmoe.drift.ui.navigation.EmphasizedEasing

private const val STEP_DURATION_MS = 320
private const val STEP_FADE_OUT_MS = 140
private const val STEP_FADE_IN_DELAY_MS = 60

// A step only drifts a sixth of the width, so it reads as a hand-over and not as a page change.
private const val STEP_SLIDE_DIVISOR = 6

/**
 * Steps further along the flow come in from the right and push the old one left; going back
 * reverses it. The step compares by [ImportState.step], so progress updates inside a step do not animate.
 */
fun AnimatedContentTransitionScope<ImportState>.importStepTransition(): ContentTransform {
    var direction = 1
    if (targetState.step.ordinal < initialState.step.ordinal) {
        direction = -1
    }
    val slideIn = slideInHorizontally(tween(STEP_DURATION_MS, easing = EmphasizedEasing)) { fullWidth ->
        direction * fullWidth / STEP_SLIDE_DIVISOR
    }
    val slideOut = slideOutHorizontally(tween(STEP_DURATION_MS, easing = EmphasizedEasing)) { fullWidth ->
        -direction * fullWidth / STEP_SLIDE_DIVISOR
    }
    val fadeInSpec = fadeIn(tween(STEP_DURATION_MS - STEP_FADE_IN_DELAY_MS, STEP_FADE_IN_DELAY_MS))
    val fadeOutSpec = fadeOut(tween(STEP_FADE_OUT_MS))
    return (slideIn + fadeInSpec).togetherWith(slideOut + fadeOutSpec).using(SizeTransform(clip = false))
}
