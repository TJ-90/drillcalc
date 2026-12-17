package com.drillcalc.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.share.rememberReportSharer
import com.drillcalc.app.ui.components.Card
import com.drillcalc.app.ui.components.DASH
import com.drillcalc.app.ui.components.GroupScope
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.HeroNumber
import com.drillcalc.app.ui.components.Hint
import com.drillcalc.app.ui.components.InsetGroup
import com.drillcalc.app.ui.components.MenuRow
import com.drillcalc.app.ui.components.ModuleScaffold
import com.drillcalc.app.ui.components.OptionalNumberField
import com.drillcalc.app.ui.components.OptionalNumberRow
import com.drillcalc.app.ui.components.SegmentRow
import com.drillcalc.app.ui.components.StatTile
import com.drillcalc.app.ui.components.TextBox
import com.drillcalc.app.ui.components.TextFieldRow
import com.drillcalc.app.ui.components.TextRow
import com.drillcalc.app.ui.components.ToneColors
import com.drillcalc.app.ui.components.ValueRow
import com.drillcalc.app.ui.components.WarningBox
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.fmtInput
import com.drillcalc.app.ui.components.fmtInputGrouped
import com.drillcalc.app.ui.components.inputBox
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.components.rememberHaptics
import com.drillcalc.app.ui.components.toneColors
import com.drillcalc.app.ui.components.toneHighlight
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Dimens
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.viz.BoreDiagram
import com.drillcalc.app.ui.viz.ChartSeries
import com.drillcalc.app.ui.viz.FigureView
import com.drillcalc.app.ui.viz.LegendDot
import com.drillcalc.app.ui.viz.LineChart
import com.drillcalc.app.ui.viz.PlugDiagram
import com.drillcalc.core.KillSheet
import com.drillcalc.core.KickReadings as KickInputs
import com.drillcalc.core.WellData
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.spec.Bore
import com.drillcalc.core.spec.Chart
import com.drillcalc.core.spec.Check
import com.drillcalc.core.spec.CheckLevel
import com.drillcalc.core.spec.FigureRef
import com.drillcalc.core.spec.Column as SpecColumn
import com.drillcalc.core.spec.Input
import com.drillcalc.core.spec.Item
import com.drillcalc.core.spec.Link
import com.drillcalc.core.spec.Note
import com.drillcalc.core.spec.Output
import com.drillcalc.core.spec.Pick
import com.drillcalc.core.ExcelTime
import com.drillcalc.core.spec.Plug
import com.drillcalc.core.spec.Section
import com.drillcalc.core.spec.SheetSpec
import com.drillcalc.core.spec.Table
import com.drillcalc.core.spec.Tone
import com.drillcalc.core.spec.WellDifference
import com.drillcalc.core.spec.WellFill
import com.drillcalc.core.spec.ReportSource
import com.drillcalc.core.spec.Reports
import com.drillcalc.core.spec.cells
import com.drillcalc.core.spec.isDetail
import com.drillcalc.core.spec.linkTarget
import com.drillcalc.core.spec.pickTable
import com.drillcalc.core.spec.range
import com.drillcalc.core.spec.ref
import com.drillcalc.core.spec.visibleRows
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

// ------------------------------------------------------------------ value formatting

internal fun serialToText(serial: Double): String = ExcelTime.serialToText(serial) ?: DASH

private fun CellValue?.number(): Double? = (this as? CellValue.Num)?.v

/** A result as text: numbers to [dp] decimals, text as is, an error as its Excel code, an empty cell as a dash. */
internal fun CellValue?.display(dp: Int, kind: String = "number"): String = when (this) {
    is CellValue.Num -> if (kind == "datetime") serialToText(v) else fmt(v, dp)
    is CellValue.Text -> s.ifBlank { DASH }
    is CellValue.Bool -> if (b) "Yes" else "No"
    is CellValue.Err -> code            // "#DIV/0!" tells the engineer why there is no number; a dash would not
    CellValue.Blank, null -> DASH
}

/** A cell's value as the option text it would match in a choice list. */
internal fun CellValue?.choiceText(): String = when (this) {
    is CellValue.Text -> s
    is CellValue.Num -> fmtInput(v)
    is CellValue.Bool -> if (b) "TRUE" else "FALSE"
    else -> ""
}

/** What a text input shows: the text, or a number to four decimals. */
private fun CellValue?.textInputText(): String = (this as? CellValue.Text)?.s ?: (this as? CellValue.Num)?.let { display(4) } ?: ""

/** A value as the input box of its [kind] shows it at rest, so a report reads as the screen does. */
internal fun CellValue?.inputText(kind: String): String = when (kind) {
    "number" -> number()?.let { fmtInputGrouped(it) } ?: ""
    "text" -> textInputText()
    "datetime" -> number()?.let { serialToText(it) } ?: ""
    else -> choiceText()
}

internal fun tintOf(name: String, c: com.drillcalc.app.ui.theme.AppColors): Color = when (name) {
    "red" -> c.red
    "orange" -> c.orange
    "yellow" -> c.yellow
    "green" -> c.green
    "mint" -> c.mint
    "teal" -> c.teal
    "cyan" -> c.cyan
    "indigo" -> c.indigo
    "purple" -> c.purple
    "pink" -> c.pink
    "brown" -> c.brown
    "gray" -> c.gray
    else -> c.blue
}

fun SheetSpec.asModule(): ModuleSpec = ModuleSpec(id, title, blurb, sheetIcon(icon)) { tintOf(tint, it) }

// ------------------------------------------------------------------ screen

