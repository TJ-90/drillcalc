package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue

/**
 * A calculator as a printable document: what a sheet screen shows, as plain text in reading order. Built by
 * [Reports.build] from a [SheetSpec] and its evaluated cells; drawing it (PDF, share text) is the caller's job.
 * Every string is already formatted exactly as the screen shows it.
 */
data class Report(
    val title: String,
    val well: String,
    /** When the report was made, as the caller wants it written. */
    val generated: String,
    val hero: ReportRow?,
    /** The messages the sheet is raising right now, in the order the spec lists them. */
    val warnings: List<ReportWarning>,
    val sections: List<ReportSection>,
    val notes: List<String>,
)

data class ReportSection(val title: String?, val footer: String?, val blocks: List<ReportBlock>)

sealed interface ReportBlock {
    /** Label and value rows; [title] heads a block that stands for one row of a table. */
    data class Rows(val rows: List<ReportRow>, val title: String? = null) : ReportBlock

    /** A table: [headers] over [rows], one cell per header. */
    data class Grid(val headers: List<String>, val rows: List<List<ReportCell>>) : ReportBlock

    data class Chart(val series: List<ReportSeries>, val xLabel: String?, val yLabel: String?) : ReportBlock

    data class Text(val text: String) : ReportBlock

    /** The sheet's own figure, which the rows after it are lettered by. */
    data class Drawing(val figure: Figure) : ReportBlock
}

/** [input] marks a value the user can type (a blue box on screen); everything else is a result. [tone] colours a result as the screen does. */
data class ReportRow(val label: String, val value: String, val unit: String?, val input: Boolean, val hint: String? = null, val tone: Tone? = null)

data class ReportWarning(val level: CheckLevel, val message: String)

data class ReportCell(val text: String, val input: Boolean)

data class ReportSeries(val label: String, val points: List<Pair<Double, Double>>)

/**
 * What a sheet screen has at hand, and how it writes a value. [values] are the evaluated cells and [typed] what the
 * user typed (which wins over [values] for an input, as on screen). [formulas] maps a cell to its formula text, or
 * null for a constant. [linkEditable] says whether a link to the given cell is editable where it is shown.
 */
class ReportSource(
    val values: Map<CellRef, CellValue>,
    val typed: Map<CellRef, CellValue>,
    val formulas: Map<CellRef, String?>,
    val linkEditable: (CellRef) -> Boolean,
    /** A result: numbers to [dp] decimals, [kind] "datetime" as a date. */
    val showResult: (CellValue?, dp: Int, kind: String) -> String,
    /** A value as its input box shows it. */
    val showInput: (CellValue?, kind: String) -> String,
) {
    /** What an input holds: what the user typed if anything, else the workbook's value. */
    fun input(ref: CellRef): CellValue? = typed[ref] ?: values[ref]
    fun isFormula(ref: CellRef): Boolean = formulas[ref] != null
}

object Reports {
    /** What a cell with nothing to show reads as. */
    const val EMPTY = "—"

    /**
     * The report of what the screen shows: sections whose case does not apply are left out, and so is working,
     * except in the sections the user has opened ([expanded], by position in the spec).
     */
    fun build(spec: SheetSpec, source: ReportSource, title: String, well: String, generated: String, expanded: Set<Int> = emptySet()): Report {
        val onScreen = spec.sections.withIndex().filter { (i, section) -> section.applies(spec, source.values) && (!section.detail || i in expanded) }
        return Report(
            title = title,
            well = well,
            generated = generated,
            hero = spec.hero?.let { h ->
                val v = source.values[spec.ref(h.cell)]
                val text = source.showResult(v, h.dp, "number")
                ReportRow(h.label, text, h.unit?.takeIf { v is CellValue.Num }, input = false, tone = h.toneOf(spec, source.values))
            },
            warnings = listOfNotNull(ReportWarning(CheckLevel.WARN, SheetSpec.NO_CASE).takeIf { spec.noCaseApplies(source.values) }) +
                onScreen.flatMap { it.value.items }.filterIsInstance<Check>().mapNotNull { c ->
                    c.message(source.values[spec.ref(c.cell)])?.let { ReportWarning(c.level, it) }
                },
            sections = listOfNotNull(keyResults(spec, source)) +
                onScreen.map { (i, section) -> section(spec, section, source, working = i in expanded) }.filter { it.blocks.isNotEmpty() },
            notes = spec.notes,
        )
    }

