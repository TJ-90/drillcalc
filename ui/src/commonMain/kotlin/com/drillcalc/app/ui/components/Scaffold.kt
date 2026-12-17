package com.drillcalc.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalFocusManager
import com.drillcalc.app.data.AppViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Dimens
import com.drillcalc.app.ui.theme.Theme

data class Formula(val title: String, val expression: String, val note: String? = null)

internal val LocalCalculator = compositionLocalOf<AppViewModel?> { null }

@Composable
fun ModuleIcon(icon: ImageVector, tint: Color, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.27f))
            .background(tint.copy(alpha = 0.13f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.6f))
    }
}

/**
 * Calculator screen chrome: large title that collapses into an inline navigation bar on scroll
 * (UINavigationBar large-title behaviour), back button, and an ⓘ sheet listing the formulas used. [pinned] is a
 * line the bar carries under its title while [pinnedVisible] says so: the answer, once it has scrolled out of sight.
 */
@Composable
fun ModuleScaffold(
    id: String,
    title: String,
    icon: ImageVector,
    tint: Color,
    onBack: () -> Unit,
    formulas: List<Formula>,
    subtitle: String? = null,
    notes: List<String> = emptyList(),
    source: String = "the INPUT DATA sheet",
    pinned: (@Composable () -> Unit)? = null,
    pinnedVisible: () -> Boolean = { false },
    screenId: String = id,
    modifier: Modifier = Modifier.testTag("ready-$screenId"),
    bottomBar: (@Composable (ScrollState) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Theme.colors
    val scroll = key(screenId) { rememberScrollState() }
    val range = with(LocalDensity.current) { 56.dp.toPx() }
    // How far the large title has collapsed, 0 to 1. Read only where something is drawn (a layer, a background), never
    // while composing: read here, every pixel scrolled would recompose the whole screen frame, which costs a
    // 120 Hz display about a quarter of each frame.
    val progress = { (scroll.value / range).coerceIn(0f, 1f) }
    var showInfo by remember { mutableStateOf(false) }
    val vm = LocalCalculator.current
    val focus = LocalFocusManager.current
    var confirming by remember(screenId) { mutableStateOf(false) }
    var revision by remember(screenId) { mutableStateOf(0) }
    LaunchedEffect(vm, screenId) { vm?.enterScreen(screenId) }
    val stale = vm?.staleDate(screenId)
    LaunchedEffect(stale, revision) {
        if (stale != null || revision > 0) scroll.scrollTo(0)
    }
    val hasInfo = formulas.isNotEmpty() || notes.isNotEmpty()
    // The same calculator can be a row in Favourites and in Recent; the key says which one this screen grew from.
    val sharedKey = LocalSharedKeyPrefix.current + id

    Box(
        modifier
            .fillMaxSize()
            .sharedCard(sharedKey, RoundedCornerShape(Dimens.tileRadius))
            .background(c.background),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .imePadding()
                .then(if (bottomBar == null) Modifier else Modifier.navigationBarsPadding().padding(bottom = Dimens.rowMinHeight))
                .verticalScroll(scroll)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 48.dp),
        ) {
            Row(
                Modifier
                    .padding(horizontal = Dimens.screenPadding)
                    .padding(top = 2.dp, bottom = if (subtitle == null) 14.dp else 2.dp)
                    .graphicsLayer { alpha = 1f - progress() * 0.9f },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ModuleIcon(icon, tint, 36.dp, Modifier.sharedPiece("icon", sharedKey))
                Spacer(Modifier.width(11.dp))
                Text(title, style = AppType.largeTitle, color = c.label, modifier = Modifier.sharedPiece("title", sharedKey))
            }
            if (subtitle != null) {
                Text(
                    subtitle, style = AppType.subhead, color = c.secondaryLabel,
                    modifier = Modifier.padding(horizontal = Dimens.screenPadding + 2.dp).padding(bottom = 14.dp),
                )
            }
            if (vm != null) {
                if (vm.storageFailed) StorageWarning()
                if (stale != null) {
                    Column(Modifier.padding(horizontal = Dimens.screenPadding).padding(bottom = 12.dp)) {
                        WarningBox(
                            if (stale.isEmpty()) "These saved values have no check date. Check each one before you use the results."
                            else "You last checked these values on $stale. Check each one before you use the results.",
                        )
                        Row {
                            TextButton(onClick = { focus.clearFocus(); vm.keepValues(screenId) }) {
                                Text("Keep values", style = AppType.control, color = c.accent)
                            }
                            TextButton(onClick = { confirming = true }) {
                                Text("Reset", style = AppType.control, color = c.red)
                            }
                        }
                    }
                }
            }
            key(revision) {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { content() }
            }
            Spacer(Modifier.height(36.dp))
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }

        if (bottomBar != null) {
            Box(Modifier.align(Alignment.BottomCenter).imePadding().navigationBarsPadding().height(Dimens.rowMinHeight)) {
                key(screenId, revision) { bottomBar(scroll) }
            }
        }

        // Inline navigation bar (materialises as the large title scrolls away)
        // Opaque once shown: with nothing to blur what is behind it, a see-through bar only lets the page's text
        // ghost through its own.
        val barColor = c.background
        Column(Modifier.fillMaxWidth().drawBehind { drawRect(barColor.copy(alpha = progress())) }) {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).pressable(scaleDown = 0.92f, onClick = onBack), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBackIos, "Back", tint = c.accent, modifier = Modifier.size(20.dp))
                }
                val showingBack by remember(scroll) { derivedStateOf { progress() < 0.5f } }
                Box(Modifier.weight(1f)) {
                    if (showingBack) Text(
                        "DrillCalc", style = AppType.control, color = c.accent,
                        modifier = Modifier.pressable(onClick = onBack).padding(vertical = 12.dp)
                            .graphicsLayer { alpha = (1f - progress() * 2).coerceAtLeast(0f) },
                    )
                    Text(
                        title, style = AppType.headline, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.CenterStart).graphicsLayer { alpha = ((progress() - 0.55f) / 0.45f).coerceIn(0f, 1f) },
                    )
                }
                if (vm != null) {
                    TextButton(onClick = { confirming = true }) {
                        Text("Reset", style = AppType.control, color = c.accent)
                    }
                    val starred = vm.isFavourite(id)
                    Box(Modifier.size(48.dp).pressable(scaleDown = 0.9f) { vm.toggleFavourite(id) }, contentAlignment = Alignment.Center) {
                        Icon(
                            if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            if (starred) "Remove from favourites" else "Add to favourites",
                            tint = if (starred) c.hiVis else c.accent,
                        )
                    }
                }
                if (hasInfo) {
                    Box(Modifier.size(48.dp).pressable(scaleDown = 0.9f) { showInfo = true }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Info, "Formulas", tint = c.accent)
                    }
                }
            }
            if (pinned != null) PinnedLine(pinnedVisible, pinned)
            Hairline(Modifier.graphicsLayer { alpha = progress() })
        }
    }

    if (confirming && vm != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            containerColor = c.card,
            title = { Text("Reset $title?", style = AppType.title2, color = c.label) },
            text = { Text(vm.resetDescription(screenId), style = AppType.body, color = c.label) },
            confirmButton = {
                TextButton(onClick = {
                    focus.clearFocus()
                    vm.resetScreen(screenId)
                    revision++
                    confirming = false
                }) { Text("Reset", color = c.red) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel", color = c.accent) } },
        )
    }
    if (showInfo) FormulaSheet(title, tint, formulas, notes, source) { showInfo = false }
}