/** State a sheet screen's rows read: evaluated values, which cells hold formulas, and how to write a cell. */
private class SheetState(
    val spec: SheetSpec,
    val vm: AppViewModel,
    val values: Map<CellRef, CellValue>,
    val formulas: Map<CellRef, String?>,
) {
    /** What an input shows: what the user typed if anything, else the workbook's value. */
    fun input(ref: CellRef): CellValue? = vm.sheetInputs[ref] ?: values[ref]
    fun isFormula(ref: CellRef): Boolean = formulas[ref] != null

    /** What a PDF needs: the number formats the rows above use, over [values] evaluated from [typed] and [data]. */
    fun reportSource(values: Map<CellRef, CellValue>, typed: Map<CellRef, CellValue>, data: WellData) = ReportSource(
        values, typed, formulas,
        linkEditable = { WellDataCells.isEditable(data, it) },
        showResult = { v, dp, kind -> v.display(dp, kind) },
        showInput = { v, kind -> v.inputText(kind) },
    )
    fun set(ref: CellRef, value: CellValue) = vm.setCell(ref, value)
    fun setNumber(ref: CellRef, v: Double?) = set(ref, v?.let { CellValue.Num(it) } ?: CellValue.Blank)
    fun setText(ref: CellRef, s: String) = set(ref, if (s.isEmpty()) CellValue.Blank else CellValue.Text(s))

    /** A picked option: numbers are written as numbers, so a "1 / 2 / 3" drop-down still compares equal to 2. */
    fun setChoice(ref: CellRef, s: String) = s.toDoubleOrNull()?.let { setNumber(ref, it) } ?: setText(ref, s)
}

/** What a sheet screen has loaded, tagged with its sheet so a screen switched to another sheet never reads the old one's. */
private fun <T> Pair<SheetSpec, Map<CellRef, T>>.of(spec: SheetSpec): Map<CellRef, T> = if (first === spec) second else emptyMap()

private data class ReadingState(
    val sheetId: String,
    val entered: Map<String, Double?>,
    val influxPressure: CellValue?,
    val pressureCell: String?,
    val complete: Boolean,
)

private fun SheetSpec.readingsReady(vm: AppViewModel): Boolean = when {
    KillSheet.byId(id) != null -> vm.kickReady
    id == "influx-analysis" -> vm.reading("D11") != null && vm.sheetInputs[ref("C6")] is CellValue.Num && vm.reading("D13") != null
    id == "volumetric-method" -> vm.reading("D11") != null && vm.reading("D12") != null && vm.reading("D13") != null
    else -> true
}

private val influxResults = setOf(
    "H5", "H6", "H7", "H12", "H13", "H14", "H15", "H16", "H19", "H30", "H36", "C19", "C20", "C21", "C23",
)

private fun SheetSpec.withoutMissingReadings(vm: AppViewModel, values: Map<CellRef, CellValue>): Map<CellRef, CellValue> {
    val sidpp = vm.reading("D11") != null
    val sicp = vm.reading("D12") != null
    val scr = vm.reading(vm.scrAddress) != null && !vm.scrAmbiguous
    return when (id) {
        "volumetric-method" -> if (sidpp) values else values.filterKeys { it.addr != "C19" && !it.addr.startsWith("M") }
        "influx-analysis" -> values.filterKeys { it.addr !in influxResults }
        else -> values.filterKeys { cell ->
            when (cell.addr) {
                "AA1" -> sicp
                "AA2" -> sidpp && sicp
                "G59" -> id != KillSheet.VERTICAL.id || scr
                "B17", "B53" -> id != KillSheet.DEVIATED.id || scr
                "C11" -> id != KillSheet.LINER.id || scr
                else -> true
            }
        }
    }
}

/**
 * A sheet calculator. [entry] lends its title, icon and tint to the screen's chrome when one screen stands for
 * several sheets, and [header] sits above the sheet's own content.
 */
