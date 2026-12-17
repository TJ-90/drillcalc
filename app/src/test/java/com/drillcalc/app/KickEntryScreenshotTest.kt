package com.drillcalc.app

import android.app.Application
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasImeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.input.ImeAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.data.SharedPreferencesStore
import com.drillcalc.app.ui.screens.ModuleHost
import com.drillcalc.app.ui.screens.WellControlScreen
import com.drillcalc.app.ui.theme.DrillCalcTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class KickEntryScreenshotTest : ScreenshotBase() {
    @Test fun nextMovesThroughKickReadingsAndDoneLeavesScrPressure() {
        val vm = AppViewModel(SharedPreferencesStore(ApplicationProvider.getApplicationContext<Application>()))
        compose.runOnUiThread { vm.update { it.copy(killPump = 0, killScr = 0) } }
        compose.setContent { DrillCalcTheme { WellControlScreen(vm) {} } }
        val fields = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true)
        fields[0].performScrollTo().performClick()
        val readings = listOf("D11" to "0", "D12" to "450", "D13" to "12.5", "B21" to "730")
        readings.forEachIndexed { index, (address, text) ->
            val field = fields[index]
            val action = if (index == readings.lastIndex) ImeAction.Done else ImeAction.Next
            field.assertIsFocused().assert(hasImeAction(action))
            field.performTextReplacement(text)
            field.assertIsFocused().performImeAction()
            field.assertIsNotFocused()
            compose.runOnIdle { check(vm.reading(address) == text.toDouble()) }
        }
        compose.onAllNodes(hasSetTextAction() and isFocused(), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test fun liveKillSheetAcceptsZeroPitGainAndWithdrawsResultsWhileItIsBlank() {
        val vm = AppViewModel(SharedPreferencesStore(ApplicationProvider.getApplicationContext<Application>()))
        compose.setContent { DrillCalcTheme { ModuleHost("ver-kill-sheet", vm) {} } }

        val ready = compose.onAllNodesWithTag("ready-ver-kill-sheet", useUnmergedTree = true)
        fun awaitResults(visible: Boolean) {
            compose.runOnIdle { check(vm.kickReady == visible) { "Unexpected entered fields: ${vm.enteredReadings}" } }
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.mainClock.advanceTimeByFrame()
                ready.fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            val count = if (visible) 1 else 0
            compose.onAllNodesWithText("Key results", useUnmergedTree = true).assertCountEquals(count)
            compose.onAllNodesWithText("Kill pressures", useUnmergedTree = true).assertCountEquals(count)
        }

        awaitResults(visible = false)
        val fields = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true)
        fields[0].performScrollTo().performClick()
        val readings = listOf("111", "222", "0", "333")
        readings.forEachIndexed { index, text ->
            val action = if (index == readings.lastIndex) ImeAction.Done else ImeAction.Next
            val field = fields[index]
            field.assertIsFocused().assert(hasImeAction(action)).performTextReplacement(text)
            field.performImeAction()
        }
        awaitResults(visible = true)

        fun awaitPressure(psi: Int) {
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.mainClock.advanceTimeByFrame()
                compose.onAllNodesWithContentDescription("ICP, $psi psi").fetchSemanticsNodes().isNotEmpty()
            }
        }
        awaitPressure(444)
        val scr = fields[3]
        scr.performScrollTo().performClick().performTextReplacement("")
        scr.performTextReplacement("555")
        awaitPressure(666)
        compose.onAllNodesWithContentDescription("ICP, 444 psi").assertCountEquals(0)

        val pitGain = fields[2]
        pitGain.performScrollTo().performClick().performTextReplacement("")
        awaitResults(visible = false)
        pitGain.performTextReplacement("0")
        awaitResults(visible = true)
        awaitPressure(666)
    }
}
