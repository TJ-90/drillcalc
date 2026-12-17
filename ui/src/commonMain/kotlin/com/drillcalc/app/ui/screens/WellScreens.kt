package com.drillcalc.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.Card
import com.drillcalc.app.ui.components.Formula
import com.drillcalc.app.ui.components.HeroNumber
import com.drillcalc.app.ui.components.Hint
import com.drillcalc.app.ui.components.InsetGroup
import com.drillcalc.app.ui.components.MenuRow
import com.drillcalc.app.ui.components.OptionalNumberRow
import com.drillcalc.app.ui.components.NumberRow
import com.drillcalc.app.ui.components.SegmentRow
import com.drillcalc.app.ui.components.StatTile
import com.drillcalc.app.ui.components.Status
import com.drillcalc.app.ui.components.StatusRow
import com.drillcalc.app.ui.components.TextFieldRow
import com.drillcalc.app.ui.components.TextRow
import com.drillcalc.app.ui.components.ValueRow
import com.drillcalc.app.ui.components.WarningBox
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.fmtInches
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.viz.KillGraph
import com.drillcalc.app.ui.viz.WellboreSchematic
import com.drillcalc.core.Breakpoint
import com.drillcalc.core.Defaults
import com.drillcalc.core.WellTypes
import com.drillcalc.core.MudType
import com.drillcalc.core.WellboreConfig

private val wellFormulas = listOf(
    Formula("Hole capacity", "Cap = D² ÷ 1029.4   (bbl/ft)", "D = hole size or casing ID in inches."),
    Formula("Mud SG", "SG = MW ÷ 8.33"),
    Formula("Present BHP", "BHP = MW × TVD × 0.052   (psi)"),
    Formula(
        "Annulus zones",
        "Open hole: shoe MD → hole MD (hole size)\nCurrent: top → min(shoe, MD) (string ID)\nParent: → liner top (parent ID)\nOuter: → parent liner top (outer ID)",
        "Open hole switches on once hole MD passes the shoe. Volumes are MD-based, so trajectory does not change them.",
    ),
    Formula(
        "Annulus volume",
        "Σ components Σ zones  overlap(ft) × (ID² − OD²) ÷ 1029.4",
        "Each drill-string component is intersected with each zone, so nested liners are handled without averaging diameters.",
    ),
)