@Composable
fun SheetScreen(spec: SheetSpec, vm: AppViewModel, onBack: () -> Unit, entry: ModuleSpec? = null, header: @Composable () -> Unit = {}) {
    val c = Theme.colors
    val module = remember(spec) { spec.asModule() }
    val tint = module.tintOf(c)
    val chrome = entry ?: module
    val cells = remember(spec) { spec.cells() }
    val loadedFormulas by produceState(spec to emptyMap<CellRef, String?>(), spec) { value = spec to vm.formulas(cells) }
    val kill = KillSheet.byId(spec.id) != null
    val wellData = vm.data
    val typedInputs = vm.sheetInputs
    val readings = ReadingState(
        sheetId = spec.id,
        entered = vm.enteredReadings.associateWith(vm::reading),
        influxPressure = typedInputs[KickInputs.influx],
        pressureCell = if (kill) vm.scrAddress else null,
        complete = spec.readingsReady(vm),
    )
    val loadedValues by produceState(
        readings to emptyMap<CellRef, CellValue>(), readings, wellData, typedInputs,
    ) {
        value = readings to vm.evaluate(cells, wellData, typedInputs, readings.entered.keys)
    }
    val formulas = loadedFormulas.of(spec)
    val raw = if (formulas.isNotEmpty() && loadedValues.first == readings) loadedValues.second else emptyMap()
    val ready = readings.complete && raw.isNotEmpty()
    val values = if (readings.complete) raw else spec.withoutMissingReadings(vm, raw)
    val state = SheetState(spec, vm, values, formulas)
    val showHeadline = ready || spec.id == "volumetric-method"
    val kickIndex = remember(spec) {
        KickInputs.inputSection(spec)
    }
    val sections = remember(spec) { SheetSections(spec) }
    val haptics = rememberHaptics()
    val focus = LocalFocusManager.current
    val sharer = rememberReportSharer()
    val scope = rememberCoroutineScope()
    // The sections whose working the user has opened, by position in the spec. A report prints the same ones.
    var expanded by rememberSaveable(spec.id) { mutableStateOf(emptyList<Int>()) }
    // Where the headline's card ends on the display. Written as the page scrolls and read only through
    // [heroGone], which only the pinned line reads: scrolling recomposes that line, never this screen.
    val barBottom = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this) + 48.dp.toPx() }
    var heroBottom by remember(spec) { mutableFloatStateOf(Float.MAX_VALUE) }
    val heroGone by remember(spec, barBottom) { derivedStateOf { heroBottom < barBottom } }
    // The worst message a section on screen is raising, for the mark beside the pinned headline.
    val raised = spec.sections.filter { !it.detail && it.applies(spec, values) }.flatMap { it.items }.filterIsInstance<Check>()
        .filter { it.message(values[spec.ref(it.cell)]) != null }.map { it.level }
    val worst = if (CheckLevel.STOP in raised) CheckLevel.STOP else raised.firstOrNull()
    val headline = spec.hero.takeIf { showHeadline && values.isNotEmpty() }
    // After the well's values are taken: the typed inputs as that left them, and what each input held before
    // (null = the workbook's own value). While the typed inputs are still that same map, the tap can be undone.
    var taken by remember(spec) { mutableStateOf<Pair<Map<CellRef, CellValue>, Map<CellRef, CellValue?>>?>(null) }
    val pinned: (@Composable () -> Unit)? = if (headline == null) null else (@Composable {
        val v = values[spec.ref(headline.cell)]
        PinnedAnswer(headline.label, v.display(headline.dp), headline.unit?.takeIf { v is CellValue.Num }, headline.toneOf(spec, values)?.let { toneColors(it) }, worst)
    })

    ModuleScaffold(
        id = chrome.id,
        screenId = spec.id,
        modifier = if (state.formulas.isNotEmpty() && values.isNotEmpty()) Modifier.testTag("ready-${spec.id}") else Modifier,
        title = chrome.title,
        icon = chrome.icon,
        tint = chrome.tintOf(c),
        onBack = onBack,
        formulas = emptyList(),
        subtitle = spec.blurb,
        notes = spec.notes.ifEmpty { listOf("Sheet: ${spec.sheet}") },
        source = "the ${spec.sheet} sheet",
        // Once the headline has scrolled away, the bar carries it: the answer stays in sight while inputs change.
        pinned = pinned,
        pinnedVisible = { heroGone },
        bottomBar = { scroll -> sections.Bar(scroll, barBottom, pinned != null, raw.isNotEmpty()) },
    ) {
        header()
        // Keyed on the sheet so a screen that swaps sheets in place starts every box afresh: a box that kept its
        // focus and text for a cell of the old sheet would write that text into a cell of the new one.
        key(spec) {
            if (kill) {
                Column(sections.kick.anchor, verticalArrangement = Arrangement.spacedBy(16.dp)) { KickReadings(vm) }
            } else if (!readings.complete) {
                Hint("Enter SIDPP, SICP and pit gain for the full results and PDF. These readings clear when the app closes.", Modifier.padding(horizontal = Dimens.screenPadding))
            }
            val keyResults = if (showHeadline) spec.keyResults(values) else emptyList()
            val tiles = keyResults.filter { values[spec.ref(it.cell)] is CellValue.Num }
                .take(if (spec.hero == null) 3 else 2)
            val resultAnchor = if (values.isNotEmpty()) sections.results.anchor else Modifier
            if (showHeadline) spec.hero?.let { hero ->
                val v = values[spec.ref(hero.cell)]
                val tone = hero.toneOf(spec, values)?.let { toneColors(it) }
                Card(resultAnchor.onGloballyPositioned { heroBottom = it.positionInWindow().y + it.size.height }) {
                    HeroNumber(
                        hero.label, v.number(), hero.dp, hero.unit?.takeIf { v is CellValue.Num } ?: "", tint,
                        caption = hero.hint, text = v.display(hero.dp), valueColor = tone?.ink,
                    )
                }
            }
            if (tiles.isNotEmpty()) {
                Row(
                    (if (spec.hero == null) resultAnchor else Modifier).fillMaxWidth().padding(horizontal = Dimens.screenPadding),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tiles.forEach { item ->
                        key(item.cell) {
                            val value = values[spec.ref(item.cell)].number()
                            val tone = item.toneOf(spec, values)?.let { toneColors(it) }
                            StatTile(item.label, value, item.dp, item.unit.orEmpty(), Modifier.weight(1f), tint = tone?.ink)
                        }
                    }
                }
            }
            // Cases the workbook could not choose between (an input in error) would otherwise just be missing.
            // Not animated in place: a row that is there but folded away would still take its gap between sections.
            if (spec.noCaseApplies(values)) WarningRow(CheckLevel.WARN, SheetSpec.NO_CASE)
            val details = keyResults.filter { it !in tiles || it.hint != null }
            if (details.isNotEmpty()) {
                InsetGroup(
                    modifier = if (spec.hero == null && tiles.isEmpty()) resultAnchor else Modifier,
                    header = SheetSpec.KEY_TITLE,
                ) { details.forEach { item -> row("key-${item.cell}") { RowItem(item, state) } } }
            }
            // Well data entered once: offered here, written only when the user takes it.
            val differences = if (values.isEmpty()) emptyList() else WellFill.differences(spec, vm.data, values, state::input)
            if (differences.isNotEmpty()) {
                WellFillRow(vm.wellName, differences) {
                    haptics.click()
                    // A focused box keeps showing what was typed; release it so every box shows the value taken.
                    focus.clearFocus()
                    val before = differences.associate { it.ref to vm.sheetInputs[it.ref] }
                    differences.forEach { state.setNumber(it.ref, it.well) }
                    taken = vm.sheetInputs to before
                }
            } else {
                // Taking the well's values can be taken back, until something else is typed on this calculator.
                taken?.takeIf { it.first === vm.sheetInputs }?.let { (_, before) ->
                    WellTakenRow(vm.wellName, before.size) {
                        haptics.click()
                        focus.clearFocus()
                        before.forEach { (ref, value) -> vm.setCell(ref, value) }
                        taken = null
                    }
                }
            }
            spec.sections.forEachIndexed { index, section ->
                if (kill && (index == kickIndex || (!ready && index > kickIndex))) return@forEachIndexed
                key(index) {
                    // A section for one case is on screen only while the workbook says that case applies, and a
                    // section that is only a drawing only while there is something to draw.
                    if (section.applies(spec, values) && section.items.any { !it.isDrawing || it.drawable(spec, values) }) {
                        val open = index in expanded
                        val toggle = { expanded = if (open) expanded - index else expanded + index }
                        val anchor = sections.byIndex[index]?.anchor ?: Modifier
                        if (section.whenIs != null) Appearing { SectionView(section, state, tint, open, toggle, anchor) }
                        else SectionView(section, state, tint, open, toggle, anchor)
                    }
                }
            }
            if (ready) InsetGroup(sections.report.anchor) {
                row {
                    TextRow("Share as PDF", "Report ›", valueColor = c.accent, onClick = {
                        val well = vm.wellName
                        val generated = ExcelTime.nowText()
                        scope.launch {
                            // Inputs, well data and results are read together, so the report never pairs
                            // inputs from after an edit with results from before it.
                            if (!spec.readingsReady(vm)) return@launch
                            val typed = vm.sheetInputs
                            val data = vm.data
                            val recorded = vm.enteredReadings
                            sharer.share {
                                val fresh = vm.evaluate(cells, data, typed, recorded)
                                check(fresh.isNotEmpty()) { "sheet did not evaluate" }
                                Reports.build(spec, state.reportSource(fresh, typed, data), spec.title, well, generated, expanded.toSet())
                            }
                        }
                    })
                }
            }
        }
    }
}

