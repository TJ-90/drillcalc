package com.drillcalc.app

import android.app.Application
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.data.SharedPreferencesStore
import com.drillcalc.app.ui.theme.DrillCalcTheme
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class NavigationScreenshotTest : ScreenshotBase() {
    @Before fun showHome() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val vm = remember { AppViewModel(SharedPreferencesStore(ApplicationProvider.getApplicationContext<Application>())) }
            DrillCalcTheme { DrillCalcApp(vm) }
        }
        compose.mainClock.advanceTimeBy(2_500)
    }

    @Test fun onlyATapAfterTheKillSheetOpensCanFocusSicp() {
        compose.onNodeWithText("Kill sheet").performTouchInput { click() }
        compose.mainClock.advanceTimeBy(200)
        val sicp = compose.onNode(hasSetTextAction() and hasAnySibling(hasText("SICP")), useUnmergedTree = true)
        sicp.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(1_000)
        sicp.assertIsNotFocused()
        sicp.performTouchInput { click() }
        compose.mainClock.advanceTimeByFrame()
        sicp.assertIsFocused()
    }

    @Test fun backRestoresTheSearchAndUnderlyingOperation() {
        compose.onAllNodesWithText("Hydraulics")[0].performClick()
        compose.mainClock.advanceTimeByFrame()
        val search = compose.onNode(hasSetTextAction())
        search.performClick()
        search.performTextReplacement("pumps")
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Mud Pumps").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.mainClock.advanceTimeBy(1_000)
        search.assertTextEquals("pumps").assertIsNotFocused()
        compose.onNodeWithContentDescription("Clear").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Lag & Cycle").assertExists()
        compose.onNodeWithText("Kill sheet").assertDoesNotExist()
    }
}
