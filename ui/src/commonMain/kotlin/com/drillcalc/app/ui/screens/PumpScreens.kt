package com.drillcalc.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.AnimatedNumber
import com.drillcalc.app.ui.components.Card
import com.drillcalc.app.ui.components.Formula
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.HeroNumber
import com.drillcalc.app.ui.components.Hint
import com.drillcalc.app.ui.components.InsetGroup
import com.drillcalc.app.ui.components.NumberField
import com.drillcalc.app.ui.components.NumberRow
import com.drillcalc.app.ui.components.OptionalNumberField
import com.drillcalc.app.ui.components.Pill
import com.drillcalc.app.ui.components.SegmentRow
import com.drillcalc.app.ui.components.SegmentedControl
import com.drillcalc.app.ui.components.StatTile
import com.drillcalc.app.ui.components.Status
import com.drillcalc.app.ui.components.StatusRow
import com.drillcalc.app.ui.components.StepperRow
import com.drillcalc.app.ui.components.TextRow
import com.drillcalc.app.ui.components.ValueRow
import com.drillcalc.app.ui.components.WarningBox
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.fmtInches
import com.drillcalc.app.ui.components.fmtMinutes
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.viz.KrpChart
import com.drillcalc.app.ui.viz.PumpAnimation
import com.drillcalc.app.ui.viz.WellboreSchematic
import com.drillcalc.core.Defaults
import com.drillcalc.core.Pump
import com.drillcalc.core.PumpAction

// ================================================================== Mud pumps

private val pumpFormulas = listOf(
    Formula(
        "Displacement",
        "bbl/stk = (π/4) × n × L × A ÷ (231 × 42) × eff\nA = D²            single-acting\nA = 2D² − d²     double-acting",
        "n = pistons, L = stroke (in), D = liner (in), d = rod (in), eff = volumetric efficiency.",
    ),
    Formula("Gallons per stroke", "gal/stk = bbl/stk × 42"),
    Formula("Flow rate", "GPM = gal/stk × SPM"),
)

@Composable
fun PumpsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val tint = Modules.Pumps.tintOf(c)
    val focus = LocalFocusManager.current
    var sel by rememberSaveable { mutableIntStateOf(d.killPump.coerceIn(0, 2)) }
    val p = d.pumps.getOrElse(sel) { Pump() }
    val out = r.pumps.getOrNull(sel)
    fun edit(f: (Pump) -> Pump) = vm.update { w -> w.copy(pumps = w.pumps.mapIndexed { i, x -> if (i == sel) f(x) else x }) }

    ModuleScreen(Modules.Pumps, onBack, pumpFormulas) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SegmentedControl(Defaults.pumpNames, sel, { focus.clearFocus(); sel = it }, Modifier.fillMaxWidth())
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Defaults.pumpNames[sel], style = AppType.headline, color = c.label)
                Spacer(Modifier.width(8.dp))
                if (sel == d.killPump) Pill("In use", tint, filled = true)
                Spacer(Modifier.weight(1f))
                Text(
                    "${p.pistons}-cyl · ${p.action.label.lowercase()} acting",
                    style = AppType.footnote, color = c.secondaryLabel,
                )
            }
            Spacer(Modifier.height(12.dp))
            PumpAnimation(p, d.drillingSpm, tint, Modifier.fillMaxWidth().height(140.dp))
            Spacer(Modifier.height(14.dp))
            HeroNumber(
                "Displacement", out?.bblPerStroke, 4, "bbl/stk", tint,
                caption = "${fmt(out?.galPerStroke, 3)} gal/stk · ${fmt(out?.galPerStroke?.let { it * d.drillingSpm }, 0)} gpm at ${fmt(d.drillingSpm, 0)} spm",
            )
        }
        InsetGroup(header = "Fluid end") {
            row { StepperRow("Pistons", p.pistons, { n -> edit { it.copy(pistons = n) } }, 1, 10, sub = "3 = triplex, 5 = quintuplex") }
            row { SegmentRow("Action", listOf("Single", "Double"), p.action.ordinal, { i -> edit { it.copy(action = PumpAction.entries[i]) } }) }
            row { NumberRow("Liner / bore", p.liner, { v -> edit { it.copy(liner = v) } }, "in", sub = "D") }
            row { NumberRow("Stroke length", p.stroke, { v -> edit { it.copy(stroke = v) } }, "in", sub = "L") }
            row { NumberRow("Volumetric efficiency", p.efficiency * 100, { v -> edit { it.copy(efficiency = v / 100) } }, "%") }
        }
        AnimatedVisibility(p.action == PumpAction.DOUBLE, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            InsetGroup(header = "Double-acting", footer = "Rod displacement is subtracted from the back stroke.") {
                row { NumberRow("Piston rod", p.rod, { v -> edit { it.copy(rod = v) } }, "in", sub = "d") }
            }
        }
        InsetGroup(footer = "The pump in use drives Kill Rate, Lag & Cycle and annular velocities.") {
            if (sel == d.killPump) {
                row("inuse") { StatusRow("${Defaults.pumpNames[sel]} is the pump in use", Status.OK) }
            } else {
                row("use") { TextRow("Use ${Defaults.pumpNames[sel]} for kill & circulation", "Select", valueColor = c.accent, onClick = { vm.update { it.copy(killPump = sel) } }) }
            }
        }
        InsetGroup(header = "All pumps") {
            Defaults.pumpNames.forEachIndexed { i, name ->
                row {
                    ValueRow(
                        name + if (i == d.killPump) "  •  in use" else "",
                        r.pumps[i].bblPerStroke, 4, "bbl/stk",
                        sub = "${fmt(r.pumps[i].galPerStroke, 3)} gal/stk",
                        emphasis = i == d.killPump,
                    )
                }
            }
        }
    }
}

