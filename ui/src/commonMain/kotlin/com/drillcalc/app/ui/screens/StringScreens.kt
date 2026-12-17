package com.drillcalc.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.Card
import com.drillcalc.app.ui.components.Formula
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.HeroNumber
import com.drillcalc.app.ui.components.InsetGroup
import com.drillcalc.app.ui.components.MenuRow
import com.drillcalc.app.ui.components.NumberRow
import com.drillcalc.app.ui.components.Pill
import com.drillcalc.app.ui.components.StatTile
import com.drillcalc.app.ui.components.Status
import com.drillcalc.app.ui.components.StatusRow
import com.drillcalc.app.ui.components.StepperRow
import com.drillcalc.app.ui.components.TextRow
import com.drillcalc.app.ui.components.ToggleRow
import com.drillcalc.app.ui.components.ValueRow
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.fmtInches
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.components.rememberHaptics
import com.drillcalc.app.ui.components.statusColor
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.viz.ArcGauge
import com.drillcalc.app.ui.viz.DialMarker
import com.drillcalc.app.ui.viz.GaugeBand
import com.drillcalc.app.ui.viz.LegendDot
import com.drillcalc.app.ui.viz.StringStrip
import com.drillcalc.app.ui.viz.WeightDial
import com.drillcalc.app.ui.viz.tubularColor
import com.drillcalc.core.Defaults
import com.drillcalc.core.NozzleGroup
import com.drillcalc.core.StringRow
import com.drillcalc.core.Tubular
import com.drillcalc.core.TubularType
import com.drillcalc.core.WellData

// ================================================================== Drill string

private val stringFormulas = listOf(
    Formula("Top component length", "L(top) = max(0, hole MD − Σ other lengths)", "The top component (normally drill pipe) always reaches the bit."),
    Formula("Air weight", "W = ppf × L ÷ 1000   (klbs)"),
    Formula("String volume", "V = Σ capacity × L   (bbl)"),
    Formula("Annular velocity", "AV = (GPM ÷ 42) ÷ ((D² − OD²) ÷ 1029.4)   (ft/min)", "D = hole size (open hole) or casing ID (cased hole)."),
    Formula("Pipe ID from capacity", "ID = √(capacity × 1029.4)"),
)

