package com.drillcalc.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.drillcalc.app.data.AppViewModel
import com.drillcalc.app.ui.components.Card
import com.drillcalc.app.ui.components.DASH
import com.drillcalc.app.ui.components.GroupScope
import com.drillcalc.app.ui.components.Hairline
import com.drillcalc.app.ui.components.HeroNumber
import com.drillcalc.app.ui.components.InsetGroup
import com.drillcalc.app.ui.components.MenuRow
import com.drillcalc.app.ui.components.ModuleScaffold
import com.drillcalc.app.ui.components.OptionalNumberField
import com.drillcalc.app.ui.components.OptionalNumberRow
import com.drillcalc.app.ui.components.SegmentRow
import com.drillcalc.app.ui.components.TextFieldRow
import com.drillcalc.app.ui.components.TextRow
import com.drillcalc.app.ui.components.ValueRow
import com.drillcalc.app.ui.components.fmt
import com.drillcalc.app.ui.components.inputBox
import com.drillcalc.app.ui.components.pressable
import com.drillcalc.app.ui.components.rememberHaptics
import com.drillcalc.app.ui.theme.AppType
import com.drillcalc.app.ui.theme.Dimens
import com.drillcalc.app.ui.theme.Theme
import com.drillcalc.app.ui.viz.ChartSeries
import com.drillcalc.app.ui.viz.LegendDot
import com.drillcalc.app.ui.viz.LineChart
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.spec.Chart
import com.drillcalc.core.spec.Column as SpecColumn
import com.drillcalc.core.spec.Input
import com.drillcalc.core.spec.Item
import com.drillcalc.core.spec.Link
import com.drillcalc.core.spec.Note
import com.drillcalc.core.spec.Output
import com.drillcalc.core.spec.Section
import com.drillcalc.core.spec.SheetSpec
import com.drillcalc.core.spec.Table
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong

// ------------------------------------------------------------------ cell addressing

private fun SheetSpec.ref(cell: String): CellRef =
    if ('!' in cell) CellRef(cell.substringBeforeLast('!'), cell.substringAfterLast('!')) else CellRef(sheet, cell)

private val RANGE = Regex("""^\$?([A-Z]+)\$?(\d+):\$?([A-Z]+)\$?(\d+)$""")

/** The cells of a one-column or one-row range such as "B15:B45". */
private fun SheetSpec.range(range: String): List<CellRef> {
    val sheetName = if ('!' in range) range.substringBeforeLast('!') else sheet
    val m = RANGE.matchEntire(range.substringAfterLast('!')) ?: return emptyList()
    val (c1, r1, c2, r2) = m.destructured
    return if (c1 == c2) (r1.toInt()..r2.toInt()).map { CellRef(sheetName, "$c1$it") }
    else (columnNumber(c1)..columnNumber(c2)).map { CellRef(sheetName, "${columnLetters(it)}$r1") }
}

private fun columnNumber(letters: String): Int = letters.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) }

private fun columnLetters(number: Int): String {
    var n = number
    val sb = StringBuilder()
    while (n > 0) {
        val rem = (n - 1) % 26
        sb.append('A' + rem)
        n = (n - 1) / 26
    }
    return sb.reverse().toString()
}

/** Every cell a spec shows, so they can be evaluated in one pass. */
private fun SheetSpec.cells(): List<CellRef> = buildList {
    hero?.let { add(ref(it.cell)) }
    for (section in sections) for (item in section.items) when (item) {
        is Input -> add(ref(item.cell))
        is Output -> add(ref(item.cell))
        is Link -> add(ref(item.cell))
        is Table -> for (row in item.firstRow..item.lastRow) for (col in item.columns) add(CellRef(sheet, "${col.col}$row"))
        is Chart -> {
            addAll(range(item.x))
            item.series.forEach { addAll(range(it.range)) }
        }
        is Note -> Unit
    }
}.distinct()

private val LINK = Regex("""^'?([^'!]+)'?!\$?([A-Z]+)\$?(\d+)$""")

/** The cell a link formula such as 'INPUT DATA'!$D$15 points at. */
private fun linkTarget(formula: String?): CellRef? =
    formula?.let { LINK.matchEntire(it.trim()) }?.let { m -> CellRef(m.groupValues[1], m.groupValues[2] + m.groupValues[3]) }

// ------------------------------------------------------------------ value formatting

