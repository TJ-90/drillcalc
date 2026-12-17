package com.drillcalc.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.LocalNavAnimatedScope
import com.drillcalc.app.ui.components.LocalSharedTransitionScope
import com.drillcalc.app.ui.components.PlatformBackHandler
import com.drillcalc.app.ui.screens.HomeScreen
import com.drillcalc.app.ui.screens.ModuleHost
import com.drillcalc.app.ui.screens.Modules
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.HomeEntries

/** The app on either platform: Home, and the calculator [initial] names or the one the user opens. */
@Composable
fun DrillCalcApp(vm: AppViewModel, initial: String? = null) {
    var open by rememberSaveable { mutableStateOf(initial?.takeIf { Modules.byId(it) != null }) }
    LaunchedEffect(vm) {
        while (true) {
            delay(60_000)
            vm.recheck()
        }
    }
    val grid = rememberLazyGridState()
    val homeState = rememberSaveableStateHolder()
    val focus = LocalFocusManager.current
    val close = {
        focus.clearFocus()
        open?.let(vm::noteClosed)
        open = null
    }
    // A calculator on screen without a tap on Home (a restored session, `--es open`): its Home entry takes the
    // shared-element modifiers, so closing it still morphs back into that entry.
    SideEffect { open?.let { id -> if (vm.sharedEntry.isEmpty()) vm.sharedEntry = HomeEntries.entryId(id) } }
    PlatformBackHandler(enabled = open != null) { close() }

    SharedTransitionLayout(Modifier.fillMaxSize().background(Theme.colors.background)) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            val navigation = updateTransition(open, label = "navigation")
            navigation.AnimatedContent(
                modifier = Modifier.pointerInput(navigation) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        // A second tap on a Home card can land on a field while the calculator moves into place.
                        if (navigation.currentState != navigation.targetState || isTransitionActive) {
                            down.consume()
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                },
                transitionSpec = { fadeIn(tween(280, delayMillis = 30)) togetherWith fadeOut(tween(220)) },
            ) { target ->
                CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                    if (target == null || Modules.byId(target) == null) {
                        homeState.SaveableStateProvider("home") {
                            HomeScreen(vm, grid, active = open == null) { id ->
                                if (open == null) {
                                    focus.clearFocus()
                                    open = id
                                }
                            }
                        }
                    } else {
                        ModuleHost(target, vm, onBack = close)
                    }
                }
            }
        }
    }
}