/**
 * The line under the navigation bar's title. [visible] is read here and nowhere above, so the line coming and going
 * recomposes this and not the screen that owns it.
 */
@Composable
private fun PinnedLine(visible: () -> Boolean, content: @Composable () -> Unit) {
    val fade by animateFloatAsState(if (visible()) 1f else 0f, label = "pinned")
    if (fade > 0.01f) {
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = fade }
                .padding(horizontal = Dimens.screenPadding + 2.dp)
                .padding(bottom = 9.dp),
        ) { content() }
    }
}

@Composable
fun FormulaSheet(title: String, tint: Color, formulas: List<Formula>, notes: List<String> = emptyList(), source: String = "the INPUT DATA sheet", onDismiss: () -> Unit) {
    val c = Theme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = c.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(if (formulas.isEmpty()) "About this calculator" else "How it's calculated", style = AppType.title2, color = c.label)
            Text(
                if (formulas.isEmpty()) "$title runs the formulas of $source exactly as they are in the workbook."
                else "$title uses the same formulas as $source of the workbook.",
                style = AppType.subhead, color = c.secondaryLabel,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("12.7", style = AppType.numberBody.copy(fontWeight = FontWeight.Medium), color = c.accent, modifier = Modifier.inputBox(false))
                Text("Tap a box to edit its value. Linked inputs update the whole well.", style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 12.dp).weight(1f))
            }
            formulas.forEach { f ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.card)
                        .padding(14.dp),
                ) {
                    Text(f.title, style = AppType.headline, color = c.label)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        f.expression,
                        style = AppType.callout.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                        color = tint,
                    )
                    if (f.note != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(f.note, style = AppType.footnote, color = c.secondaryLabel)
                    }
                }
            }
            if (notes.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Notes from the sheet", style = AppType.headline, color = c.label)
                    notes.forEach { n -> Text(n, style = AppType.subhead, color = c.secondaryLabel) }
                }
            }
        }
    }
}

@Composable
internal fun StorageWarning() {
    WarningBox(
        "Saved data is unavailable. Changes may be lost when you close the app.",
        stop = true,
        modifier = Modifier.padding(horizontal = Dimens.screenPadding).padding(bottom = 12.dp),
    )
}
