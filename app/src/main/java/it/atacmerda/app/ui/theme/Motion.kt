package it.atacmerda.app.ui.theme

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True when the system "Remove animations" / animator duration scale 0 setting is active.
 * The app keeps its state changes but collapses transitions to zero duration.
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * Mirror of [LocalReducedMotion] for animation spec builders such as `transitionSpec`, whose
 * lambdas are not composable. Updated by [AtacMerdaTheme] on every theme composition.
 */
@Volatile
internal var reducedMotionFlag: Boolean = false

/** Motion-aware replacement for [tween]: same curves, zero duration under reduced motion. */
fun <T> motionTween(
    durationMillis: Int,
    delayMillis: Int = 0,
    easing: Easing = FastOutSlowInEasing,
): TweenSpec<T> = if (reducedMotionFlag) {
    tween(durationMillis = 0, delayMillis = 0, easing = easing)
} else {
    tween(durationMillis = durationMillis, delayMillis = delayMillis, easing = easing)
}