@Composable
fun WellScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    var picker by remember { mutableStateOf<String?>(null) }

    ModuleScreen(Modules.Well, onBack, wellFormulas, subtitle = "Valid changes save automatically and update linked calculators.") {
        Card(padding = 0.dp) {
            Row {
                WellboreSchematic(d, r, Modifier.weight(1f).height(330.dp), flow = true, flowSpeed = 0.8f)
            }
        }
        InsetGroup(header = "Hole") {
            row { NumberRow("Hole size", d.holeSize, { v -> vm.update { it.copy(holeSize = v) } }, "in", positive = true) }
            row { NumberRow("Hole MD", d.holeMd, { v -> vm.update { it.copy(holeMd = v) } }, "ft") }
            row { NumberRow("Hole TVD", d.holeTvd, { v -> vm.update { it.copy(holeTvd = v) } }, "ft") }
        }
        InsetGroup(header = "Drilling mud") {
            row {
                NumberRow("Mud weight", d.mudWeight, { v -> vm.update { it.copy(mudWeight = v) } }, "ppg", sub = "${fmt(r.well.mudSg, 3)} SG")
            }
            row { ValueRow("Buoyancy factor", r.string.buoyancyFactor, 3, sub = "Steel in this mud", emphasis = true) }
            row {
                SegmentRow("Mud type", MudType.entries.map { it.label }, d.mudType.ordinal, { i -> vm.update { it.copy(mudType = MudType.entries[i]) } })
            }
        }
        InsetGroup(header = "Current (innermost) string", footer = "Tap “Choose size” to fill the ID from the workbook's STRING DATA sheet.") {
            row { NumberRow("OD", d.casingOd, { v -> vm.update { it.copy(casingOd = v) } }, "in", sub = fmtInches(d.casingOd), positive = true) }
            row { TextFieldRow("Grade", d.casingGrade, { v -> vm.update { it.copy(casingGrade = v) } }) }
            row { NumberRow("ID", d.casingId, { v -> vm.update { it.copy(casingId = v) } }, "in", positive = true) }
            row { TextRow("Choose size", "Catalogue ›", valueColor = c.accent, onClick = { picker = "current" }) }
            row { NumberRow("Shoe MD", d.shoeMd, { v -> vm.update { it.copy(shoeMd = v) } }, "ft") }
            row { NumberRow("Shoe TVD", d.shoeTvd, { v -> vm.update { it.copy(shoeTvd = v) } }, "ft") }
        }
        InsetGroup(
            header = "Wellbore configuration",
            footer = r.annulus.configMessage,
            footerColor = if (r.annulus.configOk) c.green else c.red,
        ) {
            row {
                SegmentRow(
                    null,
                    listOf("To surface", "Liner in casing", "Liner in liner"),
                    d.config.ordinal,
                    { i -> vm.update { it.copy(config = WellboreConfig.entries[i]) } },
                )
            }
        }
        AnimatedVisibility(
            d.config != WellboreConfig.CASING_TO_SURFACE,
            enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(26.dp)) {
                InsetGroup(header = "Current liner top") {
                    row { NumberRow("Top MD", d.linerTopMd, { v -> vm.update { it.copy(linerTopMd = v) } }, "ft") }
                    row { NumberRow("Top TVD", d.linerTopTvd, { v -> vm.update { it.copy(linerTopTvd = v) } }, "ft") }
                }
                InsetGroup(
                    header = if (d.config == WellboreConfig.LINER_IN_LINER) "Parent liner" else "Parent casing",
                    footer = "Shoe depths are only used for the geometry check — leave 0 if unknown.",
                ) {
                    row { NumberRow("ID", d.parentId, { v -> vm.update { it.copy(parentId = v) } }, "in", positive = true) }
                    row { TextRow("Choose size", "Catalogue ›", valueColor = c.accent, onClick = { picker = "parent" }) }
                    if (d.config == WellboreConfig.LINER_IN_LINER) {
                        row("ptmd") { NumberRow("Top MD", d.parentTopMd, { v -> vm.update { it.copy(parentTopMd = v) } }, "ft") }
                        row("pttvd") { NumberRow("Top TVD", d.parentTopTvd, { v -> vm.update { it.copy(parentTopTvd = v) } }, "ft") }
                    }
                    row("psmd") { NumberRow("Shoe MD", d.parentShoeMd, { v -> vm.update { it.copy(parentShoeMd = v) } }, "ft") }
                    row("pstvd") { NumberRow("Shoe TVD", d.parentShoeTvd, { v -> vm.update { it.copy(parentShoeTvd = v) } }, "ft") }
                }
            }
        }
        AnimatedVisibility(
            d.config == WellboreConfig.LINER_IN_LINER,
            enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically(),
        ) {
            InsetGroup(header = "Outer casing") {
                row { NumberRow("ID", d.outerId, { v -> vm.update { it.copy(outerId = v) } }, "in", positive = true) }
                row { TextRow("Choose size", "Catalogue ›", valueColor = c.accent, onClick = { picker = "outer" }) }
                row { NumberRow("Shoe MD", d.outerShoeMd, { v -> vm.update { it.copy(outerShoeMd = v) } }, "ft") }
                row { NumberRow("Shoe TVD", d.outerShoeTvd, { v -> vm.update { it.copy(outerShoeTvd = v) } }, "ft") }
            }
        }
        val pointNames = when (d.wellType) {
            WellTypes.VERTICAL -> emptyList()
            "S-SHAPED" -> listOf("KOP", "EOB", "SOD", "EOD")
            "BUILD-HOLD-BUILD" -> listOf("KOP1", "EOB1", "SOB2", "EOB2")
            else -> listOf("KOP", "EOB")
        }
        InsetGroup(
            header = "Directional data",
            footer = "Break-points from the survey drive the deviated kill sheet. Hydrostatics use TVD, volumes and strokes use MD.",
        ) {
            row { MenuRow("Well type", WellTypes.all, d.wellType, { it.lowercase().replaceFirstChar(Char::uppercase) }, { v -> vm.update { it.copy(wellType = v) } }) }
            row { NumberRow("Inclination", d.inclination, { v -> vm.update { it.copy(inclination = v) } }, "°") }
            pointNames.forEachIndexed { i, name ->
                fun edit(f: (Breakpoint) -> Breakpoint) = vm.update { w ->
                    w.copy(breakpoints = List(4) { k -> (w.breakpoints.getOrNull(k) ?: Breakpoint()).let { if (k == i) f(it) else it } })
                }
                row("$name-md") { OptionalNumberRow("$name MD", d.breakpoints.getOrNull(i)?.md, { v -> edit { it.copy(md = v) } }, "ft") }
                row("$name-tvd") { OptionalNumberRow("$name TVD", d.breakpoints.getOrNull(i)?.tvd, { v -> edit { it.copy(tvd = v) } }, "ft") }
            }
        }
        InsetGroup(header = "Results") {
            row { ValueRow("Hole capacity", r.well.holeCapacity, 4, "bbl/ft") }
            row { ValueRow("Casing capacity", r.well.casingCapacity, 4, "bbl/ft") }
            row { ValueRow("Present BHP", r.well.presentBhp, 0, "psi", emphasis = true) }
        }
        InsetGroup(header = "Annulus zones", footer = "Used for lag strokes, annular volumes and the kill sheets.") {
            r.annulus.zones.forEachIndexed { i, z ->
                row {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp)
                            .graphicsLayer { alpha = if (z.active && z.length > 0) 1f else 0.4f }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(z.name, style = AppType.body, color = c.label)
                            Text(
                                if (z.active) "${fmt(z.fromMd, 0)} – ${fmt(z.toMd, 0)} ft · ID ${fmt(z.outerId, 3)}″" else "Not active",
                                style = AppType.footnote, color = c.secondaryLabel,
                            )
                        }
                        Text("${fmt(r.annulus.zoneVolumes[i], 1)} bbl", style = AppType.numberBody, color = c.secondaryLabel)
                    }
                }
            }
            row { ValueRow("Total annulus volume", r.annulus.totalVolume, 1, "bbl", emphasis = true) }
            row {
                if (r.annulus.geometryOk) StatusRow("Annulus geometry OK", Status.OK)
                else StatusRow("Check geometry", Status.BAD, "A pipe OD exceeds an ID it passes through")
            }
        }
    }

    when (picker) {
        "current" -> CasingPicker("Current string", d.casingOd, onPick = { s ->
            vm.update { w -> w.copy(casingOd = s.od, casingId = s.id, casingGrade = if (w.casingGrade in s.grades || s.grades.isEmpty()) w.casingGrade else s.grades.first()) }
            picker = null
        }, onDismiss = { picker = null })
        "parent" -> CasingPicker("Parent string", d.parentId + 1, onPick = { s -> vm.update { it.copy(parentId = s.id) }; picker = null }, onDismiss = { picker = null })
        "outer" -> CasingPicker("Outer casing", d.outerId + 1, onPick = { s -> vm.update { it.copy(outerId = s.id) }; picker = null }, onDismiss = { picker = null })
    }
}