@Composable
fun DrillStringScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    var expanded by remember { mutableStateOf<Long?>(null) }
    var removing by remember { mutableStateOf<Long?>(null) }
    var catalogFor by remember { mutableStateOf<Long?>(null) }
    val haptics = rememberHaptics()

    fun edit(id: Long, f: (Tubular) -> Tubular) = vm.update { w -> w.copy(string = w.string.map { if (it.id == id) f(it) else it }) }
    fun move(id: Long, delta: Int) = vm.update { w ->
        val list = w.string.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) w else w.copy(string = list.apply { add(j, removeAt(i)) })
    }

    ModuleScreen(Modules.DrillString, onBack, stringFormulas, subtitle = "Listed from surface to bit") {
        Card {
            StringStrip(r.string.rows, Modifier.fillMaxWidth().height(46.dp))
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                d.string.map { it.type }.distinct().forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LegendDot(tubularColor(t, c), Modifier.size(9.dp))
                        Text(" ${t.label}", style = AppType.caption, color = c.secondaryLabel)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("Air weight", r.string.airWeight, 1, "klbs", Modifier.weight(1f))
                StatTile("String vol.", r.string.stringVolume, 1, "bbl", Modifier.weight(1f))
                StatTile("Annulus vol.", r.annulus.totalVolume, 1, "bbl", Modifier.weight(1f))
            }
        }

        InsetGroup(
            header = "Components",
            footer = "The top component fills the hole to bit, like the DP row of the sheet. Tap a component to edit it. " +
                "The workbook's string table holds up to ${Defaults.MAX_STRING_COMPONENTS} components.",
        ) {
            r.string.rows.forEach { sr ->
                row(sr.tubular.id) {
                    TubularEditor(
                        row = sr,
                        isFirst = sr.index == 0,
                        isLast = sr.index == r.string.rows.lastIndex,
                        expanded = expanded == sr.tubular.id,
                        onToggle = { expanded = if (expanded == sr.tubular.id) null else sr.tubular.id },
                        onEdit = { f -> edit(sr.tubular.id, f) },
                        onMove = { delta -> haptics.tick(); move(sr.tubular.id, delta) },
                        onDelete = if (d.string.size > 1) ({ removing = sr.tubular.id }) else null,
                        onCatalog = { catalogFor = sr.tubular.id },
                    )
                }
            }
            if (d.string.size < Defaults.MAX_STRING_COMPONENTS) row("add") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            val id = vm.nextTubularId()
                            vm.update { w -> w.copy(string = w.string + Tubular(id, TubularType.DC, 6.5, 91.0, 30.0, 0.00607, 0.0)) }
                            expanded = id
                        }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Add, null, tint = c.accent)
                    Spacer(Modifier.width(8.dp))
                    Text("Add component", style = AppType.body, color = c.accent)
                }
            }
        }

        if (r.string.bhaLongerThanHole || !r.annulus.geometryOk) {
            InsetGroup {
                if (r.string.bhaLongerThanHole) row { StatusRow("BHA is longer than the hole", Status.WARN, "Top component length is set to 0") }
                if (!r.annulus.geometryOk) row { StatusRow("Check geometry", Status.BAD, "A pipe OD exceeds an ID it passes through") }
            }
        }

        InsetGroup(header = "Totals") {
            row { ValueRow("String length", r.string.totalLength, 1, "ft") }
            row { ValueRow("BHA length", r.string.bhaLength, 2, "ft") }
            row { ValueRow("BHA air weight", r.string.bhaAirWeight, 2, "klbs") }
            row { ValueRow("String air weight", r.string.airWeight, 2, "klbs", emphasis = true) }
            row { ValueRow("String volume", r.string.stringVolume, 2, "bbl", emphasis = true) }
        }
    }

    d.string.firstOrNull { it.id == removing }?.let { part ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${fmtInches(part.od)} ${part.type.label}?", style = AppType.headline) },
            text = { Text("This updates the drill string in every calculator for ${vm.wellName}.", style = AppType.body) },
            confirmButton = {
                TextButton(onClick = {
                    haptics.heavy()
                    vm.update { w -> w.copy(string = w.string.filterNot { it.id == part.id }) }
                    expanded = null
                    removing = null
                }) { Text("Remove", color = c.red) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel", color = c.accent) } },
            containerColor = c.card,
        )
    }

    catalogFor?.let { id ->
        TubularPicker(onPick = { e ->
            edit(id) { t -> t.copy(type = e.tubularType, od = e.od, ppf = e.ppf ?: t.ppf, capacity = e.capacity) }
            catalogFor = null
        }, onDismiss = { catalogFor = null })
    }
}