// ================================================================== Kill rate

private val krpFormulas = listOf(
    Formula("KRP from the SCR chart", "KRP = pressure recorded for the selected pump at the selected SCR"),
    Formula("KRP at another SPM", "KRP₂ = KRP₁ × (SPM₂ ÷ SPM₁)²", "Pump pressure-loss square law; the sheet uses the 30 spm row as SPM₁."),
)

@Composable
fun KillRateScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val tint = Modules.Krp.tintOf(c)
    val scrLabels = d.scrRows.map { "${fmt(it.spm, 0)} spm" }
    val base = d.scrRows.getOrNull(d.desiredBaseScr)

    fun address(row: Int, pump: Int) = "${'B' + pump}${21 + row}"
    fun pressure(row: Int, pump: Int) = vm.reading(address(row, pump))
    val basePressure = pressure(d.desiredBaseScr, d.desiredPump)
    ModuleScreen(Modules.Krp, onBack, krpFormulas) {
        if (vm.scrAmbiguous) {
            WarningBox("More than one row uses the selected SCR. Set distinct rates before using the kill sheet.", true, Modifier.padding(horizontal = 16.dp))
        } else if (vm.reading(vm.scrAddress) == null) {
            Hint("Enter SCR pressure for ${Defaults.pumpNames[d.killPump]} at ${scrLabels[d.killScr]} to compute KRP.", Modifier.padding(horizontal = 16.dp))
        } else Card {
            HeroNumber(
                "Kill rate pressure", r.killRate.killKrp, 0, "psi", tint,
                caption = "${Defaults.pumpNames.getOrElse(d.killPump) { "" }} at ${fmt(r.killRate.killScrSpm, 0)} spm · used for ICP / FCP",
            )
        }
        InsetGroup(header = "Select for killing") {
            row { SegmentRow("Mud pump", Defaults.pumpNames, d.killPump, { i -> vm.update { it.copy(killPump = i) } }, linked = true) }
            row { SegmentRow("SCR", scrLabels, d.killScr, { i -> vm.update { it.copy(killScr = i) } }) }
        }
        InsetGroup(header = "KRP chart (psi)", footer = "Changing SPM clears that row’s pressures. All pressures clear when the app closes. Record slow circulating rates every tour and after any mud-weight change.") {
            row("hdr") { ScrHeader() }
            d.scrRows.forEachIndexed { i, rowData ->
                row("scr$i") {
                    ScrTableRow(
                        spm = rowData.spm,
                        pressures = rowData.pressures.indices.map { pressure(i, it) },
                        highlight = if (i == d.killScr) d.killPump else -1,
                        onSpm = { v -> vm.update { w -> w.copy(scrRows = w.scrRows.mapIndexed { k, x -> if (k == i) x.copy(spm = v) else x }) } },
                        onPressure = { pIdx, v -> vm.setReading(address(i, pIdx), v) },
                    )
                }
            }
        }
        Column {
            Text(
                "Kill at another SPM", style = AppType.footnote, color = c.secondaryLabel,
                modifier = Modifier.padding(start = 32.dp, bottom = 7.dp),
            )
            if (basePressure == null) {
                Hint("Enter SCR pressure for ${Defaults.pumpNames[d.desiredPump]} at ${scrLabels[d.desiredBaseScr]} to scale KRP.", Modifier.padding(horizontal = 16.dp))
            } else Card {
                HeroNumber(
                    "KRP at ${fmt(d.desiredSpm, 0)} spm", r.killRate.customKrp, 0, "psi", tint,
                    caption = "${Defaults.pumpNames.getOrElse(d.desiredPump) { "" }} · scaled from ${fmt(base?.spm, 0)} spm",
                )
                Spacer(Modifier.height(10.dp))
                if (base != null) {
                    val pts = d.scrRows.mapIndexedNotNull { i, row -> pressure(i, d.desiredPump)?.let { row.spm to it } }
                    KrpChart(
                        scr = pts,
                        baseSpm = base.spm,
                        basePressure = basePressure,
                        targetSpm = d.desiredSpm,
                        targetPressure = r.killRate.customKrp,
                        tint = tint,
                        modifier = Modifier.fillMaxWidth().height(210.dp),
                    )
                }
            }
        }
        InsetGroup {
            row { NumberRow("Desired kill SPM", d.desiredSpm, { v -> vm.update { it.copy(desiredSpm = v) } }, "spm") }
            row { SegmentRow("Pump", Defaults.pumpNames, d.desiredPump, { i -> vm.update { it.copy(desiredPump = i) } }) }
            row { SegmentRow("Scale from", scrLabels, d.desiredBaseScr, { i -> vm.update { it.copy(desiredBaseScr = i) } }) }
        }
    }
}

