package com.drillcalc.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.AnimatedNumber
import com.drillcalc.app.ui.components.DASH
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.LocalSharedEntry
import com.drillcalc.app.ui.components.ModuleIcon
import com.drillcalc.app.ui.components.Pill
import com.drillcalc.app.ui.components.SegmentedControl
import com.drillcalc.app.ui.components.inputBox
import com.drillcalc.app.ui.components.StatTile
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.fmtInches
import com.drillcalc.app.ui.components.fmtMinutes
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.components.rememberHaptics
import com.drillcalc.app.ui.components.sharedCard
import com.drillcalc.app.ui.components.sharedPiece
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Dimens
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.theme.ThemeMode
import com.drillcalc.app.ui.viz.WellboreSchematic
import com.drillcalc.core.Defaults
import com.drillcalc.core.Families
import com.drillcalc.core.KillSheet
import com.drillcalc.core.WellData
import com.drillcalc.core.spec.Groups
import com.drillcalc.core.spec.SheetSpecs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class TileSummary(
    val value: Double?,
    val decimals: Int,
    val unit: String,
    val caption: String,
    val valueColor: Color? = null,
    val text: String? = null,
)

@Composable
fun HomeScreen(vm: AppViewModel, grid: LazyGridState, onOpen: (String) -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val playIntro = remember { !vm.introPlayed }
    LaunchedEffect(Unit) {
        delay(1200)
        vm.introPlayed = true
    }
    var menu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var wellsOpen by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    var query by rememberSaveable { mutableStateOf("") }
    // The operation the list is narrowed to, by its chip's label; null shows everything.
    var operation by rememberSaveable { mutableStateOf<String?>(null) }
    val searchFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // A row in Favourites or Recent has the shared-element keys of its own [from] prefix; every other row uses the
    // plain ones. [entry] is the Home entry tapped, where that is not the calculator it opens (a search hit that
    // opens one sheet of a family).
    fun open(id: String, from: String = "", entry: String = id) {
        vm.tappedFrom = from
        if (vm.sharedEntry == from + entry) {
            onOpen(id)
            return
        }
        // Only the tapped entry carries the modifiers that morph it into its calculator. It takes them now and the
        // calculator opens two frames later, once the entry has been laid out with them: the morph starts from there.
        vm.sharedEntry = from + entry
        scope.launch {
            withFrameNanos { }
            withFrameNanos { }
            onOpen(id)
        }
    }
    val searching = query.isNotBlank()
    val scrolled by remember { derivedStateOf { grid.firstVisibleItemIndex > 0 || grid.firstVisibleItemScrollOffset > 120 } }

    val summaries: Map<String, TileSummary> = run {
        val pumpName = Defaults.pumpNames.getOrElse(d.killPump) { "MP-?" }
        val bsr = r.bsr.bsr
        val bsrColor = when {
            bsr == null -> null
            bsr <= 3.5 -> c.green
            bsr <= 5.5 -> c.orange
            else -> c.red
        }
        mapOf(
            Modules.DrillString.id to TileSummary(
                r.string.airWeight, 1, "klbs",
                "${d.string.size} parts · BHA ${fmt(r.string.bhaLength, 0)} ft",
            ),
            Modules.Pumps.id to TileSummary(
                r.killRate.pumpInUseBblPerStroke, 4, "bbl/stk",
                "$pumpName in use · ${fmt(r.circulation.galPerStroke, 3)} gal/stk",
            ),
            Modules.Krp.id to TileSummary(
                r.killRate.killKrp, 0, "psi",
                "$pumpName @ ${fmt(r.killRate.killScrSpm, 0)} spm",
            ),
            Modules.Circulation.id to TileSummary(
                r.circulation.lagStrokes, 0, "stk",
                "Bottoms-up · ${fmtMinutes(r.circulation.lagMinutes)}",
            ),
            Modules.Mud.id to TileSummary(
                r.mud.ecd, 2, "ppg",
                "ECD · YP/PV ${fmt(r.mud.ypPvRatio, 2)}",
            ),
            Modules.Weights.id to TileSummary(
                r.string.hookLoad, 1, "klbs",
                "Hook load · max WOB ${fmt(r.string.maxWob80, 0)}",
            ),
            Modules.Jar.id to if (r.string.jarIndex == null) {
                TileSummary(null, 0, "", "No jar in the string", text = "No jar")
            } else {
                TileSummary(r.jar.upJarHookLoad, 0, "klbs", "Up-jar · down ${fmt(r.jar.downJarHookLoad, 0)} klbs")
            },
            Modules.Bsr.id to TileSummary(bsr, 2, "", "Limits 3.5 / 5.5", bsrColor),
            Modules.Loss.id to TileSummary(
                r.lossRateBph, 1, "bph",
                "In ${fmt(d.coriolisIn, 0)} · out ${fmt(d.coriolisOut, 0)} gpm",
            ),
            Modules.Survey.id to TileSummary(
                r.survey.tvdProjected, 1, "ft",
                "TVD at ${fmt(d.tvdTargetMd, 0)} ft MD",
            ),
        )
    }

    CompositionLocalProvider(LocalSharedEntry provides vm.sharedEntry) {
        Box(Modifier.fillMaxSize().background(c.background)) {
            val insets = WindowInsets.statusBars.asPaddingValues()
            val bottom = WindowInsets.navigationBars.asPaddingValues()
            val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
            // No spacing between items: the rows of one group are separate items that must touch, so every item brings
            // its own gap above it. A group built as one item is composed whole in the frame it scrolls into view, and
            // on a 120 Hz display that frame is dropped.
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                state = grid,
                contentPadding = PaddingValues(
                    start = Dimens.screenPadding, end = Dimens.screenPadding,
                    top = insets.calculateTopPadding() + 8.dp, bottom = bottom.calculateBottomPadding() + 28.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = full, key = "header", contentType = "header") {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("DrillCalc", style = AppType.largeTitle, color = c.label)
                            Row { WellSwitcher(vm.wellName) { wellsOpen = true } }
                            Text(
                                "${fmtInches(d.holeSize)} hole · ${fmt(d.holeMd, 0)} ft MD · ${fmt(d.mudWeight, 1)} ppg ${d.mudType.label}",
                                style = AppType.subhead, color = c.secondaryLabel,
                            )
                        }
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(c.fill)
                                .pressable { menu = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.MoreHoriz, "More", tint = c.accent)
                        }
                    }
                }
                item(span = full, key = "search", contentType = "search") {
                    SearchField(query, { query = it }, searchFocus, Modifier.padding(top = 18.dp))
                }
                if (!searching) {
                    item(span = full, key = "operations", contentType = "operations") {
                        OperationChips(operation, { operation = it }, Modifier.padding(top = 12.dp))
                    }
                }
                val shown = operations.firstOrNull { it.label == operation }
                when {
                    searching -> {
                        val hits = searchHits(query, d)
                        items(hits, key = { "hit-" + it.module.id }, span = { GridItemSpan(maxLineSpan) }, contentType = { "row" }) { hit ->
                            Box(Modifier.padding(top = 12.dp)) {
                                ModuleRow(hit.module, RoundedCornerShape(Dimens.groupRadius), hit.blurb) { open(hit.opens, entry = hit.module.id) }
                            }
                        }
                        if (hits.isEmpty()) item(span = full, key = "nohits") {
                            Text("No calculator matches “${query.trim()}”.", style = AppType.subhead, color = c.secondaryLabel, modifier = Modifier.padding(top = 12.dp).padding(8.dp))
                        }
                    }
                    shown == null -> {
                        item(span = full, key = "well", contentType = "well") {
                            Box(Modifier.padding(top = 12.dp).entrance(0, playIntro)) { WellHeroCard(vm) { open(Modules.Well.id) } }
                        }
                        item(span = full, key = "control", contentType = "control") {
                            Box(Modifier.padding(top = 12.dp).entrance(1, playIntro)) { WellControlCard(vm) { open(Modules.Control.id) } }
                        }
                        val favourites = vm.favourites.mapNotNull { Modules.byId(it) }
                        val recents = vm.recents.filter { it !in vm.favourites }.take(RECENTS_SHOWN).mapNotNull { Modules.byId(it) }
                        entryRows("Favourites", FAVOURITE_KEYS, favourites, d, playIntro) { id, from -> open(id, from) }
                        entryRows("Recent", RECENT_KEYS, recents, d, playIntro) { id, from -> open(id, from) }
                        item(span = full, key = "calcs", contentType = "group") { GroupHeader("Essentials") }
                        items(Modules.grid, key = { it.id }, contentType = { "tile" }) { spec ->
                            Box(Modifier.padding(top = 12.dp).entrance(Modules.grid.indexOf(spec) + 2, playIntro)) {
                                ModuleTile(spec, summaries.getValue(spec.id)) { open(spec.id) }
                            }
                        }
                        Groups.all.forEach { group ->
                            entryRows(group, "", Modules.homeSheets.filter { it.first == group }.map { it.second }, d, false) { id, from -> open(id, from) }
                        }
                    }
                    else -> {
                        if (shown.wellControl) item(span = full, key = "control", contentType = "control") {
                            Box(Modifier.padding(top = 12.dp)) { WellControlCard(vm) { open(Modules.Control.id) } }
                        }
                        items(shown.essentials, key = { it.id }, contentType = { "tile" }) { spec ->
                            Box(Modifier.padding(top = 12.dp)) { ModuleTile(spec, summaries.getValue(spec.id)) { open(spec.id) } }
                        }
                        shown.group?.let { group ->
                            entryRows(group, "", Modules.homeSheets.filter { it.first == group }.map { it.second }, d, false) { id, from -> open(id, from) }
                        }
                    }
                }
                item(span = full, key = "footer", contentType = "footer") {
                    Text(
                        "Every result is recalculated live from your inputs by the workbook's own formulas " +
                            "(ALL_IN_1_KILL_SHEET.xlsx). Blue boxes are inputs; tap ⓘ on any calculator for details.",
                        style = AppType.footnote, color = c.tertiaryLabel,
                        modifier = Modifier.padding(top = 12.dp).padding(horizontal = 6.dp, vertical = 10.dp),
                    )
                }
            }

            // compact bar that appears once the large title scrolls away; its button brings the search field back
            val barAlpha by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, label = "bar")
            Column(Modifier.fillMaxWidth().graphicsLayer { alpha = barAlpha }.background(c.background)) {
                Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(44.dp)) {
                    Text("DrillCalc", style = AppType.headline, color = c.label, modifier = Modifier.align(Alignment.Center))
                    // Composed only while the bar shows: an unseen button here would take taps meant for the header.
                    if (scrolled) {
                        Box(
                            Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 8.dp)
                                .pressable(scaleDown = 0.9f) {
                                    scope.launch {
                                        grid.animateScrollToItem(0)
                                        // The field is on screen again by now; if it is not, the list is still at the top.
                                        runCatching { searchFocus.requestFocus() }
                                    }
                                }
                                .padding(8.dp),
                        ) {
                            Icon(Icons.Rounded.Search, "Search calculators", tint = c.accent, modifier = Modifier.size(24.dp))
                        }
                    }
                }
                Hairline()
            }
        }
    }

    if (menu) {
        ModalBottomSheet(onDismissRequest = { menu = false }, containerColor = c.background) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("DrillCalc", style = AppType.title2, color = c.label)
                Text(
                    "A pocket version of the ALL IN 1 KILL SHEET workbook. Every sheet is a calculator that runs the workbook's " +
                        "own formulas. Inputs are saved on this device.",
                    style = AppType.subhead, color = c.secondaryLabel,
                )
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.card).padding(16.dp)) {
                    Text("Appearance", style = AppType.body, color = c.label)
                    Spacer(Modifier.height(10.dp))
                    SegmentedControl(
                        ThemeMode.entries.map { it.label }, vm.themeMode.ordinal,
                        { vm.chooseTheme(ThemeMode.entries[it]) }, Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Auto follows the phone's light or dark setting.", style = AppType.footnote, color = c.secondaryLabel)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("12.7", style = AppType.numberBody.copy(fontWeight = FontWeight.Medium), color = c.accent, modifier = Modifier.inputBox(false))
                    Text("Blue boxes are inputs — tap to edit. Everything else is calculated.", style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 12.dp).weight(1f))
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.card)
                        .pressable { confirmReset = true }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.RestartAlt, null, tint = c.red)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Reset to workbook values", style = AppType.body, color = c.red)
                        Text("Restore every input of ${vm.wellName} to the Excel file", style = AppType.footnote, color = c.secondaryLabel)
                    }
                }
            }
        }
    }
    if (wellsOpen) WellsSheet(vm) { wellsOpen = false }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset all inputs?", style = AppType.headline) },
            text = { Text("The inputs of ${vm.wellName} will be replaced with the values from the workbook. Your other wells are not changed.", style = AppType.subhead) },
            confirmButton = {
                TextButton(onClick = {
                    haptics.heavy()
                    vm.resetToWorkbook()
                    confirmReset = false
                    menu = false
                }) { Text("Reset", color = c.red, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel", color = c.accent) } },
            containerColor = c.card,
        )
    }
}

