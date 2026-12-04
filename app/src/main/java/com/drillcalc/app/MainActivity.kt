package com.drillcalc.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.LocalNavAnimatedScope
import com.drillcalc.app.ui.components.LocalSharedTransitionScope
import com.drillcalc.app.ui.screens.HomeScreen
import com.drillcalc.app.ui.screens.ModuleHost
import com.drillcalc.app.ui.screens.Modules
import com.drillcalc.app.ui.theme.DrillCalcTheme
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.theme.ThemeMode
import com.drillcalc.core.HomeEntries

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onStop() {
        super.onStop()
        vm.flush()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val dark = when (vm.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            // Status- and navigation-bar icons must follow the app's theme, not the phone's.
            val view = LocalView.current
            SideEffect {
                val bars = WindowCompat.getInsetsController(window, view)
                bars.isAppearanceLightStatusBars = !dark
                bars.isAppearanceLightNavigationBars = !dark
            }
            DrillCalcTheme(dark) {
                // `am start ... --es open <calculator id>` opens a calculator directly (used by tools/ci).
                DrillCalcApp(vm, intent?.getStringExtra("open"))
            }
        }
    }
}

@Composable
fun DrillCalcApp(vm: AppViewModel, initial: String? = null) {
    var open by rememberSaveable { mutableStateOf(initial) }
    val grid = rememberLazyGridState()
    val focus = LocalFocusManager.current
    val close = {
        focus.clearFocus()
        open?.let(vm::noteClosed)
        open = null
    }
    // A calculator on screen without a tap on Home (a restored session, `--es open`): its Home entry takes the
    // shared-element modifiers, so closing it still morphs back into that entry.
    SideEffect { open?.let { id -> if (vm.sharedEntry.isEmpty()) vm.sharedEntry = HomeEntries.entryId(id) } }
    BackHandler(enabled = open != null) { close() }

    SharedTransitionLayout(Modifier.fillMaxSize().background(Theme.colors.background)) {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
            AnimatedContent(
                targetState = open,
                transitionSpec = { fadeIn(tween(280, delayMillis = 30)) togetherWith fadeOut(tween(220)) },
                label = "navigation",
            ) { target ->
                CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                    if (target == null || Modules.byId(target) == null) {
                        HomeScreen(vm, grid) { id -> open = id }
                    } else {
                        ModuleHost(target, vm, onBack = close)
                    }
                }
            }
        }
    }
}