private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val EXCEL_EPOCH: LocalDateTime = LocalDateTime.of(1899, 12, 30, 0, 0)

private fun serialToText(serial: Double): String =
    EXCEL_EPOCH.plusSeconds((serial * 86400).roundToLong()).format(DATE_TIME)

private fun textToSerial(text: String): Double? = runCatching {
    val t = LocalDateTime.parse(text.trim(), DATE_TIME)
    java.time.Duration.between(EXCEL_EPOCH, t).seconds / 86400.0
}.getOrNull()

private fun CellValue?.number(): Double? = (this as? CellValue.Num)?.v

/** A result as text: numbers to [dp] decimals, text as is, errors and empty cells as a dash. */
private fun CellValue?.display(dp: Int, kind: String = "number"): String = when (this) {
    is CellValue.Num -> if (kind == "datetime") serialToText(v) else fmt(v, dp)
    is CellValue.Text -> s.ifBlank { DASH }
    is CellValue.Bool -> if (b) "Yes" else "No"
    is CellValue.Err, CellValue.Blank, null -> DASH
}

private fun tintOf(name: String, c: com.drillcalc.app.ui.theme.AppColors): Color = when (name) {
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
    fun set(ref: CellRef, value: CellValue) = vm.setCell(ref, value)
    fun setNumber(ref: CellRef, v: Double?) = set(ref, v?.let { CellValue.Num(it) } ?: CellValue.Blank)
    fun setText(ref: CellRef, s: String) = set(ref, if (s.isEmpty()) CellValue.Blank else CellValue.Text(s))
}

@Composable
fun SheetScreen(spec: SheetSpec, vm: AppViewModel, onBack: () -> Unit) {
    val c = Theme.colors
    val module = remember(spec) { spec.asModule() }
    val tint = module.tintOf(c)
    val cells = remember(spec) { spec.cells() }
    val formulas by produceState(emptyMap<CellRef, String?>(), spec) { value = vm.formulas(cells) }
    val values by produceState(emptyMap<CellRef, CellValue>(), spec, vm.data, vm.sheetInputs) { value = vm.evaluate(cells) }
    val state = SheetState(spec, vm, values, formulas)
    val haptics = rememberHaptics()

    ModuleScaffold(
        id = spec.id,
        title = spec.title,
        icon = module.icon,
        tint = tint,
        onBack = onBack,
        formulas = emptyList(),
        subtitle = spec.blurb,
        notes = spec.notes.ifEmpty { listOf("Sheet: ${spec.sheet}") },
        source = "the ${spec.sheet} sheet",
    ) {
        spec.hero?.let { hero ->
            val v = values[spec.ref(hero.cell)]
            Card {
                HeroNumber(hero.label, v.number(), hero.dp, hero.unit ?: "", tint, text = v.display(hero.dp))
            }
        }
        spec.sections.forEach { section -> SectionView(section, state, tint) }
        InsetGroup {
            row {
                TextRow("Reset this calculator", "Workbook values", valueColor = c.red, onClick = {
                    haptics.heavy()
                    vm.resetSheet(spec.sheet)
                })
            }
        }
    }
}

/**
 * Rows (inputs, results, links, notes) are grouped into one card; a table or chart ends the card and
 * gets its own.
 */
@Composable
private fun SectionView(section: Section, state: SheetState, tint: Color) {
    val c = Theme.colors
    val blocks = remember(section) {
        val out = mutableListOf<List<Item>>()
        var rows = mutableListOf<Item>()
        for (item in section.items) {
            if (item is Table || item is Chart) {
                if (rows.isNotEmpty()) out += rows
                rows = mutableListOf()
                out += listOf(item)
            } else rows += item
        }
        if (rows.isNotEmpty()) out += rows
        out
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEachIndexed { index, block ->
            val header = section.title.takeIf { index == 0 }
            val footer = section.footer.takeIf { index == blocks.lastIndex }
            val single = block.singleOrNull()
            if (single is Table || single is Chart) {
                Column {
                    if (header != null) {
                        Text(header.uppercase(), style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 32.dp, bottom = 7.dp))
                    }
                    if (single is Table) TableView(single, state) else ChartView(single as Chart, state, tint)
                    if (footer != null) {
                        Text(footer, style = AppType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 7.dp))
                    }
                }
            } else {
                InsetGroup(header = header, footer = footer) { block.forEach { item -> row { RowItem(item, state) } } }
            }
        }
    }
}