/** Content that fades in as it first appears: a section for one case, when its case starts to apply. */
@Composable
private fun Appearing(content: @Composable () -> Unit) {
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) { fade.animateTo(1f, tween(280)) }
    Box(Modifier.graphicsLayer { alpha = fade.value }) { content() }
}

private val Item.isDrawing: Boolean get() = this is Plug || this is Bore || this is FigureRef

/** Whether a drawing has something to draw for these values. */
private fun Item.drawable(spec: SheetSpec, values: Map<CellRef, CellValue>): Boolean = when (this) {
    is Plug -> scene(spec, values) != null
    is Bore -> scene(spec, values) != null
    is FigureRef -> figure() != null
    else -> false
}

/** The headline as the navigation bar carries it: its name, its value in its tone, and a mark while a warning is up. */
@Composable
private fun PinnedAnswer(label: String, value: String, unit: String?, tone: ToneColors?, warning: CheckLevel?) {
    val c = Theme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (warning != null) {
            val stop = warning == CheckLevel.STOP
            Icon(if (stop) Icons.Rounded.Error else Icons.Rounded.Warning, if (stop) "Stop" else "Warning", tint = if (stop) c.red else c.orange, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, style = AppType.footnote, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Row(if (tone != null) Modifier.toneHighlight(tone.highlight) else Modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(value, style = AppType.numberHeadline, color = tone?.ink ?: c.label, maxLines = 1)
            if (unit != null && value != DASH) Text(unit, style = AppType.footnote, color = tone?.ink ?: c.secondaryLabel, modifier = Modifier.padding(start = 4.dp))
        }
    }
}

/**
 * The offer to take the well's values: which inputs hold something else, what the well holds for each, and one
 * button that writes them all. It goes away once they match and comes back when the well data changes.
 */
@Composable
private fun WellFillRow(well: String, differences: List<WellDifference>, onFill: () -> Unit) {
    val c = Theme.colors
    val what = differences.joinToString("\n") { d -> "${d.name} ${fmtInputGrouped(d.well)}" + (d.input.unit?.let { " $it" } ?: "") }
    InsetGroup(footer = "From Well & Hole. Nothing here changes until you tap Use.") {
        row {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Link, null, tint = c.accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Use $well’s data", style = AppType.body.copy(fontWeight = FontWeight.Medium), color = c.label)
                    // Every line is shown: the button writes each of these values, so none may be cut off.
                    Text(what, style = AppType.footnote, color = c.secondaryLabel)
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "Use", style = AppType.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.keyText,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(c.keyBg)
                        .pressable(scaleDown = 0.92f, haptic = false, onClick = onFill)
                        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
}

/** What stands where the offer was once it is taken: how many values came from the well, and a way to take that back. */
@Composable
private fun WellTakenRow(well: String, count: Int, onUndo: () -> Unit) {
    val c = Theme.colors
    InsetGroup {
        row {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Link, null, tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(
                    if (count == 1) "1 value taken from $well" else "$count values taken from $well",
                    style = AppType.body, color = c.label, modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Undo", style = AppType.subhead.copy(fontWeight = FontWeight.SemiBold), color = c.accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(c.accent.copy(alpha = 0.14f))
                        .pressable(scaleDown = 0.92f, haptic = false, onClick = onUndo)
                        .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }
    }
}

/** The row that opens and closes a section's working. [title] = the row stands for a whole section and carries its name. */
@Composable
private fun DisclosureRow(label: String, open: Boolean, title: Boolean, onClick: () -> Unit) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .clickable {
                haptics.tick()
                onClick()
            }
            .heightIn(min = Dimens.rowMinHeight)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = AppType.body, color = if (title) c.label else c.accent, modifier = Modifier.weight(1f))
        Icon(
            if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, if (open) "Hide" else "Show",
            tint = if (title) c.tertiaryLabel else c.accent, modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * Rows (inputs, results, links, notes) are grouped into one card; a table, chart, drawing or warning ends the card
 * and gets its own. A warning is there only while the workbook raises it. Working stays folded until [open]: a
 * section that is all working shows as one row with its name, and one with some working ends in "Show working".
 */
@Composable
private fun SectionView(section: Section, state: SheetState, tint: Color, open: Boolean, onToggle: () -> Unit, modifier: Modifier) {
    val c = Theme.colors
    if (section.detail && !open) {
        InsetGroup(modifier) { row { DisclosureRow(section.title.orEmpty(), open = false, title = true, onClick = onToggle) } }
        return
    }
    val foldable = section.detail || section.items.any { it.isDetail }
    val blocks = remember(section, open) {
        val out = mutableListOf<List<Item>>()
        var rows = mutableListOf<Item>()
        for (item in if (open) section.items else section.items.filterNot { it.isDetail }) {
            if (item is Table || item is Chart || item is Check || item.isDrawing) {
                if (rows.isNotEmpty()) out += rows
                rows = mutableListOf()
                out += listOf(item)
            } else rows += item
        }
        if (rows.isNotEmpty()) out += rows
        out
    }
    // The section's title and footer belong to its first and last block that is not a warning.
    val titled = blocks.indexOfFirst { it.singleOrNull() !is Check }
    val footed = blocks.indexOfLast { it.singleOrNull() !is Check }
    // "Show working" closes the section's last card of rows; a section that ends in a table gets a card for it.
    val folding = blocks.lastIndex.takeIf { foldable && it >= 0 && blocks[it].first().let { i -> i !is Table && i !is Chart && i !is Check && !i.isDrawing } }
    val foldLabel = if (open) "Hide working" else "Show working"
    // The 12 dp between blocks is padding inside each block, so a warning that is not showing leaves no gap behind.
    var shown = false
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            val header = section.title.takeIf { index == titled }
            val footer = section.footer.takeIf { index == footed }
            val single = block.singleOrNull()
            val gap = if (shown) 12.dp else 0.dp
            if (single is Check) {
                val message = single.message(state.values[state.spec.ref(single.cell)])
                AnimatedVisibility(message != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    WarningRow(single.level, message, Modifier.padding(top = gap))
                }
                if (message != null) shown = true
                return@forEachIndexed
            }
            // A drawing with nothing to draw (a depth is missing) takes no room.
            val plug = (single as? Plug)?.scene(state.spec, state.values)
            val bore = (single as? Bore)?.scene(state.spec, state.values)
            val figure = (single as? FigureRef)?.figure()
            if (single != null && single.isDrawing && plug == null && bore == null && figure == null) return@forEachIndexed
            shown = true
            Column(Modifier.padding(top = gap)) {
                if (single is Table || single is Chart || (single != null && single.isDrawing)) {
                    if (header != null) {
                        Text(header, style = AppType.headline, color = c.secondaryLabel, modifier = Modifier.padding(start = 32.dp, bottom = 7.dp))
                    }
                    when {
                        single is Table -> TableView(single, state)
                        single is Chart -> ChartView(single, state, tint)
                        plug != null -> Card { PlugDiagram(plug) }
                        bore != null -> Card { BoreDiagram(bore) }
                        figure != null -> Card { FigureView(figure) }
                    }
                    if (footer != null) {
                        Text(footer, style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 7.dp))
                    }
                } else {
                    InsetGroup(header = header, footer = footer) {
                        block.forEach { item ->
                            // A table-driven pick is one row per column it narrows by.
                            if (item is Pick) item.by.indices.forEach { level -> row("pick-${item.cell}-$level") { PickRow(item, level, state) } }
                            else row { RowItem(item, state) }
                        }
                        if (index == folding) row("working") { DisclosureRow(foldLabel, open, title = false, onClick = onToggle) }
                    }
                }
            }
        }
        if (foldable && folding == null) {
            InsetGroup(Modifier.padding(top = if (shown) 12.dp else 0.dp)) {
                row { DisclosureRow(foldLabel, open, title = false, onClick = onToggle) }
            }
        }
    }
}

/**
 * A message from the workbook: a tinted row, amber for a warning and red for a stop. The last message stays on
 * screen while the row folds away, so it does not empty out as it goes.
 */
@Composable
private fun WarningRow(level: CheckLevel, message: String?, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf(message.orEmpty()) }
    if (message != null && message != last) last = message
    WarningBox(last, stop = level == CheckLevel.STOP, modifier = modifier.padding(horizontal = Dimens.screenPadding))
}