@Composable
private fun ScrHeader() {
    val c = Theme.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("SPM", style = AppType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.weight(0.8f))
        Defaults.pumpNames.forEach {
            Text(it, style = AppType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun ScrTableRow(spm: Double, pressures: List<Double?>, highlight: Int, onSpm: (Double) -> Unit, onPressure: (Int, Double?) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(0.8f)) { NumberField(spm, onSpm, Modifier.fillMaxWidth(), style = AppType.numberHeadline, textAlign = TextAlign.Start) }
        pressures.forEachIndexed { i, pv ->
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                OptionalNumberField(
                    pv, { v -> onPressure(i, v) }, Modifier.fillMaxWidth(),
                    style = if (i == highlight) AppType.numberHeadline else AppType.numberBody,
                )
            }
        }
    }
}

// ================================================================== Lag & cycle

private val circFormulas = listOf(
    Formula("Lag (bottoms-up) strokes", "annulus volume ÷ pump output"),
    Formula("Cycle strokes", "(annulus + string volume) ÷ pump output"),
    Formula("String strokes", "cycle − lag"),
    Formula("Time", "strokes ÷ drilling SPM   (min)"),
    Formula("SPM → GPM factor", "bbl/stk × 159.59 ÷ 3.78", "As in the workbook (≈ 42.22 gal per bbl; the exact figure is 42, so GPM reads about 0.5 % high)."),
    Formula("Current GPM", "SPM × factor"),
    Formula("SPM for a target GPM", "GPM ÷ factor"),
    Formula("Annular velocity", "(GPM ÷ 42) ÷ ((D² − OD²) ÷ 1029.4)   (ft/min)"),
)