private const val RECENTS_SHOWN = 4
private const val FAVOURITE_KEYS = "fav-"
private const val RECENT_KEYS = "recent-"

/**
 * A header and its rows, each row an item of its own so the list builds them a few at a time as they scroll into
 * view. The rows touch and share one rounded card: the first has the top corners, the last the bottom ones.
 */
private fun LazyGridScope.entryRows(
    title: String,
    keyPrefix: String,
    entries: List<ModuleSpec>,
    d: WellData,
    playIntro: Boolean,
    open: (String, String) -> Unit,
) {
    if (entries.isEmpty()) return
    item(span = { GridItemSpan(maxLineSpan) }, key = "$keyPrefix$title-header", contentType = "group") { GroupHeader(title) }
    items(entries.size, key = { "${keyPrefix}row-${entries[it].id}" }, span = { GridItemSpan(maxLineSpan) }, contentType = { "row" }) { i ->
        val m = entries[i]
        val top = if (i == 0) Dimens.tileRadius else 0.dp
        val bottom = if (i == entries.lastIndex) Dimens.tileRadius else 0.dp
        val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
        Column(
            Modifier
                .padding(top = if (i == 0) 12.dp else 0.dp)
                .then(if (playIntro) Modifier.entrance(2, true) else Modifier)
                .clip(shape)
                .background(Theme.colors.card),
        ) {
            if (i > 0) Hairline(Modifier.padding(start = 62.dp))
            ModuleRow(m, shape, blurbFor(m, d), keyPrefix) { open(m.id, keyPrefix) }
        }
    }
}

