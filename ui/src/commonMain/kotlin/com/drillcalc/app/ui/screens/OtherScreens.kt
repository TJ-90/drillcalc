package com.drillcalc.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.Card
import com.drillcalc.app.ui.components.Formula
import com.drillcalc.app.ui.components.HeroNumber
import com.drillcalc.app.ui.components.InsetGroup
import com.drillcalc.app.ui.components.NumberRow
import com.drillcalc.app.ui.components.SegmentRow
import com.drillcalc.app.ui.components.SegmentedControl
import com.drillcalc.app.ui.components.StatTile
import com.drillcalc.app.ui.components.ValueRow
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.fmtInches
import com.drillcalc.app.ui.components.fmtPct
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.viz.ArcGauge
import com.drillcalc.app.ui.viz.GaugeBand
import com.drillcalc.app.ui.viz.Ring
import com.drillcalc.app.ui.viz.SurveyTriangle
import com.drillcalc.core.K
import com.drillcalc.core.MudType
import kotlin.math.max

// ================================================================== Mud

private val mudFormulas = listOf(
    Formula("Approx. solids", "solids % ≈ 2 × MW"),
    Formula("Optimum solids required", "(MW − 6) × 3.2   (%)"),
    Formula("Approx. PV", "OBM: 2.5 × MW\nWBM: 2·MW (<14), 4.33·MW (<17), 8.57·MW (<18.4), 16.67·MW"),
    Formula("Approx. funnel viscosity", "FV ≈ 4 × MW"),
    Formula("Annular pressure loss", "APL = MD × YP ÷ (225 × (Dh − Dp))   (psi)", "Dp = OD of the top component (drill pipe)."),
    Formula("Approx. ECD", "ECD = MW + 0.1 × YP ÷ (Dh − Dp)"),
    Formula("Returns", "(GPM − loss bph ÷ 60 × 42) ÷ GPM"),
    Formula("Approx. LSYP", "LSYP ≈ hole size in inches"),
    Formula("Fann readings", "PV = θ600 − θ300\nYP = θ300 − PV\nLSYP = 2·θ3 − θ6", "YP/PV: OBM ≈ 0.8–1.2, WBM ≈ 1–1.5"),
)

@Composable
fun MudScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val m = r.mud
    val tint = Modules.Mud.tintOf(c)
    val dpOd = d.string.firstOrNull()?.od ?: 0.0

    ModuleScreen(Modules.Mud, onBack, mudFormulas) {
        Card {
            HeroNumber("Approx. ECD", m.ecd, 2, "ppg", tint, caption = "MW ${fmt(d.mudWeight, 2)} ppg + APL ${fmt(m.apl, 1)} psi over ${fmt(d.holeMd, 0)} ft")
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("PV (approx.)", m.approxPv, 1, "cP", Modifier.weight(1f))
                StatTile("FV (approx.)", m.approxFv, 1, "s/qt", Modifier.weight(1f))
                StatTile("Returns", m.returnsFraction?.times(100), 0, "%", Modifier.weight(1f))
            }
        }
        InsetGroup(header = "Inputs") {
            row { NumberRow("Mud weight", d.mudWeight, { v -> vm.update { it.copy(mudWeight = v) } }, "ppg", linked = true) }
            row { ValueRow("Buoyancy factor", r.string.buoyancyFactor, 3, sub = "Steel in this mud") }
            row { SegmentRow("Mud type", MudType.entries.map { it.label }, d.mudType.ordinal, { i -> vm.update { it.copy(mudType = MudType.entries[i]) } }, linked = true) }
            row { NumberRow("Yield point", d.yieldPoint, { v -> vm.update { it.copy(yieldPoint = v) } }, "lbf/100ft²", sub = "YP of mud") }
            row { NumberRow("Losses", d.lossRateBph, { v -> vm.update { it.copy(lossRateBph = v) } }, "bph") }
        }
        InsetGroup(header = "Thumb rules", footer = "Hole ${fmtInches(d.holeSize)} × pipe ${fmtInches(dpOd)}; returns use the current flow from Lag & Cycle.") {
            row { ValueRow("Approx. solids", m.solidsFraction, 1, text = fmtPct(m.solidsFraction)) }
            row { ValueRow("Optimum solids required", m.optimumSolidsPct, 1, "%") }
            row { ValueRow("Approx. PV", m.approxPv, 2, "cP") }
            row { ValueRow("Approx. FV", m.approxFv, 1, "s/qt") }
            row { ValueRow("Annular pressure loss", m.apl, 1, "psi", emphasis = true) }
            row { ValueRow("Approx. ECD", m.ecd, 2, "ppg", emphasis = true, valueColor = tint) }
            row { ValueRow("Returns", m.returnsFraction, 0, text = fmtPct(m.returnsFraction, 0)) }
            row { ValueRow("Approx. LSYP", m.approxLsyp, 1, "lbf/100ft²") }
        }
        Column {
            Text("Fann readings", style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 32.dp, bottom = 7.dp))
            Card {
                ArcGauge(
                    m.ypPvRatio, 0.0, 2.5,
                    listOf(GaugeBand(m.ypPvLow, m.ypPvHigh, c.green)),
                    Modifier.fillMaxWidth().height(160.dp),
                )
                val inRange = m.ypPvRatio?.let { it in m.ypPvLow..m.ypPvHigh } ?: false
                HeroNumber(
                    "YP / PV", m.ypPvRatio, 2, "", if (inRange) c.green else c.orange,
                    Modifier.align(Alignment.CenterHorizontally),
                    centered = true,
                    caption = "${d.mudType.label} target ${fmt(m.ypPvLow, 1)} – ${fmt(m.ypPvHigh, 1)}",
                )
            }
        }
        InsetGroup(footer = "θ600 / θ300 for the drill string, θ6 / θ3 for the annulus.") {
            row { NumberRow("θ600", d.fann600, { v -> vm.update { it.copy(fann600 = v) } }) }
            row { NumberRow("θ300", d.fann300, { v -> vm.update { it.copy(fann300 = v) } }) }
            row { NumberRow("θ6", d.fann6, { v -> vm.update { it.copy(fann6 = v) } }) }
            row { NumberRow("θ3", d.fann3, { v -> vm.update { it.copy(fann3 = v) } }) }
            row { ValueRow("PV", m.fannPv, 1, "cP", emphasis = true) }
            row { ValueRow("YP", m.fannYp, 1, "lbf/100ft²", emphasis = true) }
            row { ValueRow("LSYP", m.fannLsyp, 1, "lbf/100ft²", emphasis = true, sub = "Cutting-carrying capacity in the annulus") }
        }
    }
}

