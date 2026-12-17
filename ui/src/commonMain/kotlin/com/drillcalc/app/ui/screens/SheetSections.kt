package com.drillcalc.app.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Dimens
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.core.spec.SheetSpec
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

internal class SheetTarget(val id: String, val title: String) {
    private var coordinates: LayoutCoordinates? = null
    val anchor = Modifier.onPlaced { coordinates = it }
    val currentWindowY: Float? get() = coordinates?.takeIf { it.isAttached && it.size.height > 0 }?.positionInWindow()?.y
}

internal class SheetSections(spec: SheetSpec) {
    private val top = SheetTarget("top", "Top")
    val kick = SheetTarget("kick", "Kick data")
    val results = SheetTarget("results", SheetSpec.KEY_TITLE)
    val byIndex = spec.sections.mapIndexed { index, section ->
        section.title?.takeIf { it.isNotBlank() }?.let { SheetTarget("section-$index", it) }
    }
    val report = SheetTarget("report", "Share as PDF")
    private val targets = listOf(kick, results) + byIndex.filterNotNull() + report

    @Composable
    fun Bar(scroll: ScrollState, barBottom: Float, hasPinnedAnswer: Boolean, loaded: Boolean) {
        val c = Theme.colors
        val focus = LocalFocusManager.current
        val scope = rememberCoroutineScope()
        val inset = with(LocalDensity.current) {
            val answer = if (hasPinnedAnswer) AppType.numberHeadline.lineHeight.toPx() + 9.dp.toPx() else 0f
            barBottom + answer + 8.dp.toPx()
        }
        var menu by remember { mutableStateOf(emptyList<SheetTarget>()) }
        var current by remember { mutableStateOf(top) }
        var endTarget by remember { mutableStateOf<SheetTarget?>(null) }
        LaunchedEffect(scroll) {
            snapshotFlow { scroll.value < scroll.maxValue }.collect { awayFromEnd ->
                if (awayFromEnd) endTarget = null
            }
        }
        Row(
            Modifier.fillMaxSize().background(c.card).pressable(enabled = loaded, scaleDown = 0.99f) {
                focus.clearFocus()
                menu = listOf(top) + targets.filter { it.currentWindowY != null }
                current = when {
                    scroll.value == 0 -> top
                    scroll.value == scroll.maxValue -> endTarget?.takeIf { it in menu } ?: menu.last()
                    else -> menu.lastOrNull { (it.currentWindowY ?: Float.MAX_VALUE) <= inset + 1f } ?: top
                }
            },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (loaded) "Sections" else "Calculating…", style = AppType.control, color = if (loaded) c.accent else c.secondaryLabel)
            if (loaded) Icon(Icons.Rounded.KeyboardArrowUp, null, tint = c.accent)
        }
        if (menu.isEmpty()) return
        val rows = menu.filter { it != top && it != report }
        val list = rememberLazyListState(initialFirstVisibleItemIndex = (rows.indexOf(current) - 1).coerceAtLeast(0))
        val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val jump: (SheetTarget) -> Unit = { target ->
            menu = emptyList()
            scope.launch {
                val offset = if (target == top) 0 else {
                    val y = target.currentWindowY ?: return@launch
                    (scroll.value + y - inset).roundToInt()
                }
                scroll.scrollTo(offset)
                endTarget = target.takeIf { scroll.value == scroll.maxValue }
            }
        }
        ModalBottomSheet(onDismissRequest = { menu = emptyList() }, sheetState = sheet, containerColor = c.background) {
            Column(Modifier.fillMaxWidth().testTag("sheet-sections")) {
                Text(
                    "Jump to", style = AppType.title2, color = c.label,
                    modifier = Modifier.padding(horizontal = Dimens.screenPadding, vertical = 8.dp),
                )
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), state = list) {
                    items(rows, key = { it.id }) { target ->
                        DestinationRow(target, current, jump, Modifier.fillMaxWidth())
                    }
                }
                Hairline()
                Row(Modifier.fillMaxWidth()) {
                    DestinationRow(top, current, jump, Modifier.weight(1f))
                    if (report in menu) DestinationRow(report, current, jump, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DestinationRow(target: SheetTarget, current: SheetTarget, jump: (SheetTarget) -> Unit, modifier: Modifier) {
    val c = Theme.colors
    val active = current == target
    Row(
        modifier.background(if (active) c.accent.copy(alpha = 0.12f) else c.card)
            .semantics { selected = active }
            .pressable(scaleDown = 0.99f) { jump(target) }
            .heightIn(min = Dimens.rowMinHeight)
            .padding(horizontal = Dimens.screenPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(target.title, style = AppType.body, color = c.label, modifier = Modifier.weight(1f))
        if (active) Icon(Icons.Rounded.Check, null, tint = c.accent)
    }
}