/** A way of narrowing Home to one kind of work: a group of sheet calculators and the Essentials that go with it. */
private class Operation(val label: String, val group: String?, val essentials: List<ModuleSpec>, val wellControl: Boolean = false)

private val operations = listOf(
    Operation("Well control", Groups.WELL_CONTROL, listOf(Modules.Krp), wellControl = true),
    Operation("Hydraulics", Groups.HYDRAULICS, listOf(Modules.Pumps, Modules.Circulation)),
    Operation("Mud", Groups.MUD, listOf(Modules.Mud, Modules.Loss)),
    Operation("Cementing", Groups.CEMENTING, emptyList()),
    Operation("Casing", Groups.CASING, emptyList()),
    Operation("Drill string", null, listOf(Modules.DrillString, Modules.Weights, Modules.Bsr)),
    Operation("Fishing", Groups.STUCK_PIPE, listOf(Modules.Jar)),
    Operation("Reference", Groups.TOOLS, listOf(Modules.Survey)),
)

/** One chip per operation, and "All". Choosing the chip that is on goes back to All. */
@Composable
private fun OperationChips(selected: String?, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (listOf<String?>(null) + operations.map { it.label }).forEach { label ->
            val on = label == selected
            Text(
                label ?: "All",
                style = AppType.subhead.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                color = if (on) Color.White else c.label,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) c.accent else c.fill)
                    .clickable {
                        haptics.tick()
                        onSelect(if (on) null else label)
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun GroupHeader(title: String) {
    Text(
        title.uppercase(), style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold),
        color = Theme.colors.secondaryLabel, modifier = Modifier.padding(start = 4.dp, top = 22.dp),
    )
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, focus: FocusRequester, modifier: Modifier = Modifier) {
    val c = Theme.colors
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(c.fill).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text("Search calculators", style = AppType.body, color = c.secondaryLabel)
            BasicTextField(
                value = query,
                onValueChange = { onChange(it.take(40)) },
                singleLine = true,
                textStyle = AppType.body.copy(color = c.label),
                cursorBrush = SolidColor(c.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        if (query.isNotEmpty()) {
            Icon(Icons.Rounded.Cancel, "Clear", tint = c.secondaryLabel, modifier = Modifier.size(20.dp).pressable(scaleDown = 0.85f) { onChange("") })
        }
    }
}

/** What a home row says under its title: the kill sheet says which sheet the well data calls for. */
private fun blurbFor(m: ModuleSpec, d: WellData): String = if (m.id == KillSheet.ENTRY_ID) killSheetReason(d) else m.blurb

/** A search result: the row, the line under its title, and the calculator it opens. */
private data class Hit(val module: ModuleSpec, val blurb: String, val opens: String)

/**
 * Calculators whose title and description between them hold every word typed. The sheets of a family share one
 * row: the family's own words find it and open it as Home would, while a word only one of its sheets has
 * ("deviated", "stab-in") opens that sheet and says which under the title.
 */
private fun searchHits(query: String, d: WellData): List<Hit> {
    val words = query.trim().split(Regex("\\s+"))
    fun matches(title: String, blurb: String) = words.all { title.contains(it, ignoreCase = true) || blurb.contains(it, ignoreCase = true) }
    return (Modules.all + Modules.homeSheets.map { it.second }).mapNotNull { m ->
        val family = Families.byId(m.id)
        when {
            family == null -> Hit(m, m.blurb, m.id).takeIf { matches(m.title, m.blurb) }
            matches(m.title, m.blurb) -> Hit(m, blurbFor(m, d), m.id)
            else -> {
                // The sheet the well calls for first, so "kill mud" on a deviated well opens the deviated sheet.
                val suggested = family.suggest?.invoke(d)
                family.variants.sortedByDescending { it.id == suggested }.firstNotNullOfOrNull { v ->
                    SheetSpecs.byId(v.id)?.takeIf { matches(it.title, it.blurb) }?.let { Hit(m, it.title, v.id) }
                }
            }
        }
    }
}

/** A calculator as a list row: icon, title and one line of description. */
@Composable
private fun ModuleRow(m: ModuleSpec, shape: androidx.compose.ui.graphics.Shape, blurb: String = m.blurb, keyPrefix: String = "", onOpen: () -> Unit) {
    val c = Theme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(scaleDown = 0.985f, onClick = onOpen)
            .sharedCard(keyPrefix + m.id, shape)
            .clip(shape)
            .background(c.card)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModuleIcon(m.icon, m.tintOf(c), 34.dp, Modifier.sharedPiece("icon", keyPrefix + m.id))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = AppType.body.copy(fontWeight = FontWeight.Medium), color = c.label, maxLines = 1, modifier = Modifier.sharedPiece("title", keyPrefix + m.id))
            Text(blurb, style = AppType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
    }
}

/** Staggered spring entrance for home cards (plays once per app session). */
@Composable
private fun Modifier.entrance(index: Int, play: Boolean): Modifier {
    val anim = remember { Animatable(if (play) 0f else 1f) }
    val density = LocalDensity.current
    LaunchedEffect(Unit) {
        if (play) {
            delay(45L * index)
            anim.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 200f))
        }
    }
    val dy = with(density) { 48.dp.toPx() }
    return this.graphicsLayer {
        val v = anim.value
        alpha = v.coerceIn(0f, 1f)
        translationY = (1f - v) * dy
        val s = 0.94f + 0.06f * v
        scaleX = s
        scaleY = s
    }
}