    /** The results the screen shows first, as its first section; each row reads as it does further down. */
    private fun keyResults(spec: SheetSpec, s: ReportSource): ReportSection? =
        spec.keyResults(s.values).map { outputRow(spec, it, s) }.takeIf { it.isNotEmpty() }
            ?.let { ReportSection(SheetSpec.KEY_TITLE, null, listOf(ReportBlock.Rows(it))) }

    private fun outputRow(spec: SheetSpec, item: Output, s: ReportSource): ReportRow {
        val v = s.values[spec.ref(item.cell)]
        val text = s.showResult(v, item.dp, "number")
        return ReportRow(
            item.label, text, item.unit?.takeIf { v is CellValue.Num && text != EMPTY },
            input = false, hint = item.hint, tone = item.toneOf(spec, s.values),
        )
    }

    private fun section(spec: SheetSpec, section: Section, s: ReportSource, working: Boolean): ReportSection {
        val blocks = mutableListOf<ReportBlock>()
        val rows = mutableListOf<ReportRow>()
        fun flush() {
            if (rows.isNotEmpty()) blocks += ReportBlock.Rows(rows.toList())
            rows.clear()
        }
        for (item in section.items.filter { working || !it.isDetail }) when (item) {
            is Input -> rows += inputRow(item.label, item.unit, item.hint, item.kind, s.input(spec.ref(item.cell)), s)
            is Output -> rows += outputRow(spec, item, s)
            is Link -> rows += linkRow(spec, item, s)
            is Check -> Unit      // shown at the top of a report, not among the rows
            is Plug, is Bore -> Unit      // a drawing of depths the rows already give
            is FigureRef -> {
                // Not so the sheet's figure: without it the rows it letters cannot be read.
                flush()
                item.figure()?.let { blocks += ReportBlock.Drawing(it) }
            }
            is Pick -> {
                flush()
                blocks += pickRows(spec, item, s)
            }
            is Note -> {
                flush()
                blocks += ReportBlock.Text(item.text)
            }
            is Table -> {
                flush()
                blocks += table(spec, item, s)
            }
            is Chart -> {
                flush()
                blocks += chart(spec, item, s)
            }
        }
        flush()
        return ReportSection(section.title, section.footer, blocks)
    }

    /** What was chosen at each picker, as inputs, under the name of the thing chosen. */
    private fun pickRows(spec: SheetSpec, pick: Pick, s: ReportSource): ReportBlock.Rows {
        val choices = spec.pickTable(pick, s.values).let { it.choicesOf(it.rowOf(s.input(spec.ref(pick.cell)))) }
        return ReportBlock.Rows(
            pick.by.mapIndexed { k, by ->
                val v = choices[k]
                val text = s.showInput(v, if (v is CellValue.Num) "number" else "choice").ifEmpty { EMPTY }
                ReportRow(by.label, text, by.unit?.takeIf { text != EMPTY }, input = true)
            },
            title = pick.label,
        )
    }

    private fun inputRow(label: String, unit: String?, hint: String?, kind: String, v: CellValue?, s: ReportSource): ReportRow {
        val text = s.showInput(v, kind).ifEmpty { EMPTY }
        return ReportRow(label, text, unit?.takeIf { kind == "number" && text != EMPTY }, input = true, hint = hint)
    }

    /** The rows follow the screen: a link typed over, or to a shared well input, is an input; any other is a result. */
    private fun linkRow(spec: SheetSpec, item: Link, s: ReportSource): ReportRow {
        val ref = spec.ref(item.cell)
        val v = s.values[ref]
        val target = linkTarget(s.formulas[ref])
        val input = item.override || (target != null && v is CellValue.Num && s.linkEditable(target))
        return if (input) {
            inputRow(item.label, item.unit, null, "number", if (item.override) s.input(ref) else v, s)
        } else {
            val text = s.showResult(v, item.dp, "number")
            ReportRow(item.label, text, item.unit?.takeIf { v is CellValue.Num && text != EMPTY }, input = false)
        }
    }