@Composable
private fun TubularEditor(
    row: StringRow,
    isFirst: Boolean,
    isLast: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onEdit: ((Tubular) -> Tubular) -> Unit,
    onMove: (Int) -> Unit,
    onDelete: (() -> Unit)?,
    onCatalog: () -> Unit,
) {
    val c = Theme.colors
    val t = row.tubular
    val color = tubularColor(t.type, c)
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, spring(dampingRatio = 0.7f, stiffness = 400f), label = "chev")
    Column(Modifier.fillMaxWidth().animateContentSize(spring(dampingRatio = 0.85f, stiffness = 420f))) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(5.dp).height(38.dp).clip(RoundedCornerShape(3.dp)).background(color))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${fmtInches(t.od)} ${t.type.label}", style = AppType.headline, color = c.label)
                    if (isFirst) {
                        Spacer(Modifier.width(6.dp))
                        Pill("Auto", c.accent)
                    }
                }
                Text(
                    "${fmt(row.length, 2)} ft · ${fmt(t.ppf, 2)} lb/ft · ${fmt(t.capacity, 5)} bbl/ft",
                    style = AppType.footnote, color = c.secondaryLabel,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${fmt(row.bottomMd, 0)} ft", style = AppType.numberBody, color = c.secondaryLabel)
                Text("bottom MD", style = AppType.caption2, color = c.tertiaryLabel)
            }
            Icon(
                Icons.Rounded.ExpandMore, null, tint = c.tertiaryLabel,
                modifier = Modifier.padding(start = 6.dp).size(22.dp).graphicsLayer { rotationZ = chevron },
            )
        }
        AnimatedVisibility(expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth().background(c.cardRaised.copy(alpha = if (c.isDark) 0.6f else 0.55f))) {
                Hairline()
                MenuRow("Type", TubularType.entries, t.type, { it.label }, { v -> onEdit { it.copy(type = v) } })
                Hairline(Modifier.padding(start = 16.dp))
                NumberRow("OD", t.od, { v -> onEdit { it.copy(od = v) } }, "in", positive = true)
                Hairline(Modifier.padding(start = 16.dp))
                NumberRow("Weight", t.ppf, { v -> onEdit { it.copy(ppf = v) } }, "lb/ft", positive = true)
                Hairline(Modifier.padding(start = 16.dp))
                if (isFirst) {
                    ValueRow("Length (auto)", row.length, 2, "ft", sub = "Hole MD minus the rest of the string")
                } else {
                    NumberRow("Length", t.length, { v -> onEdit { it.copy(length = v) } }, "ft")
                }
                Hairline(Modifier.padding(start = 16.dp))
                NumberRow("Capacity", t.capacity, { v -> onEdit { it.copy(capacity = v) } }, "bbl/ft", sub = row.internalId?.let { "ID ≈ ${fmt(it, 3)}″" }, positive = true)
                Hairline(Modifier.padding(start = 16.dp))
                NumberRow("Connection tensile", t.tensile, { v -> onEdit { it.copy(tensile = v) } }, "klbs")
                Hairline(Modifier.padding(start = 16.dp))
                ValueRow("Top → bottom MD", null, 0, text = "${fmt(row.topMd, 0)} → ${fmt(row.bottomMd, 0)} ft")
                Hairline(Modifier.padding(start = 16.dp))
                ValueRow("Cumulative length", row.cumulativeLength, 2, "ft")
                Hairline(Modifier.padding(start = 16.dp))
                ValueRow("Air weight", row.airWeight, 2, "klbs")
                Hairline(Modifier.padding(start = 16.dp))
                ValueRow("Internal volume", row.internalVolume, 2, "bbl")
                Hairline(Modifier.padding(start = 16.dp))
                ValueRow("Annular volume", row.annulusVolume, 2, "bbl")
                Hairline()
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ActionChip(Icons.AutoMirrored.Rounded.MenuBook, "Catalogue", c.accent, onClick = onCatalog)
                    ActionChip(Icons.Rounded.KeyboardArrowUp, null, c.accent, enabled = !isFirst) { onMove(-1) }
                    ActionChip(Icons.Rounded.KeyboardArrowDown, null, c.accent, enabled = !isLast) { onMove(1) }
                    if (onDelete != null) ActionChip(Icons.Rounded.Delete, null, c.red, onClick = onDelete)
                }
            }
        }
    }
}

@Composable
private fun ActionChip(icon: ImageVector, label: String?, tint: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = if (enabled) 0.14f else 0.05f))
            .pressable(enabled = enabled, scaleDown = 0.9f, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val description = when (icon) {
            Icons.Rounded.KeyboardArrowUp -> "Move component up"
            Icons.Rounded.KeyboardArrowDown -> "Move component down"
            Icons.Rounded.Delete -> "Remove component"
            else -> null
        }
        Icon(icon, description, tint = tint.copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(20.dp))
        if (label != null) {
            Spacer(Modifier.width(6.dp))
            Text(label, style = AppType.subhead.copy(fontWeight = FontWeight.SemiBold), color = tint)
        }
    }
}

// ================================================================== String weight