@Composable
private fun RowItem(item: Item, state: SheetState) {
    val c = Theme.colors
    val spec = state.spec
    when (item) {
        is Input -> {
            val ref = spec.ref(item.cell)
            // An input the well also holds: marked while it matches, and told the well's value while it does not.
            val well = WellFill.wellValue(item, state.vm.data)?.takeIf { state.values.isNotEmpty() }
            val same = well != null && state.input(ref).number() == well
            val note = well?.takeIf { !same }?.let { "${state.vm.wellName}: ${fmtInputGrouped(it)}" + (item.unit?.let { u -> " $u" } ?: "") }
            val sub = listOfNotNull(item.hint, note).joinToString(" · ").ifEmpty { null }
            InputRow(item.label, item.unit, sub, item.kind, item.choices, ref, state, linked = false, marked = same)
        }
        is Output -> {
            val v = state.values[spec.ref(item.cell)]
            val tone = item.toneOf(spec, state.values)
            if (v is CellValue.Num) ValueRow(item.label, v.v, item.dp, item.unit, sub = item.hint, emphasis = item.strong, tone = tone)
            else TextResultRow(item.label, v.display(item.dp), item.hint, tone)
        }
        is Link -> {
            val ref = spec.ref(item.cell)
            val target = linkTarget(state.formulas[ref])
            val v = state.values[ref]
            if (target != null && target.sheet == WellDataCells.INPUT && target.addr in KickInputs.shutIn) {
                OptionalNumberRow(item.label, state.vm.reading(target.addr), { state.vm.setReading(target.addr, it) }, item.unit, linked = true)
            } else if (item.override) {
                // Follows its source until a value is typed here; clearing the box goes back to following it.
                OptionalNumberRow(
                    item.label, state.input(ref).number(),
                    { typed -> if (typed == null) state.vm.setCell(ref, null) else state.setNumber(ref, typed) },
                    item.unit, sub = if (ref in state.vm.sheetInputs) "Typed here" else "Follows the linked value",
                )
            } else if (target != null && WellDataCells.isEditable(state.vm.data, target) && v is CellValue.Num) {
                InputRow(item.label, item.unit, null, "number", emptyList(), target, state, linked = true)
            } else {
                LinkedValueRow(item.label, v.display(item.dp), item.unit.takeIf { v is CellValue.Num })
            }
        }
        is Note -> Text(item.text, style = AppType.subhead, color = c.secondaryLabel, modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
        is Table, is Chart, is Check, is Pick, is Plug, is Bore, is FigureRef -> Unit
    }
}

private val wellSizes = setOf("D1", "D6", "D8", "M75", "M76") + (44..50).map { "B$it" }

@Composable
private fun InputRow(label: String, unit: String?, hint: String?, kind: String, choices: List<String>, ref: CellRef, state: SheetState, linked: Boolean, marked: Boolean = false) {
    val current = when {
        linked -> state.values[ref] ?: WellDataCells.get(state.vm.data, ref)
        ref == KickInputs.influx -> state.vm.sheetInputs[ref]
        else -> state.input(ref)
    }
    when (kind) {
        "choice" -> {
            val text = current.choiceText()
            val selected = choices.indexOfFirst { it.equals(text, ignoreCase = true) }
            if (choices.size in 2..3 && choices.all { it.length <= 12 }) {
                SegmentRow(label, choices, selected.coerceAtLeast(0), { state.setChoice(ref, choices[it]) }, sub = hint, linked = linked)
            } else {
                MenuRow(label, choices, choices.getOrNull(selected) ?: text, { it }, { state.setChoice(ref, it) }, sub = hint)
            }
        }
        "text" -> TextFieldRow(label, current.textInputText(), { state.setText(ref, it) }, maxLength = 40)
        "datetime" -> DateTimeRow(label, current.number()) { state.setNumber(ref, it) }
        else -> OptionalNumberRow(
            label, current.number(), { state.setNumber(ref, it) }, unit, sub = hint, linked = linked || marked,
            positive = ref.sheet == WellDataCells.INPUT && ref.addr in wellSizes,
        )
    }
}

/** A pick-row value: numbers with thousands separators ("2,000"), text as is. */
private fun CellValue?.pickText(): String = when (this) {
    is CellValue.Num -> fmtInputGrouped(v)
    is CellValue.Text -> s.ifBlank { DASH }
    else -> DASH
}

/**
 * One picker of a [Pick]: the current choice in a blue box, and a menu of what the earlier pickers leave on offer.
 * Choosing writes the chosen table row's entry into the pick's cell; the other pickers follow the new row.
 */
@Composable
private fun PickRow(pick: Pick, level: Int, state: SheetState) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    val by = pick.by[level]
    val ref = state.spec.ref(pick.cell)
    val table = remember(state.values) { state.spec.pickTable(pick, state.values) }
    val choices = table.choicesOf(table.rowOf(state.input(ref)))
    val options = table.options(level, choices)
    val current = choices[level]
    var open by remember { mutableStateOf(false) }
    Box {
        Column(
            Modifier.fillMaxWidth().clickable(enabled = options.isNotEmpty()) { open = true }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(by.label, style = AppType.footnote, color = c.secondaryLabel)
            Row(Modifier.fillMaxWidth().inputBox(false), verticalAlignment = Alignment.CenterVertically) {
                Text(current.pickText(), style = AppType.numberBody.copy(fontWeight = FontWeight.Medium), color = c.accent)
                if (current != null) by.unit?.let { unit -> Text(unit, style = AppType.body, color = c.secondaryLabel, modifier = Modifier.padding(start = 6.dp)) }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(c.cardRaised)) {
            options.forEach { option ->
                val chosen = option.pickText() == current.pickText()
                DropdownMenuItem(
                    text = {
                        Text(
                            option.pickText(), style = AppType.numberBody,
                            color = if (chosen) c.accent else c.label,
                            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        haptics.tick()
                        open = false
                        table.select(level, option, choices)?.let { state.set(ref, table.valueAt(it)) }
                    },
                )
            }
        }
    }
}

/**
 * A text result. Short text sits beside its label; a sentence goes underneath it so neither is squeezed. A verdict
 * with a [tone] is written in that colour on a highlight of the same colour.
 */
@Composable
private fun TextResultRow(label: String, value: String, hint: String?, tone: Tone? = null) {
    val c = Theme.colors
    val toned = tone?.let { toneColors(it) }
    if (value.length <= 22) {
        if (toned == null) {
            TextRow(label, value, sub = hint, valueColor = c.label)
            return
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = Dimens.rowMinHeight).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = AppType.body, color = c.label)
                if (hint != null) Text(hint, style = AppType.footnote, color = c.secondaryLabel)
            }
            Spacer(Modifier.width(10.dp))
            Text(value, style = AppType.headline, color = toned.ink, modifier = Modifier.toneHighlight(toned.highlight))
        }
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(label, style = AppType.footnote, color = c.secondaryLabel)
        if (toned == null) Text(value, style = AppType.body, color = c.label, modifier = Modifier.padding(top = 2.dp))
        else Text(value, style = AppType.headline, color = toned.ink, modifier = Modifier.padding(top = 5.dp).toneHighlight(toned.highlight))
        if (hint != null) Text(hint, style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(top = 2.dp))
    }
}

