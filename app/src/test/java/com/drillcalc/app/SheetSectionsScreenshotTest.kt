package com.drillcalc.app

import android.app.Application
import androidx.compose.runtime.remember
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.data.SharedPreferencesStore
import com.drillcalc.app.ui.screens.ModuleHost
import com.drillcalc.app.ui.theme.DrillCalcTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h851dp-xxhdpi")
class SheetSectionsScreenshotTest : ScreenshotBase() {
    private fun openSections(id: String) {
        compose.setContent {
            val vm = remember { AppViewModel(SharedPreferencesStore(ApplicationProvider.getApplicationContext<Application>())) }
            DrillCalcTheme { ModuleHost(id, vm) {} }
        }
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodesWithTag("ready-$id", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Sections").performClick()
    }

    private fun destination(title: String) =
        compose.onNode(hasText(title) and hasAnyAncestor(hasTestTag("sheet-sections")))

    private fun jumpTo(title: String) {
        destination(title).assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick) { select ->
            check(select()) { "Selection failed for $title" }
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("sheet-sections").fetchSemanticsNodes().isEmpty()
        }
        compose.waitForIdle()
    }

    @Test fun incompleteKickOffersReadingsAndHidesPressuresAndReport() {
        openSections("ver-kill-sheet")
        destination("Top").assertIsSelected()
        destination("Kick data").assertIsDisplayed()
        destination("Key results").assertDoesNotExist()
        destination("Kill pressures").assertDoesNotExist()
        destination("Share as PDF").assertDoesNotExist()
        jumpTo("Formation strength")
        compose.onNodeWithText("Formation strength").assertIsDisplayed()
        compose.onNodeWithText("Sections").performClick()
        destination("Formation strength").assertIsSelected()
    }

    @Test fun shortLastSectionKeepsItsSelectionAtTheScrollLimit() {
        openSections("pipe-stretch-calculator")
        jumpTo("Rule of thumb check")
        compose.onNodeWithText("Rule of thumb check").assertIsDisplayed()
        compose.onNodeWithText("Sections").performClick()
        destination("Rule of thumb check").assertIsSelected()
    }

    @Test fun jumpToReportLeavesSharingToTheUserAndCanReturnToTop() {
        openSections("pipe-stretch-calculator")
        jumpTo("Share as PDF")
        compose.onNodeWithText("Jump to").assertDoesNotExist()
        compose.onNodeWithText("Report ›").assertIsDisplayed()
        compose.onNodeWithText("Sections").performClick()
        jumpTo("Top")
        compose.onNodeWithText("Free pipe stretch for a string of up to six sections").assertIsDisplayed()
    }
}