@Composable
private fun RowItem(item: Item, state: SheetState) {
    val c = Theme.colors
    val spec = state.spec
    when (item) {
        is Input -> InputRow(item.label, item.unit, item.hint, item.kind, item.choices, spec.ref(item.cell), state, linked = false)
        is Output -> {
            val v = state.values[spec.ref(item.cell)]
            if (v is CellValue.Num) ValueRow(item.label, v.v, item.dp, item.unit, sub = item.hint, emphasis = item.strong)
            else TextRow(item.label, v.display(item.dp), sub = item.hint, valueColor = c.label)
        }
        is Link -> {
            val ref = spec.ref(item.cell)
            val target = linkTarget(state.formulas[ref])
            val v = state.values[ref]
            if (target != null && WellDataCells.isShared(target) && v is CellValue.Num) {
                InputRow(item.label, item.unit, null, "number", emptyList(), target, state, linked = true)
            } else {
                LinkedValueRow(item.label, v.display(item.dp), item.unit)
            }
        }
        is Note -> Text(item.text, style = AppType.subhead, color = c.secondaryLabel, modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp))
        is Table, is Chart -> Unit
    }
}

@Composable
private fun InputRow(label: String, unit: String?, hint: String?, kind: String, choices: List<String>, ref: CellRef, state: SheetState, linked: Boolean) {
    val current = if (linked) state.values[ref] ?: WellDataCells.get(state.vm.data, ref) else state.input(ref)
    when (kind) {
        "choice" -> {
            val text = (current as? CellValue.Text)?.s ?: current.display(0)
            val selected = choices.indexOfFirst { it.equals(text, ignoreCase = true) }
            if (choices.size in 2..3 && choices.all { it.length <= 12 }) {
                SegmentRow(label, choices, selected.coerceAtLeast(0), { state.setText(ref, choices[it]) }, sub = hint, linked = linked)
            } else {
                MenuRow(label, choices, choices.getOrNull(selected) ?: text, { it }, { state.setText(ref, it) }, sub = hint)
            }
        }
        "text" -> TextFieldRow(label, (current as? CellValue.Text)?.s ?: current.display(4).takeIf { it != DASH } ?: "", { state.setText(ref, it) }, maxLength = 40)
        "datetime" -> DateTimeRow(label, current.number()) { state.setNumber(ref, it) }
        else -> OptionalNumberRow(label, current.number(), { state.setNumber(ref, it) }, unit, sub = hint, linked = linked)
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
            if (text.isBlank()) onChange(null) else textToSerial(text)?.let(onChange)
        }, maxLength = 16)
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("yyyy-mm-dd hh:mm", style = AppType.footnote, color = c.tertiaryLabel, modifier = Modifier.weight(1f))
            Text(
                "Now", style = AppType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(c.accent.copy(alpha = 0.14f))
                    .pressable(scaleDown = 0.92f) { onChange(textToSerial(LocalDateTime.now().format(DATE_TIME))) }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

// ------------------------------------------------------------------ tables

/** The rows to show: all of them, or for a growing table those with data plus one empty row. */
private fun visibleRows(table: Table, state: SheetState): List<Int> {
    val all = (table.firstRow..table.lastRow).toList()
    if (!table.grow) return all
    val lastUsed = all.lastOrNull { row ->
        table.columns.any { col ->
            val ref = CellRef(state.spec.sheet, "${col.col}$row")
            !state.isFormula(ref) && state.input(ref).let { it != null && it != CellValue.Blank }
        }
    } ?: (table.firstRow - 1)
    return all.filter { it <= lastUsed + 1 }
}

@Composable
private fun TableView(table: Table, state: SheetState) {
    val rows = visibleRows(table, state)
    if (table.layout == "cards") CardsTable(table, rows, state) else GridTable(table, rows, state)
}

@Composable
private fun GridTable(table: Table, rows: List<Int>, state: SheetState) {
    val c = Theme.colors
    val wide = table.columns.size > 4
    val scroll = rememberScrollState()
    Card(padding = 0.dp) {
        Column(if (wide) Modifier.horizontalScroll(scroll) else Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.Bottom) {
                table.columns.forEachIndexed { i, col ->
                    GridCell(i, wide) {
                        Text(
                            col.head + (col.unit?.let { ", $it" } ?: ""),
                            style = AppType.caption.copy(fontWeight = FontWeight.SemiBold), color = c.secondaryLabel,
                            textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 3,
                        )
                    }
                }
            }
            rows.forEach { row ->
                Hairline(Modifier.padding(start = 16.dp))
                Row(Modifier.heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    table.columns.forEachIndexed { i, col -> GridCell(i, wide) { TableCell(col, CellRef(state.spec.sheet, "${col.col}$row"), state, table.readOnly) } }
                }
            }
        }
    }
}