@Composable
fun CirculationScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val ci = r.circulation
    val tint = Modules.Circulation.tintOf(c)
    val flowSpeed = ((ci.currentGpm ?: 0.0) / 800.0).toFloat().coerceIn(0.15f, 2.2f)

    ModuleScreen(Modules.Circulation, onBack, circFormulas) {
        Card(padding = 0.dp) {
            Row(Modifier.heightIn(min = 270.dp), verticalAlignment = Alignment.CenterVertically) {
                WellboreSchematic(d, r, Modifier.weight(0.42f).height(300.dp), flow = true, flowSpeed = flowSpeed, labels = false)
                Column(
                    Modifier.weight(0.58f).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HeroNumber("Bottoms-up", ci.lagMinutes, 0, "", tint, text = fmtMinutes(ci.lagMinutes), style = AppType.numberTile)
                    StatTile("Lag strokes", ci.lagStrokes, 0, "stk")
                    StatTile("Full cycle", ci.cycleMinutes, 0, "", text = fmtMinutes(ci.cycleMinutes))
                    StatTile("Current flow", ci.currentGpm, 0, "gpm")
                }
            }
        }
        InsetGroup(header = "Pump") {
            row { NumberRow("Drilling SPM", d.drillingSpm, { v -> vm.update { it.copy(drillingSpm = v) } }, "spm") }
            row { SegmentRow("Pump in use", Defaults.pumpNames, d.killPump, { i -> vm.update { it.copy(killPump = i) } }, linked = true, sub = "${fmt(ci.pumpBblPerStroke, 4)} bbl/stk") }
        }
        Card(padding = 0.dp) {
            CircTable(
                listOf("Lag", "Cycle", "String"),
                listOf(
                    Triple("Strokes", listOf(ci.lagStrokes, ci.cycleStrokes, ci.stringStrokes), 0),
                    Triple("Volume, bbl", listOf(ci.lagVolume, ci.cycleVolume, ci.stringVolume), 1),
                    Triple("Time, min", listOf(ci.lagMinutes, ci.cycleMinutes, ci.stringMinutes), 1),
                ),
            )
        }
        InsetGroup(header = "Flow") {
            row { ValueRow("SPM → GPM factor", ci.galPerStroke, 3, "gal/stk") }
            row { ValueRow("Current GPM", ci.currentGpm, 1, "gpm", emphasis = true) }
            row { NumberRow("If GPM required =", d.requiredGpm, { v -> vm.update { it.copy(requiredGpm = v) } }, "gpm") }
            row { ValueRow("Then SPM =", ci.spmForRequiredGpm, 1, "spm", emphasis = true, valueColor = tint) }
        }
        InsetGroup(header = "Annular velocity (ft/min)", footer = "Open hole uses the hole size, cased hole the current string ID — for every component, as in the sheet.") {
            row("avh") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Component", style = AppType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.weight(1f))
                    Text("Open hole", style = AppType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.width(86.dp), textAlign = TextAlign.End)
                    Text("Cased", style = AppType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.width(76.dp), textAlign = TextAlign.End)
                }
            }
            r.string.rows.forEach { sr ->
                row(sr.tubular.id) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${fmtInches(sr.tubular.od)} ${sr.tubular.type.label}", style = AppType.body, color = c.label, modifier = Modifier.weight(1f))
                        Row(Modifier.width(86.dp), horizontalArrangement = Arrangement.End) {
                            AnimatedNumber(sr.avOpenHole, 1, AppType.numberBody, color = c.label)
                        }
                        Row(Modifier.width(76.dp), horizontalArrangement = Arrangement.End) {
                            AnimatedNumber(sr.avCasing, 1, AppType.numberBody, color = c.secondaryLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CircTable(cols: List<String>, rows: List<Triple<String, List<Double?>, Int>>) {
    val c = Theme.colors
    Column(Modifier.padding(vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Spacer(Modifier.weight(1.1f))
            cols.forEach { Text(it, style = AppType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel, modifier = Modifier.weight(1f), textAlign = TextAlign.End) }
        }
        rows.forEachIndexed { i, (label, values, dec) ->
            if (i > 0) Hairline(Modifier.padding(start = 16.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = AppType.control, color = c.accent, modifier = Modifier.weight(1.1f))
                values.forEachIndexed { column, v ->
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                        if (column == 0) AnimatedNumber(v, dec, AppType.numberHeadline.copy(fontWeight = FontWeight.Bold), color = c.keyText)
                        else AnimatedNumber(v, dec, AppType.numberBody)
                    }
                }
            }
        }
    }
}
