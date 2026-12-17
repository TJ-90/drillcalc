package com.drillcalc.app

import android.app.Application
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.data.SharedPreferencesStore
import com.drillcalc.app.ui.components.OptionalNumberField
import com.drillcalc.app.ui.screens.HomeScreen
import com.drillcalc.app.ui.screens.ModuleHost
import com.drillcalc.app.ui.screens.Modules
import com.drillcalc.app.ui.theme.DrillCalcTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders every screen with Robolectric's native graphics so the UI can be reviewed without a device.
 * Run with: ./gradlew :app:testDebugUnitTest --tests "*ScreenshotTest*"  → app/build/screenshots/
 */
abstract class ScreenshotBase {
    @get:Rule
    val compose = createComposeRule()

    protected fun shoot(name: String, content: @Composable (AppViewModel) -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val vm = remember { AppViewModel(SharedPreferencesStore(ApplicationProvider.getApplicationContext<Application>())) }
            DrillCalcTheme { content(vm) }
        }
        compose.mainClock.advanceTimeBy(2_500)
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    protected fun tour(ids: List<String>, scheme: String, sheets: Boolean) {
        val current = mutableStateOf(ids.first())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val vm = remember { AppViewModel(SharedPreferencesStore(ApplicationProvider.getApplicationContext<Application>())) }
            DrillCalcTheme(dark = scheme == "night") {
                key(current.value) { ModuleHost(current.value, vm) {} }
            }
        }
        ids.forEach { id ->
            compose.runOnUiThread { current.value = id }
            compose.mainClock.advanceTimeByFrame()
            if (sheets) {
                compose.waitUntil(timeoutMillis = 30_000) {
                    compose.mainClock.advanceTimeByFrame()
                    compose.onAllNodesWithTag("sheet-ready", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                }
            }
            compose.mainClock.advanceTimeBy(1_500)
            compose.onRoot().captureRoboImage("build/screenshots/${scheme}_$id.png")
        }
    }

    protected fun module(name: String, id: String) = shoot(name) { vm -> ModuleHost(id, vm) {} }
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class ScreenshotTest : ScreenshotBase() {
    @Test fun incompletePressureClearsThePreviousReadingButZeroCounts() {
        val pressure = mutableStateOf<Double?>(730.0)
        compose.setContent {
            DrillCalcTheme { OptionalNumberField(pressure.value, { pressure.value = it }, signed = true) }
        }
        val field = compose.onNode(hasSetTextAction())
        field.performClick()
        for (draft in listOf(".", "-", "-.")) {
            field.performTextReplacement("730")
            field.performTextReplacement(draft)
            compose.runOnIdle { check(pressure.value == null) }
        }
        field.performTextReplacement("0")
        compose.runOnIdle { check(pressure.value == 0.0) }
    }

    @Test fun daySheets() = tour(Modules.sheets.map { it.first.id }, "day", sheets = true)
    @Test fun nightSheets() = tour(Modules.sheets.map { it.first.id }, "night", sheets = true)
    @Test fun nightEssentials() = tour(Modules.all.map { it.id }, "night", sheets = false)
    @Test fun home() = shoot("00_home") { vm -> HomeScreen(vm, rememberLazyGridState()) {} }
    @Test fun homeFlow() {
        shoot("flow_start") { vm -> HomeScreen(vm, rememberLazyGridState()) {} }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("build/screenshots/flow_one_second.png")
    }
    @Test fun well() = module("01_well", Modules.Well.id)
    @Test fun control() = module("02_well_control", Modules.Control.id)
    @Test fun string() = module("03_drill_string", Modules.DrillString.id)
    @Test fun pumps() = module("04_pumps", Modules.Pumps.id)
    @Test fun krp() = module("05_kill_rate", Modules.Krp.id)
    @Test fun circulation() = module("06_lag_cycle", Modules.Circulation.id)
    @Test fun mud() = module("07_mud", Modules.Mud.id)
    @Test fun weights() = module("08_string_weight", Modules.Weights.id)
    @Test fun jar() = module("09_jarring", Modules.Jar.id)
    @Test fun bsr() = module("10_bsr", Modules.Bsr.id)
    @Test fun loss() = module("11_loss", Modules.Loss.id)
    @Test fun survey() = module("12_survey", Modules.Survey.id)
}

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-night-xxhdpi")
class ScreenshotDarkTest : ScreenshotBase() {
    @Test fun home() = shoot("20_home_dark") { vm -> HomeScreen(vm, rememberLazyGridState()) {} }
    @Test fun jar() = module("21_jarring_dark", Modules.Jar.id)
    @Test fun bsr() = module("22_bsr_dark", Modules.Bsr.id)
}

/** Very tall viewport so the whole scrolling content of each calculator is visible. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h2600dp-mdpi")
class ScreenshotFullTest : ScreenshotBase() {
    @Test fun home() = shoot("30_full_home") { vm -> HomeScreen(vm, rememberLazyGridState()) {} }
    @Test fun well() = module("31_full_well", Modules.Well.id)
    @Test fun control() = module("32_full_well_control", Modules.Control.id)
    @Test fun string() = module("33_full_drill_string", Modules.DrillString.id)
    @Test fun pumps() = module("34_full_pumps", Modules.Pumps.id)
    @Test fun krp() = module("35_full_kill_rate", Modules.Krp.id)
    @Test fun circulation() = module("36_full_lag_cycle", Modules.Circulation.id)
    @Test fun mud() = module("37_full_mud", Modules.Mud.id)
    @Test fun weights() = module("38_full_string_weight", Modules.Weights.id)
    @Test fun jar() = module("39_full_jarring", Modules.Jar.id)
    @Test fun bsr() = module("40_full_bsr", Modules.Bsr.id)
    @Test fun loss() = module("41_full_loss", Modules.Loss.id)
    @Test fun survey() = module("42_full_survey", Modules.Survey.id)
}