private val weightFormulas = listOf(
    Formula("Buoyancy factor", "BF = 1 − (MW ÷ 8.33) ÷ 7.85"),
    Formula("Buoyed weight", "W(mud) = W(air) × BF"),
    Formula("Hook load", "HL = block + TDS weight + W(mud)"),
    Formula("Max WOB (80 % SF)", "WOB = W(air, below jar) × BF × 0.8", "Uses the whole BHA when there is no jar in the string."),
    Formula("Max WOB", "WOB(80 %) ÷ 0.8"),
    Formula("Max pull (80 % SF)", "HL = 0.8 × tensile(top component) + block weight"),
    Formula("Depth of jar from bit", "Σ lengths below the jar"),
)

@Composable
fun WeightsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val s = r.string
    val tint = Modules.Weights.tintOf(c)
    ModuleScreen(Modules.Weights, onBack, weightFormulas) {
        Card {
            HeroNumber("Hook load on drillometer", s.hookLoad, 1, "klbs", tint, caption = "Block ${fmt(d.blockWeight, 0)} + string in mud ${fmt(s.buoyedWeight, 1)}")
            Spacer(Modifier.height(16.dp))
            LoadBar(block = d.blockWeight, string = s.buoyedWeight, maxPull = s.maxPull80, tint = tint)
        }
        InsetGroup(header = "Inputs") {
            row { NumberRow("Travelling block + TDS", d.blockWeight, { v -> vm.update { it.copy(blockWeight = v) } }, "klbs") }
            row { NumberRow("Mud weight", d.mudWeight, { v -> vm.update { it.copy(mudWeight = v) } }, "ppg", linked = true) }
        }
        InsetGroup(header = "String") {
            row { ValueRow("String air weight", s.airWeight, 2, "klbs") }
            row { ValueRow("Buoyancy factor", s.buoyancyFactor, 3) }
            row { ValueRow("String weight in mud", s.buoyedWeight, 2, "klbs", emphasis = true) }
        }
        InsetGroup(header = "Limits") {
            row { ValueRow("Max WOB (80 % SF)", s.maxWob80, 1, "klbs", emphasis = true, valueColor = c.green) }
            row { ValueRow("Max WOB", s.maxWob, 1, "klbs") }
            row {
                ValueRow(
                    "Max pull hook load (80 % SF)", s.maxPull80, 1, "klbs", emphasis = true,
                    sub = d.string.firstOrNull()?.let { "0.8 × ${fmt(it.tensile, 0)} klbs + block" },
                )
            }
        }
        InsetGroup(header = "BHA & jar") {
            row { ValueRow("BHA length", s.bhaLength, 2, "ft") }
            row { ValueRow("BHA air weight", s.bhaAirWeight, 2, "klbs") }
            row { ValueRow("BHA weight in mud", s.bhaBuoyedWeight, 2, "klbs") }
            if (s.fromFirstDcAirWeight != null) {
                row("dc") { ValueRow("Air weight, first DC to bit", s.fromFirstDcAirWeight, 2, "klbs") }
            }
            row { TextRow("Jar in string", if (s.jarIndex != null) "Yes" else "No", valueColor = if (s.jarIndex != null) c.green else c.secondaryLabel) }
            if (s.jarIndex != null) {
                row("jd") { ValueRow("Depth of jar from bit", s.jarDepthFromBit, 2, "ft") }
                row("aa") { ValueRow("Air weight above jar", s.aboveJarAirWeight, 2, "klbs", sub = "Incl. the jar") }
                row("ab") { ValueRow("Weight in mud above jar", s.aboveJarBuoyedWeight, 2, "klbs") }
                row("ba") { ValueRow("Air weight below jar", s.belowJarAirWeight, 2, "klbs") }
                row("bb") { ValueRow("Weight in mud below jar", s.belowJarBuoyedWeight, 2, "klbs") }
            }
        }
    }
}