/** A grid cell: fixed width when the table scrolls sideways, an equal share of the row otherwise. */
@Composable
private fun RowScope.GridCell(index: Int, wide: Boolean, content: @Composable () -> Unit) {
    val align = if (index == 0) Alignment.CenterStart else Alignment.CenterEnd
    val width = if (wide) Modifier.width(if (index == 0) 112.dp else 104.dp) else Modifier.weight(if (index == 0) 1.15f else 1f)
    Box(width.padding(horizontal = if (wide) 6.dp else 4.dp), contentAlignment = align) { content() }
}

/** One table cell: an input box when the workbook holds a constant there, plain text for a formula. */
@Composable
private fun TableCell(col: SpecColumn, ref: CellRef, state: SheetState, readOnly: Boolean) {
    val c = Theme.colors
    if (state.formulas.isEmpty()) return
    if (readOnly || state.isFormula(ref)) {
        Text(state.values[ref].display(col.dp, col.kind), style = AppType.numberBody, color = c.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        return
    }
    val current = state.input(ref)
    when (col.kind) {
        "number" -> OptionalNumberField(current.number(), { state.setNumber(ref, it) }, signed = true)
        "choice" -> ChoiceCell(col.choices, (current as? CellValue.Text)?.s ?: "") { state.setText(ref, it) }
        else -> Text(
            current.display(col.dp, col.kind), style = AppType.numberBody.copy(fontWeight = FontWeight.Medium), color = c.accent,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.inputBox(false),
        )
    }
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
            .inputBox(false)
            .clickable(enabled = choices.isNotEmpty()) {
                haptics.tick()
                onPick(choices[(index + 1).mod(choices.size)])
            },
    )
}

/** One card per row, for rows too wide to read as a grid. Long logs show the latest rows first. */
@Composable
private fun CardsTable(table: Table, rows: List<Int>, state: SheetState) {
    val c = Theme.colors
    val pageSize = 6
    var showAll by rememberSaveable(table.firstRow) { mutableStateOf(false) }
    val shown = if (showAll || rows.size <= pageSize) rows else rows.takeLast(pageSize)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (shown.size < rows.size) {
            InsetGroup {
                row { TextRow("Showing the last ${shown.size} of ${rows.size} rows", "Show all", valueColor = c.accent, onClick = { showAll = true }) }
            }
        }
        shown.forEach { row ->
            val title = table.titleColumn?.let { letter ->
                val col = table.columns.firstOrNull { it.col == letter }
                state.input(CellRef(state.spec.sheet, "$letter$row")).display(col?.dp ?: 0, col?.kind ?: "number").takeIf { it != DASH }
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
    if (readOnly || state.isFormula(ref)) {
        val v = state.values[ref]
        if (v is CellValue.Num && col.kind == "number") ValueRow(col.head, v.v, col.dp, col.unit)
        else TextRow(col.head, v.display(col.dp, col.kind), valueColor = c.label)
    } else {
        InputRow(col.head, col.unit, null, col.kind, col.choices, ref, state, linked = false)
    }
}

// ------------------------------------------------------------------ charts

@Composable
private fun ChartView(chart: Chart, state: SheetState, tint: Color) {
    val c = Theme.colors
    val palette = listOf(tint, c.orange, c.green, c.purple, c.teal, c.pink)
    val xs = state.spec.range(chart.x).map { state.values[it].number() }
    val series = chart.series.mapIndexed { i, s ->
        val ys = state.spec.range(s.range).map { state.values[it].number() }
        val points = xs.zip(ys).mapNotNull { (x, y) -> if (x != null && y != null) x to y else null }
        // Trailing rows of an unfilled table repeat (0, 0); drop them so the line ends at the data.
        val trimmed = points.dropLastWhile { it.first == 0.0 && it.second == 0.0 }.ifEmpty { points.take(1) }
        ChartSeries(s.label, trimmed, palette[i % palette.size])
    }
    Card {
        LineChart(series, Modifier.fillMaxWidth().height(220.dp))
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
    }
}