// ================================================================== Loss rate

private val lossFormulas = listOf(
    Formula("Loss rate", "bph = (flow in − flow out) × 60 ÷ 42", "Flows in gpm from the Coriolis meters."),
    Formula("Metric", "m³/h = bph × 0.15959"),
)

@Composable
fun LossScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val tint = Modules.Loss.tintOf(c)
    val bph = r.lossRateBph
    val returns = if (d.coriolisIn > 0) d.coriolisOut / d.coriolisIn else null
    val color = when {
        bph <= 0 -> c.green
        bph < 10 -> c.orange
        else -> c.red
    }
    ModuleScreen(Modules.Loss, onBack, lossFormulas) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    Ring(returns, if (bph > 0) color else tint, Modifier.size(112.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(fmtPct(returns, 1), style = AppType.numberHeadline, color = c.label)
                        Text("returns", style = AppType.caption, color = c.secondaryLabel)
                    }
                }
                Spacer(Modifier.width(18.dp))
                HeroNumber(
                    if (bph >= 0) "Loss rate" else "Gain rate", kotlin.math.abs(bph), 1, "bph", color,
                    caption = "${fmt(kotlin.math.abs(bph) * K.M3_PER_BBL, 2)} m³/h",
                    style = AppType.numberLarge,
                )
            }
            Spacer(Modifier.height(16.dp))
            FlowBars(d.coriolisIn, d.coriolisOut, tint)
        }
        InsetGroup(header = "Coriolis meters") {
            row { NumberRow("Flow in", d.coriolisIn, { v -> vm.update { it.copy(coriolisIn = v) } }, "gpm") }
            row { NumberRow("Flow out", d.coriolisOut, { v -> vm.update { it.copy(coriolisOut = v) } }, "gpm") }
        }
        InsetGroup(header = "Results") {
            row { ValueRow("Difference", d.coriolisIn - d.coriolisOut, 1, "gpm") }
            row { ValueRow("Loss rate", bph, 1, "bph", emphasis = true, valueColor = color) }
            row { ValueRow("Loss rate", bph * K.M3_PER_BBL, 2, "m³/h") }
        }
    }
}

@Composable
private fun FlowBars(inGpm: Double, outGpm: Double, tint: Color) {
    val c = Theme.colors
    val scale = max(1.0, max(inGpm, outGpm))
    val fIn by animateFloatAsState((inGpm / scale).toFloat().coerceIn(0f, 1f), spring(dampingRatio = 0.7f, stiffness = 140f), label = "in")
    val fOut by animateFloatAsState((outGpm / scale).toFloat().coerceIn(0f, 1f), spring(dampingRatio = 0.7f, stiffness = 140f), label = "out")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple("In", fIn, tint), Triple("Out", fOut, c.cyan)).forEach { (label, f, col) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = AppType.caption, color = c.secondaryLabel, modifier = Modifier.width(30.dp))
                Canvas(Modifier.weight(1f).height(14.dp)) {
                    drawRoundRect(c.fill, Offset.Zero, Size(size.width, size.height), CornerRadius(size.height / 2))
                    drawRoundRect(col, Offset.Zero, Size(size.width * f, size.height), CornerRadius(size.height / 2))
                }
            }
        }
    }
}

