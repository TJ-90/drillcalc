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

/**
 * The one Home entry that carries the shared-element modifiers: the entry being opened, or the one the open
 * calculator will return to. Null means every element carries them, which is right for a calculator screen: it has
 * only its own. On Home every row used to carry three of them all the time, and each one redraws as it moves:
 * measured on a 120 Hz phone, 3 ms of the 8.3 ms a scrolled frame has.
 */
val LocalSharedEntry = compositionLocalOf<String?> { null }

private val CardBounds = BoundsTransform { _, _ -> spring(dampingRatio = 0.86f, stiffness = 340f) }
private val ElementBounds = BoundsTransform { _, _ -> spring(dampingRatio = 0.8f, stiffness = 380f) }

/** Shared container: the Home tile and the calculator screen morph into each other. */
@Composable
fun Modifier.sharedCard(key: String, shape: Shape): Modifier {
    val only = LocalSharedEntry.current
    if (only != null && only != key) return this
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

/** Shared element ([part]: "icon" or "title") of the entry [entry], which flies between the tile and the screen header. */
@Composable
fun Modifier.sharedPiece(part: String, entry: String): Modifier {
    val only = LocalSharedEntry.current
    if (only != null && only != entry) return this
    val shared = LocalSharedTransitionScope.current ?: return this
    val anim = LocalNavAnimatedScope.current ?: return this
    return with(shared) {
        this@sharedPiece.sharedBounds(
            sharedContentState = rememberSharedContentState(key = "$part-$entry"),
            animatedVisibilityScope = anim,
            boundsTransform = ElementBounds,
        )
    }
}