private val controlFormulas = listOf(
    Formula("Kill mud weight", "KMW = MW + SIDPP ÷ (0.052 × TVD)", "Ver KILL SHEET B61"),
    Formula("Initial circulating pressure", "ICP = KRP + SIDPP"),
    Formula("Final circulating pressure", "FCP = KMW × KRP ÷ MW"),
    Formula("MAASP", "MAASP = (LOT EMW − MW) × 0.052 × shoe TVD"),
    Formula("LOT / FIT test pressure", "P = (LOT EMW − test MW) × 0.052 × shoe TVD"),
    Formula("Formation pressure", "Pf = MW × 0.052 × TVD + SIDPP"),
    Formula("Step-down", "(ICP − FCP) × 100 ÷ string strokes   (psi / 100 stk)", "Linear schedule for a vertical well. Use the workbook's Dev / Liner kill sheets for deviated or liner wells."),
    Formula("Pit gain", "m³ = bbl × 159.59 ÷ 1000"),
)

@Composable
internal fun KickReadings(vm: AppViewModel) {
    val d = vm.data
    val pump = Defaults.pumpNames[d.killPump]
    val rate = fmt(vm.results.killRate.killScrSpm, 0)
    val address = vm.scrAddress
    val sidpp = remember { FocusRequester() }
    val sicp = remember { FocusRequester() }
    val pitGain = remember { FocusRequester() }
    val scr = remember { FocusRequester() }
    InsetGroup(
        header = "Kick data",
        footer = "SIDPP, SICP, pit gain and SCR pressure are not saved when the app closes. Enter them for each kick.",
    ) {
        row {
            OptionalNumberRow(
                "SIDPP", vm.reading("D11"), { vm.setReading("D11", it) }, "psi", linked = true,
                focusRequester = sidpp, nextFocus = sicp,
            )
        }
        row {
            OptionalNumberRow(
                "SICP", vm.reading("D12"), { vm.setReading("D12", it) }, "psi", linked = true,
                focusRequester = sicp, nextFocus = pitGain,
            )
        }
        row {
            val gain = vm.reading("D13")
            OptionalNumberRow(
                "Pit gain", gain, { vm.setReading("D13", it) }, "bbl",
                sub = gain?.let { "${fmt(vm.results.wellControl.pitGainM3, 2)} m³" }, linked = true,
                focusRequester = pitGain, nextFocus = scr,
            )
        }
        row(address) {
            OptionalNumberRow(
                "SCR pressure · $pump at $rate spm", vm.reading(address), { vm.setReading(address, it) }, "psi",
                linked = true, focusRequester = scr,
            )
        }
    }
    if (vm.scrAmbiguous) {
        WarningBox("More than one SCR row uses $rate spm. Set distinct rates in Kill Rate.", stop = true, modifier = Modifier.padding(horizontal = 16.dp))
    } else if (!vm.kickReady) {
        Hint("Enter SIDPP, SICP, pit gain and SCR pressure to compute the kill pressures.", Modifier.padding(horizontal = 16.dp))
    }
}

