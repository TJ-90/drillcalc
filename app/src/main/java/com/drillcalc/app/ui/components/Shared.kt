package com.drillcalc.app.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape

/** Scopes for the "card expands into screen" container transform between Home and a calculator. */
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Prefix for the shared keys of the calculator on screen. A calculator listed twice on Home (once in Favourites or
 * Recent, once in its own place) gives each row its own prefix, so only the row that was tapped morphs.
 */
val LocalSharedKeyPrefix = compositionLocalOf { "" }

private val CardBounds = BoundsTransform { _, _ -> spring(dampingRatio = 0.86f, stiffness = 340f) }
private val ElementBounds = BoundsTransform { _, _ -> spring(dampingRatio = 0.8f, stiffness = 380f) }

/** Shared container: the Home tile and the calculator screen morph into each other. */
@Composable
fun Modifier.sharedCard(key: String, shape: Shape): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val anim = LocalNavAnimatedScope.current ?: return this
    return with(shared) {
        this@sharedCard.sharedBounds(
            sharedContentState = rememberSharedContentState(key = "card-$key"),
            animatedVisibilityScope = anim,
            boundsTransform = CardBounds,
            clipInOverlayDuringTransition = OverlayClip(shape),
        )
    }
}

/** Shared element (icon / title) that flies between the tile and the screen header. */
@Composable
fun Modifier.sharedPiece(key: String): Modifier {
    val shared = LocalSharedTransitionScope.current ?: return this
    val anim = LocalNavAnimatedScope.current ?: return this
    return with(shared) {
        this@sharedPiece.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = anim,
            boundsTransform = ElementBounds,
        )
    }
}
