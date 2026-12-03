package com.drillcalc.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.AnimatedNumber
import com.drillcalc.app.ui.components.DASH
import com.drillcalc.app.ui.components.Hairline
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
import com.drillcalc.core.KillSheet
import com.drillcalc.core.WellData
import com.drillcalc.core.spec.Groups
import com.drillcalc.core.spec.SheetSpecs
import kotlinx.coroutines.delay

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
    // A row in Favourites or Recent has the shared-element keys of its own [from] prefix; every other row uses the plain ones.
    fun open(id: String, from: String = "") {
        vm.tappedFrom = from
        onOpen(id)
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

    Box(Modifier.fillMaxSize().background(c.background)) {
        val insets = WindowInsets.statusBars.asPaddingValues()
        val bottom = WindowInsets.navigationBars.asPaddingValues()
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = grid,
            contentPadding = PaddingValues(
                start = Dimens.screenPadding, end = Dimens.screenPadding,
                top = insets.calculateTopPadding() + 8.dp, bottom = bottom.calculateBottomPadding() + 28.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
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
            item(span = { GridItemSpan(maxLineSpan) }, key = "search") {
                SearchField(query, { query = it }, Modifier.padding(top = 6.dp))
            }
            if (!searching) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "well") {
                    Box(Modifier.entrance(0, playIntro)) { WellHeroCard(vm) { open(Modules.Well.id) } }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "control") {
                    Box(Modifier.entrance(1, playIntro)) { WellControlCard(vm) { open(Modules.Control.id) } }
                }
            }
            if (searching) {
                val hits = searchHits(query, d)
                items(hits, key = { "hit-" + it.module.id }, span = { GridItemSpan(maxLineSpan) }) { hit ->
                    ModuleRow(hit.module, RoundedCornerShape(Dimens.groupRadius), hit.blurb) { open(hit.opens) }
                }
                if (hits.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "nohits") {
                    Text("No calculator matches “${query.trim()}”.", style = AppType.subhead, color = c.secondaryLabel, modifier = Modifier.padding(8.dp))
                }
            } else {
                val favourites = vm.favourites.mapNotNull { Modules.byId(it) }
                val recents = vm.recents.filter { it !in vm.favourites }.take(RECENTS_SHOWN).mapNotNull { Modules.byId(it) }
                shortcutSection("Favourites", FAVOURITE_KEYS, favourites, d, playIntro) { id, from -> open(id, from) }
                shortcutSection("Recent", RECENT_KEYS, recents, d, playIntro) { id, from -> open(id, from) }
                item(span = { GridItemSpan(maxLineSpan) }, key = "calcs") {
                    GroupHeader("Essentials")
                }
                items(Modules.grid, key = { it.id }) { spec ->
                    val index = Modules.grid.indexOf(spec) + 2
                    val s = summaries.getValue(spec.id)
                    Box(Modifier.entrance(index, playIntro)) {
                        ModuleTile(spec, s) { open(spec.id) }
                    }
                }
                Groups.all.forEach { group ->
                    val members = Modules.homeSheets.filter { it.first == group }.map { it.second }
                    if (members.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "group-$group") { GroupHeader(group) }
                        item(span = { GridItemSpan(maxLineSpan) }, key = "members-$group") {
                            Column(Modifier.clip(RoundedCornerShape(Dimens.tileRadius)).background(c.card)) {
                                members.forEachIndexed { i, m ->
                                    if (i > 0) Hairline(Modifier.padding(start = 62.dp))
                                    ModuleRow(m, RoundedCornerShape(0.dp), blurbFor(m, d)) { open(opensFor(m, d)) }
                                }
                            }
                        }
                    }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }, key = "footer") {
                Text(
                    "Every result is recalculated live from your inputs by the workbook's own formulas " +
                        "(ALL_IN_1_KILL_SHEET.xlsx). Blue boxes are inputs; tap ⓘ on any calculator for details.",
                    style = AppType.footnote, color = c.tertiaryLabel,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                )
            }
        }

        // compact bar that appears once the large title scrolls away
        val barAlpha by androidx.compose.animation.core.animateFloatAsState(if (scrolled) 1f else 0f, label = "bar")
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = barAlpha }.background(c.background.copy(alpha = 0.96f))) {
            Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(44.dp), contentAlignment = Alignment.Center) {
                Text("DrillCalc", style = AppType.headline, color = c.label)
            }
            Hairline()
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