/** A value repeated from another sheet that is not one of the shared well inputs: shown, not edited. */
@Composable
private fun LinkedValueRow(label: String, value: String, unit: String?) {
    val c = Theme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimens.rowMinHeight).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = AppType.body, color = c.label, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Rounded.Link, "From another sheet", tint = c.tertiaryLabel, modifier = Modifier.padding(start = 5.dp).size(15.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(value, style = AppType.numberBody, color = c.label)
        if (unit != null && value != DASH) Text(unit, style = AppType.body, color = c.secondaryLabel, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Date and time typed as 2026-05-26 19:30, with a button for the current time. */
@Composable
private fun DateTimeRow(label: String, serial: Double?, onChange: (Double?) -> Unit) {
    val c = Theme.colors
    var draft by remember(serial) { mutableStateOf(serial?.let { serialToText(it) } ?: "") }
    Column {
        TextFieldRow(label, draft, { text ->
            draft = text
            if (text.isBlank()) onChange(null) else ExcelTime.textToSerial(text)?.let(onChange)
        }, maxLength = 16)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("yyyy-mm-dd hh:mm", style = AppType.footnote, color = c.tertiaryLabel, modifier = Modifier.weight(1f))
            Text(
                "Now", style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.accent.copy(alpha = 0.14f))
                    .pressable(scaleDown = 0.92f) { onChange(ExcelTime.textToSerial(ExcelTime.nowText())) }
                    .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 14.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ tables

private fun visibleRows(table: Table, state: SheetState): List<Int> =
    table.visibleRows(state.spec.sheet, state.values.isNotEmpty(), state::input, state::isFormula)

@Composable
private fun TableView(table: Table, state: SheetState) {
    val rows = visibleRows(table, state)
    if (table.layout == "cards") CardsTable(table, rows, state) else GridTable(table, rows, state)
}

@Composable
private fun GridTable(table: Table, rows: List<Int>, state: SheetState) {
    val c = Theme.colors
    // Four columns of numbers do not fit a narrow phone without clipping digits; scroll sideways instead.
    val wide = table.columns.size > 3 || table.columns.any { it.kind == "datetime" } || LocalDensity.current.fontScale > 1.2f
    val keyColumn = table.columns.indexOfLast { it.kind == "number" }
    val scroll = rememberScrollState()
    Card(padding = 0.dp) {
        // Sized to its widest row, so the row separators span the table instead of collapsing to nothing.
        Column(if (wide) Modifier.horizontalScroll(scroll).width(IntrinsicSize.Max) else Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.Bottom) {
                table.columns.forEachIndexed { i, col ->
                    GridCell(i, wide, col) {
                        Text(
                            col.head + (col.unit?.let { ", $it" } ?: ""),
                            style = AppType.caption.copy(fontWeight = FontWeight.SemiBold),
                            color = when (i) {
                                0 -> c.accent
                                keyColumn -> c.keyText
                                else -> c.secondaryLabel
                            },
                            textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
                        )
                    }
                }
            }
            rows.forEach { row ->
                Hairline(Modifier.padding(start = 16.dp))
                Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    table.columns.forEachIndexed { i, col ->
                        GridCell(i, wide, col) {
                            TableCell(col, CellRef(state.spec.sheet, "${col.col}$row"), state, table.readOnly, i == 0, i == keyColumn)
                        }
                    }
                }
            }
        }
    }
}

/** A grid cell: fixed width when the table scrolls sideways, an equal share of the row otherwise. */
@Composable
private fun RowScope.GridCell(index: Int, wide: Boolean, col: SpecColumn, content: @Composable () -> Unit) {
    val align = if (index == 0) Alignment.CenterStart else Alignment.CenterEnd
    val fixed = when {
        col.kind == "datetime" -> 176.dp      // room for 2026-05-26 19:30
        index == 0 -> 124.dp
        else -> 104.dp
    }
    val width = if (wide) Modifier.width(fixed * LocalDensity.current.fontScale.coerceAtLeast(1f)) else Modifier.weight(1f)
    Box(width.padding(horizontal = if (wide) 6.dp else 4.dp), contentAlignment = align) { content() }
}

/** One table cell: an input box when the workbook holds a constant there, plain text for a formula. */
@Composable
private fun TableCell(col: SpecColumn, ref: CellRef, state: SheetState, readOnly: Boolean, lead: Boolean, keyColumn: Boolean) {
    val c = Theme.colors
    if (state.formulas.isEmpty()) return
    if (readOnly || col.kind == "label" || state.isFormula(ref)) {
        val v = state.values[ref]
        val style = when {
            keyColumn -> AppType.numberBody.copy(fontWeight = FontWeight.Bold)
            lead -> AppType.numberBody.copy(fontWeight = FontWeight.SemiBold)
            v is CellValue.Text -> AppType.subhead
            else -> AppType.numberBody
        }
        val color = when {
            v is CellValue.Err -> c.red
            lead -> c.accent
            keyColumn -> c.keyText
            else -> c.label
        }
        Text(v.display(col.dp, col.kind), style = style, color = color, textAlign = if (lead) TextAlign.Start else TextAlign.End)
        return
    }
    val current = state.input(ref)
    when (col.kind) {
        "number" -> OptionalNumberField(current.number(), { state.setNumber(ref, it) }, Modifier.fillMaxWidth(), signed = true)
        "choice" -> ChoiceCell(col.choices, current.choiceText()) { state.setChoice(ref, it) }
        "datetime" -> DateTimeCell(current.number()) { state.setNumber(ref, it) }
        else -> TextBox((current as? CellValue.Text)?.s ?: current.choiceText(), { state.setText(ref, it) })
    }
}

/** A date-time table cell, typed as 2026-05-26 19:30. The cell changes only when the text is a complete date-time. */
@Composable
private fun DateTimeCell(serial: Double?, onChange: (Double?) -> Unit) {
    var draft by remember(serial) { mutableStateOf(serial?.let { serialToText(it) } ?: "") }
    TextBox(draft, { text ->
        draft = text
        if (text.isBlank()) onChange(null) else ExcelTime.textToSerial(text)?.let(onChange)
    }, maxLength = 16, placeholder = "yyyy-mm-dd hh:mm")
}

/** A choice inside a table cell: tapping steps to the next option. */
@Composable
private fun ChoiceCell(choices: List<String>, current: String, onPick: (String) -> Unit) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    val index = choices.indexOfFirst { it.equals(current, ignoreCase = true) }
    Text(
        current.ifBlank { DASH }, style = AppType.numberBody.copy(fontWeight = FontWeight.Medium), color = c.accent,
        modifier = Modifier
            .clickable(enabled = choices.isNotEmpty()) {
                haptics.tick()
                onPick(choices[(index + 1).mod(choices.size)])
            }
            .inputBox(false),
    )
}

/** One card per row, for rows too wide to read as a grid. Long logs show the latest rows first. */
@Composable
private fun CardsTable(table: Table, rows: List<Int>, state: SheetState) {
    val c = Theme.colors
    val pageSize = 6
    var showAll by rememberSaveable(table.firstRow) { mutableStateOf(false) }
    // Only a growing log is paged (latest entries first); fixed tables show every row.
    val shown = if (showAll || !table.grow || rows.size <= pageSize) rows else rows.takeLast(pageSize)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (shown.size < rows.size) {
            InsetGroup {
                row { TextRow("Showing the last ${shown.size} of ${rows.size} rows", "Show all", valueColor = c.accent, onClick = { showAll = true }) }
            }
        }
        shown.forEach { row ->
            val title = table.titleColumn?.let { letter ->
                val col = table.columns.firstOrNull { it.col == letter }
                state.input(CellRef(state.spec.sheet, "$letter$row")).takeIf { it !is CellValue.Err }.display(col?.dp ?: 0, col?.kind ?: "number").takeIf { it != DASH }
            } ?: "Row ${row - table.firstRow + 1}"
            InsetGroup(header = title) {
                table.columns.filter { it.col != table.titleColumn || !state.isFormula(CellRef(state.spec.sheet, "${it.col}$row")) }.forEach { col ->
                    cardRow(col, CellRef(state.spec.sheet, "${col.col}$row"), state, table.readOnly)
                }
            }
        }
    }
}