@Composable
private fun LoadBar(block: Double, string: Double, maxPull: Double?, tint: Color) {
    val c = Theme.colors
    val total = block + string
    val scale = maxOf(1.0, maxOf(total, maxPull ?: 0.0) * 1.08)
    val fBlock by animateFloatAsState((block / scale).toFloat().coerceIn(0f, 1f), spring(dampingRatio = 0.7f, stiffness = 120f), label = "b")
    val fString by animateFloatAsState((string / scale).toFloat().coerceIn(0f, 1f), spring(dampingRatio = 0.7f, stiffness = 120f), label = "s")
    val fPull by animateFloatAsState(((maxPull ?: 0.0) / scale).toFloat().coerceIn(0f, 1f), spring(dampingRatio = 0.7f, stiffness = 120f), label = "p")
    Column {
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val h = size.height
            drawRoundRect(c.fill, Offset.Zero, Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(c.steel, Offset.Zero, Size(size.width * (fBlock + fString), h), CornerRadius(h / 2))
            drawRoundRect(tint, Offset(size.width * fBlock, 0f), Size(size.width * fString, h), CornerRadius(h / 2))
            if (maxPull != null) {
                val x = size.width * fPull
                drawLine(c.red, Offset(x, -4f), Offset(x, h + 4f), 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Legend(c.steel, "Block + TDS")
            Legend(tint, "String in mud")
            if (maxPull != null) Legend(c.red, "Max pull ${fmt(maxPull, 0)}")
        }
    }
}

@Composable
private fun Legend(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        LegendDot(color, Modifier.size(9.dp))
        Text(" $text", style = AppType.caption, color = Theme.colors.secondaryLabel)
    }
}

// ================================================================== Jarring

private val jarFormulas = listOf(
    Formula("Total flow area", "TFA = Σ n × d² ÷ 1303.8   (in², d in 32nds)"),
    Formula("Bit pressure drop", "ΔP = Q² × MW ÷ (10858 × TFA²)", "Bits & LCM sheet; Q in gpm."),
    Formula("Pump open force", "POF = area × ΔP(bit) ÷ 1000   (klbs, 0 if not circulating)"),
    Formula("BHA weight below jar", "W = W(air, below jar) × BF"),
    Formula("Up-jar hook load", "PU − W(below) − POF + up-latch + friction + drag"),
    Formula("Cock-up hook load", "PU − W(below) + friction"),
    Formula("Down-jar hook load", "SO − W(below) − down-latch − POF − friction − drag"),
    Formula("Cock-down hook load", "SO − W(below) − friction − POF"),
)

@Composable
fun JarScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val j = r.jar
    val tint = Modules.Jar.tintOf(c)
    var selected by remember { mutableIntStateOf(2) }
    val markers = listOf(
        DialMarker("Pick-up", d.pickUpWeight, c.blue),
        DialMarker("Slack-off", d.slackOffWeight, c.indigo),
        DialMarker("Up-jar", j.upJarHookLoad, c.green),
        DialMarker("Down-jar", j.downJarHookLoad, tint),
        DialMarker("Cock up", j.cockUpHookLoad, c.teal),
        DialMarker("Cock down", j.cockDownHookLoad, c.pink),
    )
    val haptics = rememberHaptics()

    ModuleScreen(Modules.Jar, onBack, jarFormulas) {
        if (r.string.jarIndex == null) {
            InsetGroup {
                row { StatusRow("No jar in the drill string", Status.WARN, "Add a component of type “Jar” in Drill String to get jarring loads.") }
            }
        }
        Card {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                WeightDial(markers, selected, Modifier.size(250.dp))
            }
            Spacer(Modifier.height(4.dp))
            val m = markers[selected]
            HeroNumber("${m.label} hook load", m.value, 1, "klbs", m.color, Modifier.align(Alignment.CenterHorizontally), centered = true)
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                markers.forEachIndexed { i, mk ->
                    val sel = i == selected
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (sel) c.keyBg else mk.color.copy(alpha = 0.13f))
                            .pressable(scaleDown = 0.92f) { haptics.tick(); selected = i }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(mk.label, style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold), color = if (sel) c.keyText else mk.color)
                    }
                }
            }
        }
        InsetGroup(header = "Hook loads") {
            row { ValueRow("Up-jarring", j.upJarHookLoad, 1, "klbs", emphasis = true, valueColor = c.green) }
            row { ValueRow("Cocking up", j.cockUpHookLoad, 1, "klbs") }
            row { ValueRow("Down-jarring", j.downJarHookLoad, 1, "klbs", emphasis = true, valueColor = tint) }
            row { ValueRow("Cocking down", j.cockDownHookLoad, 1, "klbs") }
            row { ValueRow("BHA weight in mud below jar", j.belowJarBuoyedWeight, 2, "klbs") }
        }
        InsetGroup(header = "Recorded weights", footer = "Use drag to add extra force in deviated wells.") {
            row { NumberRow("Last pick-up weight", d.pickUpWeight, { v -> vm.update { it.copy(pickUpWeight = v) } }, "klbs") }
            row { NumberRow("Last slack-off weight", d.slackOffWeight, { v -> vm.update { it.copy(slackOffWeight = v) } }, "klbs") }
            row { NumberRow("Drag", d.drag, { v -> vm.update { it.copy(drag = v) } }, "klbs") }
        }
        InsetGroup(header = "Jar settings", footer = "From the jar manual. Down-latch is typically 40–50 % of up-latch.") {
            row { NumberRow("Up-latch setting", d.upLatch, { v -> vm.update { it.copy(upLatch = v) } }, "klbs") }
            row { NumberRow("Down-latch setting", d.downLatch, { v -> vm.update { it.copy(downLatch = v) } }, "klbs") }
            row { NumberRow("Internal jar friction", d.jarFriction, { v -> vm.update { it.copy(jarFriction = v) } }, "klbs") }
        }
        InsetGroup(header = "Pump open force") {
            row { ToggleRow("Jarring with circulation", d.jarWithCirculation, { v -> vm.update { it.copy(jarWithCirculation = v) } }) }
            row { NumberRow("Pump open area", d.pumpOpenArea, { v -> vm.update { it.copy(pumpOpenArea = v) } }, "in²", sub = "Check the jar manual") }
            row { ValueRow("Bit pressure drop", j.bitPressureDrop, 1, "psi") }
            row { ValueRow("Pump open force", j.pumpOpenForce, 2, "klbs", emphasis = true) }
        }
        NozzleSection(d, vm, j.tfa)
    }
}

