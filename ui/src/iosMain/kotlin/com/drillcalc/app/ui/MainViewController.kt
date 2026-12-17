package com.drillcalc.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import com.drillcalc.app.DrillCalcApp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.data.UserDefaultsStore
import com.drillcalc.app.share.IosReportSharer
import com.drillcalc.app.share.LocalReportSharer
import com.drillcalc.app.ui.components.NumberKeyBarHost
import com.drillcalc.app.ui.theme.DrillCalcTheme
import com.drillcalc.app.ui.theme.ThemeMode
import com.drillcalc.app.ui.theme.isDark
import kotlinx.coroutines.delay
import platform.Foundation.NSItemProvider
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSUserDefaults
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController

// One state for the whole run: SwiftUI may ask for the controller again, and two of these would save over each other.
private val viewModel: AppViewModel by lazy {
    AppViewModel(UserDefaultsStore()).also { vm ->
        NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
            usingBlock = { vm.recheck() },
        )
        // Android saves in onStop; the iPhone's equivalent is the app leaving the screen.
        NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidEnterBackgroundNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
            usingBlock = {
                vm.flush()
                NSUserDefaults.standardUserDefaults.synchronize()
            },
        )
    }
}

fun MainViewController(shareSheet: (NSItemProvider) -> UIViewController): UIViewController {
    val sharer = IosReportSharer(shareSheet)
    val vm = viewModel
    // `-open <calculator id>` on the launch command line opens a calculator directly (used by tools/ci), the
    // counterpart of Android's `--es open`. NSUserDefaults reads launch arguments as defaults.
    val open = NSUserDefaults.standardUserDefaults.stringForKey("open")
    lateinit var controller: UIViewController
    controller = ComposeUIViewController {
        val dark = vm.themeMode.isDark()
        // The status bar's text colour follows the window's style, so the window takes the app's theme, not the phone's.
        LaunchedEffect(vm.themeMode) {
            while (controller.view.window == null) delay(50)
            controller.view.window?.overrideUserInterfaceStyle = when (vm.themeMode) {
                ThemeMode.SYSTEM -> UIUserInterfaceStyle.UIUserInterfaceStyleUnspecified
                ThemeMode.LIGHT -> UIUserInterfaceStyle.UIUserInterfaceStyleLight
                ThemeMode.DARK -> UIUserInterfaceStyle.UIUserInterfaceStyleDark
            }
        }
        // The number pad has no minus and no Done key: the bar over the keyboard gives them.
        CompositionLocalProvider(LocalReportSharer provides sharer) {
            DrillCalcTheme(dark) { NumberKeyBarHost { DrillCalcApp(vm, open) } }
        }
    }
    return controller
}