// ================================================================== Survey projection

private val surveyFormulas = listOf(
    Formula("TVD from MD", "TVD = TVD₀ + (MD − MD₀) × cos θ", "θ = inclination at the closest previous survey (tangent projection)."),
    Formula("MD from TVD", "MD = MD₀ + (TVD − TVD₀) ÷ cos θ"),
)

@Composable
fun SurveyScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val s = vm.results.survey
    val tint = Modules.Survey.tintOf(c)
    var mode by rememberSaveable { mutableIntStateOf(0) }

    ModuleScreen(Modules.Survey, onBack, surveyFormulas) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SegmentedControl(listOf("MD to TVD", "TVD to MD"), mode, { mode = it }, Modifier.fillMaxWidth())
        }
        AnimatedContent(
            mode,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally { w -> w * dir / 3 } + fadeIn()) togetherWith (slideOutHorizontally { w -> -w * dir / 3 } + fadeOut())
            },
            label = "survey",
        ) { m ->
            Column(verticalArrangement = Arrangement.spacedBy(26.dp)) {
                if (m == 0) {
                    Card {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SurveyTriangle(d.tvdSurveyInc, tint, Modifier.size(120.dp, 130.dp))
                            Spacer(Modifier.width(8.dp))
                            HeroNumber("TVD at ${fmt(d.tvdTargetMd, 0)} ft MD", s.tvdProjected, 2, "ft", tint, caption = "+${fmt(s.tvdAdditional, 2)} ft TVD", style = AppType.numberTile)
                        }
                    }
                    InsetGroup(header = "Closest previous survey") {
                        row { NumberRow("MD", d.tvdSurveyMd, { v -> vm.update { it.copy(tvdSurveyMd = v) } }, "ft") }
                        row { NumberRow("Inclination", d.tvdSurveyInc, { v -> vm.update { it.copy(tvdSurveyInc = v) } }, "°") }
                        row { NumberRow("TVD", d.tvdSurveyTvd, { v -> vm.update { it.copy(tvdSurveyTvd = v) } }, "ft") }
                    }
                    InsetGroup(header = "Project to") {
                        row { NumberRow("MD", d.tvdTargetMd, { v -> vm.update { it.copy(tvdTargetMd = v) } }, "ft") }
                        row { ValueRow("cos θ", s.tvdCos, 6) }
                        row { ValueRow("Additional MD", s.tvdAdditionalMd, 2, "ft") }
                        row { ValueRow("Additional TVD", s.tvdAdditional, 2, "ft") }
                        row { ValueRow("TVD", s.tvdProjected, 2, "ft", emphasis = true, valueColor = tint) }
                    }
                } else {
                    Card {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SurveyTriangle(d.mdSurveyInc, tint, Modifier.size(120.dp, 130.dp))
                            Spacer(Modifier.width(8.dp))
                            HeroNumber("MD at ${fmt(d.mdTargetTvd, 0)} ft TVD", s.mdProjected, 2, "ft", tint, caption = "+${fmt(s.mdAdditional, 2)} ft MD", style = AppType.numberTile)
                        }
                    }
                    InsetGroup(header = "Closest previous survey") {
                        row { NumberRow("MD", d.mdSurveyMd, { v -> vm.update { it.copy(mdSurveyMd = v) } }, "ft") }
                        row { NumberRow("Inclination", d.mdSurveyInc, { v -> vm.update { it.copy(mdSurveyInc = v) } }, "°") }
                        row { NumberRow("TVD", d.mdSurveyTvd, { v -> vm.update { it.copy(mdSurveyTvd = v) } }, "ft") }
                    }
                    InsetGroup(header = "Project to") {
                        row { NumberRow("TVD", d.mdTargetTvd, { v -> vm.update { it.copy(mdTargetTvd = v) } }, "ft") }
                        row { ValueRow("cos θ", s.mdCos, 6) }
                        row { ValueRow("Additional TVD", s.mdAdditionalTvd, 2, "ft") }
                        row { ValueRow("Additional MD", s.mdAdditional, 2, "ft") }
                        row { ValueRow("MD", s.mdProjected, 2, "ft", emphasis = true, valueColor = tint) }
                    }
                }
            }
        }
    }
}