    private fun table(spec: SheetSpec, table: Table, s: ReportSource): List<ReportBlock> {
        val rows = table.visibleRows(spec.sheet, s.values.isNotEmpty(), s::input, s::isFormula)
        fun cellRef(col: Column, row: Int) = CellRef(spec.sheet, "${col.col}$row")
        fun isInput(col: Column, ref: CellRef) = !(table.readOnly || col.kind == "label" || s.isFormula(ref))
        // A text cell in a table shows a number as a choice does, not as a text input does.
        fun text(col: Column, ref: CellRef): String =
            (if (isInput(col, ref)) s.showInput(s.input(ref), if (col.kind == "text") "choice" else col.kind) else s.showResult(s.values[ref], col.dp, col.kind)).ifEmpty { EMPTY }

        if (table.layout == "cards") {
            return rows.map { row ->
                val title = table.titleColumn?.let { letter ->
                    val col = table.columns.firstOrNull { it.col == letter }
                    val v = s.input(CellRef(spec.sheet, "$letter$row")).takeIf { it !is CellValue.Err }
                    s.showResult(v, col?.dp ?: 0, col?.kind ?: "number").takeIf { it != EMPTY }
                } ?: "Row ${row - table.firstRow + 1}"
                val shown = table.columns.filter { it.col != table.titleColumn || !s.isFormula(CellRef(spec.sheet, "${it.col}$row")) }
                ReportBlock.Rows(
                    shown.map { col ->
                        val ref = cellRef(col, row)
                        val shown = text(col, ref)
                        // As on screen, a unit follows a number, never a dash or an error code.
                        val unit = col.unit?.takeIf { col.kind == "number" && shown != EMPTY && (isInput(col, ref) || s.values[ref] is CellValue.Num) }
                        ReportRow(col.head, shown, unit, isInput(col, ref))
                    },
                    title = title,
                )
            }
        }
        val grid = rows.map { row -> table.columns.map { col -> cellRef(col, row).let { ReportCell(text(col, it), isInput(col, it)) } } }
            // A growing table ends with one empty row for the next entry; on paper that is just a blank line.
            .filter { cells -> cells.any { it.text != EMPTY } }
        return listOf(ReportBlock.Grid(table.columns.map { it.head + (it.unit?.let { u -> ", $u" } ?: "") }, grid))
    }

    private fun chart(spec: SheetSpec, chart: Chart, s: ReportSource): ReportBlock.Chart {
        val xs = spec.range(chart.x).map { (s.values[it] as? CellValue.Num)?.v }
        val series = chart.series.map { series ->
            val ys = spec.range(series.range).map { (s.values[it] as? CellValue.Num)?.v }
            val points = xs.zip(ys).mapNotNull { (x, y) -> if (x != null && y != null) x to y else null }
            // Trailing rows of an unfilled table repeat (0, 0); drop them so the line ends at the data.
            ReportSeries(series.label, points.dropLastWhile { it.first == 0.0 && it.second == 0.0 }.ifEmpty { points.take(1) })
        }
        return ReportBlock.Chart(series, chart.xLabel, chart.yLabel)
    }
}

/**
 * The rows of a table a screen shows: all of them, or for a growing table those with data plus one empty row.
 * [loaded] is false until the sheet's values have been evaluated, so a trimmed table does not flash empty.
 */
fun Table.visibleRows(sheet: String, loaded: Boolean, input: (CellRef) -> CellValue?, isFormula: (CellRef) -> Boolean): List<Int> {
    val all = (firstRow..lastRow).toList()
    if (trim && loaded) {
        fun empty(row: Int) = columns.all { col ->
            when (val v = input(CellRef(sheet, "${col.col}$row"))) {
                null, CellValue.Blank -> true
                is CellValue.Text -> v.s.isBlank()
                else -> false
            }
        }
        return all.dropLastWhile(::empty)
    }
    if (!grow) return all
    val lastUsed = all.lastOrNull { row ->
        columns.any { col ->
            val ref = CellRef(sheet, "${col.col}$row")
            !isFormula(ref) && input(ref).let { it != null && it != CellValue.Blank }
        }
    } ?: (firstRow - 1)
    return all.filter { it <= lastUsed + 1 }
}