@Composable
private fun NozzleSection(d: WellData, vm: AppViewModel, tfa: Double?) {
    val c = Theme.colors
    InsetGroup(header = "Bit nozzles", footer = "Bit pressure drop uses this flow rate and the current mud weight (${fmt(d.mudWeight, 1)} ppg).") {
        row { NumberRow("Flow rate", d.bitFlowRate, { v -> vm.update { it.copy(bitFlowRate = v) } }, "gpm") }
        // Bits & LCM has twelve nozzle cells, so twelve is the most the bit can carry here too.
        val total = d.nozzles.sumOf { it.count }
        d.nozzles.forEachIndexed { i, g ->
            row("n$i") {
                Column {
                    StepperRow(
                        "Nozzles", g.count,
                        { n ->
                            vm.update { w ->
                                w.copy(nozzleSlots = null, nozzles = if (n <= 0) w.nozzles.filterIndexed { k, _ -> k != i } else w.nozzles.mapIndexed { k, x -> if (k == i) x.copy(count = n) else x })
                            }
                        },
                        min = 0, max = (12 - (total - g.count)).coerceAtLeast(g.count),
                    )
                    NumberRow("Size", g.size32, { v -> vm.update { w -> w.copy(nozzleSlots = null, nozzles = w.nozzles.mapIndexed { k, x -> if (k == i) x.copy(size32 = v) else x }) } }, "/32″")
                }
            }
        }
        if (total < 12) row("addnozzle") {
            TextRow("Add nozzle size", "＋", valueColor = c.accent, onClick = {
                vm.update { w -> w.copy(nozzleSlots = null, nozzles = w.nozzles + NozzleGroup(1, 12.0)) }
            })
        }
        row("tfa") { ValueRow("Total flow area", tfa, 4, "in²", emphasis = true) }
    }
}