private fun GroupScope.cardRow(col: SpecColumn, ref: CellRef, state: SheetState, readOnly: Boolean) = row(ref.addr) {
    val c = Theme.colors
    if (state.formulas.isEmpty()) return@row
    if (readOnly || col.kind == "label" || state.isFormula(ref)) {
        val v = state.values[ref]
        if (v is CellValue.Num && col.kind == "number") ValueRow(col.head, v.v, col.dp, col.unit)
        else TextResultRow(col.head, v.display(col.dp, col.kind), null)
    } else {
        InputRow(col.head, col.unit, null, col.kind, col.choices, ref, state, linked = false)
    }
}

// ------------------------------------------------------------------ charts

/** A number read off a chart: whole when it is large or already whole, two decimals otherwise. */
private fun readout(v: Double): String = fmt(v, if (abs(v) >= 100 || v == floor(v)) 0 else 2)

@Composable
private fun ChartView(chart: Chart, state: SheetState, tint: Color) {
    val c = Theme.colors
    val haptics = rememberHaptics()
    val palette = listOf(tint, c.orange, c.green, c.purple, c.teal, c.pink)
    val xs = state.spec.range(chart.x).map { state.values[it].number() }
    val series = chart.series.mapIndexed { i, s ->
        val ys = state.spec.range(s.range).map { state.values[it].number() }
        val points = xs.zip(ys).mapNotNull { (x, y) -> if (x != null && y != null) x to y else null }
        // Trailing rows of an unfilled table repeat (0, 0); drop them so the line ends at the data.
        val trimmed = points.dropLastWhile { it.first == 0.0 && it.second == 0.0 }.ifEmpty { points.take(1) }
        ChartSeries(s.label, trimmed, palette[i % palette.size])
    }
    // The x the user last touched. Only a row of the table can be marked, so what is read is what the sheet gives.
    var marked by remember(chart) { mutableStateOf<Double?>(null) }
    // After an input changes the table may no longer have the x that was touched.
    val at = marked?.takeIf { x -> series.any { s -> s.points.any { it.first == x } } }
    Card {
        LineChart(series, Modifier.fillMaxWidth().height(220.dp), marked = at) { x ->
            if (x != marked) {
                haptics.tick()
                marked = x
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            series.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LegendDot(s.color, Modifier.size(9.dp))
                    Text(" ${s.label}", style = AppType.caption, color = c.secondaryLabel)
                }
            }
        }
        val axes = listOfNotNull(chart.xLabel?.let { "x: $it" }, chart.yLabel?.let { "y: $it" }).joinToString("  ·  ")
        if (axes.isNotEmpty()) Text(axes, style = AppType.caption, color = c.tertiaryLabel, modifier = Modifier.padding(top = 4.dp))
        val read = if (at == null) emptyList() else series.mapNotNull { s -> s.points.firstOrNull { it.first == at }?.let { s to it.second } }
        if (at == null || read.isEmpty()) {
            Text("Touch or drag across the chart to read a point", style = AppType.caption, color = c.tertiaryLabel, modifier = Modifier.padding(top = 8.dp))
        } else {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("At ${readout(at)}", style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.label)
                read.forEach { (s, y) -> Text("${s.label} ${readout(y)}", style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold), color = s.color) }
            }
        }
    }
}