@Composable
private fun ModuleTile(spec: ModuleSpec, s: TileSummary, onOpen: () -> Unit) {
    val c = Theme.colors
    val tint = spec.tintOf(c)
    val shape = RoundedCornerShape(Dimens.tileRadius)
    Column(
        Modifier
            .fillMaxWidth()
            .pressable(onClick = onOpen)
            .sharedCard(spec.id, shape)
            .clip(shape)
            .background(c.card)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ModuleIcon(spec.icon, tint, 34.dp, Modifier.sharedPiece("icon", spec.id))
            Spacer(Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(spec.title, style = AppType.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.label, maxLines = 1, modifier = Modifier.sharedPiece("title", spec.id))
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            val text = s.text ?: fmt(s.value, s.decimals)
            AnimatedNumber(s.value, s.decimals, AppType.numberTile, color = s.valueColor ?: c.label, text = text)
            if (s.unit.isNotEmpty() && text != DASH) {
                Text(s.unit, style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
            }
        }
        Text(s.caption, style = AppType.caption, color = c.secondaryLabel, maxLines = 1)
    }
}

@Composable
private fun WellHeroCard(vm: AppViewModel, onOpen: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val spec = Modules.Well
    val shape = RoundedCornerShape(Dimens.tileRadius)
    Row(
        Modifier
            .fillMaxWidth()
            .height(236.dp)
            .pressable(scaleDown = 0.98f, onClick = onOpen)
            .sharedCard(spec.id, shape)
            .clip(shape)
            .background(c.card),
    ) {
        WellboreSchematic(d, r, Modifier.width(112.dp).fillMaxHeight(), flow = true, flowSpeed = 0.6f, labels = false)
        Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModuleIcon(spec.icon, spec.tintOf(c), 26.dp, Modifier.sharedPiece("icon", spec.id))
                Spacer(Modifier.width(8.dp))
                Text(spec.title, style = AppType.headline, color = c.label, modifier = Modifier.sharedPiece("title", spec.id).weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
            }
            Row {
                StatTile("Mud weight", d.mudWeight, 1, "ppg", Modifier.weight(1f))
                StatTile("SG", r.well.mudSg, 2, "", Modifier.weight(1f))
            }
            Row {
                StatTile("Hole MD", d.holeMd, 0, "ft", Modifier.weight(1f))
                StatTile("TVD", d.holeTvd, 0, "ft", Modifier.weight(1f))
            }
            Row {
                StatTile("Present BHP", r.well.presentBhp, 0, "psi", Modifier.weight(1f))
                StatTile("Annulus", r.annulus.totalVolume, 0, "bbl", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("${fmtInches(d.casingOd)} ${d.casingGrade}".trim(), c.steel)
                Pill(d.config.label, c.brown)
                if (!r.annulus.geometryOk || !r.annulus.configOk) Pill("Check geometry", c.red, filled = true)
            }
        }
    }
}

@Composable
private fun WellControlCard(vm: AppViewModel, onOpen: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val w = vm.results.wellControl
    val spec = Modules.Control
    val tint = spec.tintOf(c)
    val shape = RoundedCornerShape(Dimens.tileRadius)
    val sicpOverMaasp = d.sicp > w.maasp
    Column(
        Modifier
            .fillMaxWidth()
            .pressable(scaleDown = 0.98f, onClick = onOpen)
            .sharedCard(spec.id, shape)
            .clip(shape)
            .background(c.card)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ModuleIcon(spec.icon, tint, 26.dp, Modifier.sharedPiece("icon", spec.id))
            Spacer(Modifier.width(8.dp))
            Text(spec.title, style = AppType.headline, color = c.label, modifier = Modifier.sharedPiece("title", spec.id))
            Spacer(Modifier.weight(1f))
            if (sicpOverMaasp) Pill("SICP > MAASP", c.red, filled = true)
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row {
            StatTile("Kill mud", w.kmw, 2, "ppg", Modifier.weight(1f), tint = tint)
            StatTile("ICP", w.icp, 0, "psi", Modifier.weight(1f))
            StatTile("FCP", w.fcp, 0, "psi", Modifier.weight(1f))
            StatTile("MAASP", w.maasp, 0, "psi", Modifier.weight(1f), tint = if (sicpOverMaasp) c.red else null)
        }
    }
}