// ================================================================== Bending stiffness

private val bsrFormulas = listOf(
    Formula("Section modulus term", "Z = (OD⁴ − ID⁴) ÷ OD"),
    Formula("Bending stiffness ratio", "BSR = Z(larger pipe) ÷ Z(smaller pipe)"),
    Formula("Guidance", "BSR ≤ 3.5  larger holes / high torque\nBSR ≤ 5.5  normal conditions"),
)

@Composable
fun BsrScreen(vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val d = vm.data
    val r = vm.results
    val bsr = r.bsr.bsr
    val tint = Modules.Bsr.tintOf(c)
    val haptics = rememberHaptics()
    fun status(v: Double) = when {
        v <= 3.5 -> Status.OK
        v <= 5.5 -> Status.WARN
        else -> Status.BAD
    }
    ModuleScreen(Modules.Bsr, onBack, bsrFormulas) {
        Card {
            ArcGauge(
                bsr, 0.0, 10.0,
                listOf(GaugeBand(0.0, 3.5, c.green), GaugeBand(3.5, 5.5, c.orange), GaugeBand(5.5, 10.0, c.red)),
                Modifier.fillMaxWidth().height(190.dp), ticks = 10,
            )
            val st = bsr?.let { status(it) }
            HeroNumber(
                "Bending stiffness ratio", bsr, 3, "", if (st != null) statusColor(st) else tint,
                Modifier.align(Alignment.CenterHorizontally),
                centered = true,
                caption = when (st) {
                    Status.OK -> "Good for large holes and high torque"
                    Status.WARN -> "Acceptable for normal conditions only"
                    Status.BAD -> "Too stiff a transition — add a crossover size"
                    null -> "Enter both pipe sizes"
                },
            )
        }
        InsetGroup(header = "Larger pipe (below)") {
            row { NumberRow("OD", d.bsrLargeOd, { v -> vm.update { it.copy(bsrLargeOd = v) } }, "in") }
            row { NumberRow("ID", d.bsrLargeId, { v -> vm.update { it.copy(bsrLargeId = v) } }, "in") }
            row { ValueRow("Z", r.bsr.zLarge, 2, "in³") }
        }
        InsetGroup(header = "Smaller pipe (above)") {
            row { NumberRow("OD", d.bsrSmallOd, { v -> vm.update { it.copy(bsrSmallOd = v) } }, "in") }
            row { NumberRow("ID", d.bsrSmallId, { v -> vm.update { it.copy(bsrSmallId = v) } }, "in") }
            row { ValueRow("Z", r.bsr.zSmall, 2, "in³") }
        }
        if (r.bsrTransitions.isNotEmpty()) {
            InsetGroup(header = "Transitions in your drill string", footer = "IDs come from the capacities you entered. Tap one to load it into the calculator.") {
                r.bsrTransitions.forEach { tr ->
                    row {
                        val s = status(tr.bsr)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    haptics.tick()
                                    val big = if (tr.lower.tubular.od >= tr.upper.tubular.od) tr.lower else tr.upper
                                    val small = if (big === tr.lower) tr.upper else tr.lower
                                    vm.update {
                                        it.copy(
                                            bsrLargeOd = big.tubular.od, bsrLargeId = big.internalId ?: 0.0,
                                            bsrSmallOd = small.tubular.od, bsrSmallId = small.internalId ?: 0.0,
                                        )
                                    }
                                }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${fmtInches(tr.upper.tubular.od)} ${tr.upper.tubular.type.label} → ${fmtInches(tr.lower.tubular.od)} ${tr.lower.tubular.type.label}",
                                    style = AppType.body, color = c.label,
                                )
                                Text("at ${fmt(tr.upper.bottomMd, 0)} ft MD", style = AppType.footnote, color = c.secondaryLabel)
                            }
                            Text(fmt(tr.bsr, 2), style = AppType.numberHeadline, color = statusColor(s))
                        }
                    }
                }
            }
        }
    }
}