@Composable
fun WellControlScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val w = r.wellControl
    val tint = Modules.Control.tintOf(c)
    val pump = Defaults.pumpNames.getOrElse(d.killPump) { "" }

    ModuleScreen(Modules.Control, onBack, controlFormulas, subtitle = "Kick data summary for a vertical well") {
        val aboveLimit = vm.reading("D12")?.let { it > w.maasp } == true
        if (d.mudWeight >= d.lotEmw) WarningBox("Mud weight ≥ LOT/FIT. No margin left at the shoe.", true, Modifier.padding(horizontal = 16.dp))
        if (aboveLimit) WarningBox("SICP exceeds MAASP. ${fmt(d.sicp, 0)} psi vs ${fmt(w.maasp, 0)} psi.", true, Modifier.padding(horizontal = 16.dp))
        KickReadings(vm)
        Card {
            if (vm.kickReady) {
                HeroNumber("Kill mud weight", w.kmw, 2, "ppg", tint, caption = "${fmt(w.kmwSg, 3)} SG · from ${fmt(d.mudWeight, 2)} ppg")
                Spacer(Modifier.height(14.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.kickReady) {
                    StatTile("ICP", w.icp, 0, "psi", Modifier.weight(1f))
                    StatTile("FCP", w.fcp, 0, "psi", Modifier.weight(1f))
                }
                StatTile("MAASP", w.maasp, 0, "psi", Modifier.weight(1f), tint = if (aboveLimit) c.red else null)
            }
        }
        InsetGroup(header = "Formation strength") {
            row { NumberRow("LOT / FIT (EMW)", d.lotEmw, { v -> vm.update { it.copy(lotEmw = v) } }, "ppg", sub = "${fmt(r.well.lotSg, 3)} SG") }
            row { NumberRow("Mud weight during test", d.lotMudWeight, { v -> vm.update { it.copy(lotMudWeight = v) } }, "ppg", sub = "${fmt(r.well.lotMudSg, 3)} SG") }
            row { ValueRow("Test pressure", w.testPressure, 0, "psi") }
        }
        InsetGroup(header = "Shared well data", footer = "Edit these in Well & Hole, Mud Pumps or Kill Rate — they're linked.") {
            row { NumberRow("Mud weight", d.mudWeight, { v -> vm.update { it.copy(mudWeight = v) } }, "ppg", linked = true) }
            row { NumberRow("Hole TVD", d.holeTvd, { v -> vm.update { it.copy(holeTvd = v) } }, "ft", linked = true) }
            row { NumberRow("Shoe TVD", d.shoeTvd, { v -> vm.update { it.copy(shoeTvd = v) } }, "ft", linked = true) }
            row { ValueRow("KRP ($pump @ ${fmt(r.killRate.killScrSpm, 0)} spm)", r.killRate.killKrp.takeIf { !vm.scrAmbiguous && vm.reading(vm.scrAddress) != null }, 0, "psi") }
        }
        InsetGroup(header = "Pressures") {
            row { ValueRow("Hydrostatic (present BHP)", w.hydrostatic, 0, "psi") }
            if (vm.kickReady) {
                row { ValueRow("Formation pressure", w.formationPressure, 0, "psi", emphasis = true) }
                row { ValueRow("ICP", w.icp, 0, "psi", emphasis = true) }
                row { ValueRow("FCP", w.fcp, 0, "psi", emphasis = true) }
                row { ValueRow("ICP − FCP", if (w.icp != null && w.fcp != null) w.icp!! - w.fcp!! else null, 0, "psi") }
            }
            row { ValueRow("String strokes", w.stringStrokes, 0, "stk") }
            if (vm.kickReady) row { ValueRow("Step-down per 100 stk", w.stepDownPer100, 1, "psi") }
        }
        val icp = w.icp
        val fcp = w.fcp
        val strokes = w.stringStrokes
        if (vm.kickReady && icp != null && fcp != null && strokes != null && strokes > 0) {
            Column {
                Text(
                    "Drill-pipe schedule · vertical well",
                    style = AppType.footnote, color = c.secondaryLabel,
                    modifier = Modifier.padding(start = 32.dp, bottom = 7.dp),
                )
                Card {
                    KillGraph(icp, fcp, strokes, tint, Modifier.fillMaxWidth().height(200.dp))
                }
            }
        }
    }
}