/** A header and one grouped list of rows, shown only when there is something in it. */
private fun LazyGridScope.shortcutSection(
    title: String,
    keyPrefix: String,
    entries: List<ModuleSpec>,
    d: WellData,
    playIntro: Boolean,
    open: (String, String) -> Unit,
) {
    if (entries.isEmpty()) return
    item(span = { GridItemSpan(maxLineSpan) }, key = "$title-header") { GroupHeader(title) }
    item(span = { GridItemSpan(maxLineSpan) }, key = "$title-rows") {
        Column(Modifier.entrance(2, playIntro).clip(RoundedCornerShape(Dimens.tileRadius)).background(Theme.colors.card)) {
            entries.forEachIndexed { i, m ->
                if (i > 0) Hairline(Modifier.padding(start = 62.dp))
                ModuleRow(m, RoundedCornerShape(0.dp), blurbFor(m, d), keyPrefix) { open(opensFor(m, d), keyPrefix) }
            }
        }
    }
}

@Composable
private fun GroupHeader(title: String) {
    Text(
        title.uppercase(), style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold),
        color = Theme.colors.secondaryLabel, modifier = Modifier.padding(start = 4.dp, top = 10.dp),
    )
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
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
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Icon(Icons.Rounded.Cancel, "Clear", tint = c.secondaryLabel, modifier = Modifier.size(20.dp).pressable(scaleDown = 0.85f) { onChange("") })
        }
    }
}

/** The calculator a home row opens: the kill sheet entry opens whichever kill sheet the well data calls for. */
private fun opensFor(m: ModuleSpec, d: WellData): String = if (m.id == KillSheet.ENTRY_ID) KillSheet.pick(d).id else m.id

private fun blurbFor(m: ModuleSpec, d: WellData): String = if (m.id == KillSheet.ENTRY_ID) killSheetReason(d) else m.blurb

/** A search result: the row, the line under its title, and the calculator it opens. */
private data class Hit(val module: ModuleSpec, val blurb: String, val opens: String)

/**
 * Calculators whose title and description between them hold every word typed. The three kill sheets share one
 * row: "kill" finds it and opens the sheet the well calls for, while "deviated" or "liner kill" opens that sheet.
 */
private fun searchHits(query: String, d: WellData): List<Hit> {
    val words = query.trim().split(Regex("\\s+"))
    fun matches(title: String, blurb: String) = words.all { title.contains(it, ignoreCase = true) || blurb.contains(it, ignoreCase = true) }
    val variants = KillSheet.entries.mapNotNull { k -> SheetSpecs.byId(k.id)?.takeIf { matches(it.title, it.blurb) }?.let { k to it } }
    return (Modules.all + Modules.homeSheets.map { it.second }).mapNotNull { m ->
        when {
            m.id != KillSheet.ENTRY_ID -> Hit(m, m.blurb, m.id).takeIf { matches(m.title, m.blurb) }
            matches(m.title, m.blurb) -> Hit(m, killSheetReason(d), KillSheet.pick(d).id)
            variants.isEmpty() -> null
            else -> {
                val (kill, spec) = variants.firstOrNull { it.first == KillSheet.pick(d) } ?: variants.first()
                Hit(m, spec.blurb, kill.id)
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
        ModuleIcon(m.icon, m.tintOf(c), 34.dp, Modifier.sharedPiece("icon-$keyPrefix${m.id}"))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(m.title, style = AppType.body.copy(fontWeight = FontWeight.Medium), color = c.label, maxLines = 1, modifier = Modifier.sharedPiece("title-$keyPrefix${m.id}"))
            Text(blurb, style = AppType.footnote, color = c.secondaryLabel, maxLines = 1)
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
            ModuleIcon(spec.icon, tint, 34.dp, Modifier.sharedPiece("icon-${spec.id}"))
            Spacer(Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.tertiaryLabel, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(spec.title, style = AppType.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.label, maxLines = 1, modifier = Modifier.sharedPiece("title-${spec.id}"))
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
                ModuleIcon(spec.icon, spec.tintOf(c), 26.dp, Modifier.sharedPiece("icon-${spec.id}"))
                Spacer(Modifier.width(8.dp))
                Text(spec.title, style = AppType.headline, color = c.label, modifier = Modifier.sharedPiece("title-${spec.id}").weight(1f))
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
            ModuleIcon(spec.icon, tint, 26.dp, Modifier.sharedPiece("icon-${spec.id}"))
            Spacer(Modifier.width(8.dp))
            Text(spec.title, style = AppType.headline, color = c.label, modifier = Modifier.sharedPiece("title-${spec.id}"))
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
