package com.drillcalc.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.data.SharedPreferencesStore
import com.drillcalc.app.ui.theme.DrillCalcTheme
import com.drillcalc.app.ui.theme.isDark

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels {
        viewModelFactory { initializer { AppViewModel(SharedPreferencesStore(applicationContext)) } }
    }

    override fun onResume() {
        super.onResume()
        vm.recheck()
    }

    override fun onStop() {
        super.onStop()
        vm.flush()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val dark = vm.themeMode.isDark()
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
