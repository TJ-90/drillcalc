package com.drillcalc.core.spec

import com.drillcalc.core.NumberFormat
import com.drillcalc.core.WellData
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.sheet.Workbook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReportTest {

    private val wb = Workbook.bundled()
    private val shared = WellDataCells.toCells(WellData())

    /** The screen's number formats, as the app writes them: grouped to [dp] decimals for results, as typed for inputs. */
    private fun showResult(v: CellValue?, dp: Int, kind: String): String = when (v) {
        is CellValue.Num -> NumberFormat.fixed(v.v, dp, grouping = true)
        is CellValue.Text -> v.s.ifBlank { Reports.EMPTY }
        is CellValue.Bool -> if (v.b) "Yes" else "No"
        is CellValue.Err -> v.code
        else -> Reports.EMPTY
    }

    private fun showInput(v: CellValue?, kind: String): String = when (v) {
        is CellValue.Num -> v.v.toString()
        is CellValue.Text -> v.s
        else -> ""
    }

    private fun report(id: String, typed: Map<CellRef, CellValue> = emptyMap()): Pair<SheetSpec, Report> {
        val spec = SheetSpecs.byId(id)!!
        val calc = wb.calc(shared + typed)
        val values = spec.cells().associateWith { calc.value(it) }
        val formulas = spec.cells().associateWith { wb.formula(it) }
        val source = ReportSource(values, typed, formulas, { WellDataCells.isEditable(WellData(), it) }, ::showResult, ::showInput)
        // Every section's working is opened, so a report holds all the spec's rows; ToneTest covers the folded ones.
        return spec to Reports.build(spec, source, spec.title, "Well 1", "2026-12-03 10:00", expanded = spec.sections.indices.toSet())
    }

    /** The sections that come from the spec's own, without the key results that repeat some of their rows first. */
    private fun Report.sheetSections(): List<ReportSection> = sections.filter { it.title != SheetSpec.KEY_TITLE }

    private fun Report.rows(): List<ReportRow> = sheetSections().flatMap { it.blocks }.filterIsInstance<ReportBlock.Rows>().flatMap { it.rows }

    @Test
    fun headerCarriesTheCallersTextsAndTheSpecNotes() {
        val (spec, r) = report("kick-tolerance")
        assertEquals(spec.title, r.title)
        assertEquals("Well 1", r.well)
        assertEquals("2026-12-03 10:00", r.generated)
        assertEquals(spec.notes, r.notes)
        assertEquals(spec.hero!!.label, r.hero!!.label)
        assertEquals(spec.hero!!.unit, r.hero!!.unit)
        assertFalse(r.hero!!.input)
    }

    @Test
    fun sectionsKeepTheSpecsOrderAndTitles() {
        val (spec, r) = report("kick-tolerance")
        // A section that is only a drawing prints nothing, and the key results come before every section.
        val printed = spec.sections.filter { section -> section.items.any { it !is Bore && it !is Plug } }
        assertEquals(printed.map { it.title }, r.sheetSections().map { it.title })
        assertEquals(printed.map { it.footer }, r.sheetSections().map { it.footer })
        assertEquals(SheetSpec.KEY_TITLE, r.sections.first().title)
        assertEquals(spec.key.size, r.sections.first().blocks.filterIsInstance<ReportBlock.Rows>().single().rows.size)
    }

    @Test
    fun inputsAndResultsAreToldApart() {
        val (spec, r) = report("kick-tolerance")
        val rows = r.rows()
        val items = spec.sections.flatMap { it.items }
        val labels = items.filter { it is Input || it is Output || it is Link }.map { (it as? Input)?.label ?: (it as? Output)?.label ?: (it as Link).label }
        assertEquals(labels, rows.map { it.label })
        // Every typed-in item is an input row and every output a result row.
        items.filterIsInstance<Input>().forEach { i -> assertTrue(rows.single { it.label == i.label }.input, i.label) }
        items.filterIsInstance<Output>().forEach { o -> assertFalse(rows.single { it.label == o.label }.input, o.label) }
        // A link is an input only when it points at a shared well input that can be edited.
        items.filterIsInstance<Link>().forEach { l ->
            val target = linkTarget(wb.formula(spec.ref(l.cell)))!!
            assertEquals(WellDataCells.isEditable(WellData(), target), rows.single { it.label == l.label }.input, l.label)
        }
    }

    @Test
    fun resultTextIsWhatTheScreenFormatterWrites() {
        val (spec, r) = report("kick-tolerance")
        val calc = wb.calc(shared)
        val out = spec.sections.flatMap { it.items }.filterIsInstance<Output>().first { calc.value(spec.ref(it.cell)) is CellValue.Num }
        val row = r.rows().single { it.label == out.label }
        assertEquals(showResult(calc.value(spec.ref(out.cell)), out.dp, "number"), row.value)
        assertEquals(out.unit, row.unit)
    }

    @Test
    fun aTypedValueWinsOverTheWorkbooksOne() {
        val spec = SheetSpecs.byId("kick-tolerance")!!
        val input = spec.sections.flatMap { it.items }.filterIsInstance<Input>().first()
        val (_, r) = report("kick-tolerance", mapOf(spec.ref(input.cell) to CellValue.Num(7.25)))
        assertEquals("7.25", r.rows().single { it.label == input.label }.value)
    }

    @Test
    fun aTableBecomesAGridWithOneCellPerHeader() {
        val (spec, r) = report("kick-tolerance")
        val table = spec.sections.flatMap { it.items }.filterIsInstance<Table>().single()
        val grid = r.sections.flatMap { it.blocks }.filterIsInstance<ReportBlock.Grid>().single()
        assertEquals(table.columns.map { it.head + (it.unit?.let { u -> ", $u" } ?: "") }, grid.headers)
        assertTrue(grid.rows.isNotEmpty())
        assertTrue(grid.rows.all { it.size == table.columns.size })
        assertTrue(grid.rows.size <= table.lastRow - table.firstRow + 1)
    }

    @Test
    fun aCardsTableBecomesOneTitledRowsBlockPerRow() {
        val (spec, r) = report("bits-lcm")
        val table = spec.sections.flatMap { it.items }.filterIsInstance<Table>().single()
        assertEquals("cards", table.layout)
        val cards = r.sections.flatMap { it.blocks }.filterIsInstance<ReportBlock.Rows>().filter { it.title != null }
        assertEquals(table.lastRow - table.firstRow + 1, cards.size)
        assertTrue(cards.all { it.rows.isNotEmpty() && it.rows.size <= table.columns.size })
    }

    @Test
    fun aCardRowShowsItsUnitOnlyBesideANumber() {
        val spec = SheetSpecs.parse(
            """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Tools & reference",
                "sections": [{"items": [{"type": "table", "layout": "cards", "firstRow": 3, "lastRow": 5,
                  "columns": [{"col": "A", "head": "Depth", "unit": "ft"}, {"col": "B", "head": "Note", "kind": "text"}]}]}]}""",
        )
        val values = mapOf(
            CellRef("S", "A3") to CellValue.Err("#DIV/0!"), CellRef("S", "A4") to CellValue.Blank, CellRef("S", "A5") to CellValue.Num(5.0),
        )
        val formulas = mapOf(CellRef("S", "A3") to "1/0", CellRef("S", "A4") to "A1", CellRef("S", "A5") to "2+3")
        val kinds = mutableListOf<String>()
        val source = ReportSource(
            values, mapOf(CellRef("S", "B3") to CellValue.Num(0.12345)), formulas, { false }, ::showResult,
            { v, kind -> kinds += kind; showInput(v, kind) },
        )
        val cards = Reports.build(spec, source, "S", "Well 1", "now").sections.single().blocks.filterIsInstance<ReportBlock.Rows>()
        assertEquals(listOf("#DIV/0!", Reports.EMPTY, "5.00"), cards.map { it.rows.first().value })
        assertEquals(listOf(null, null, "ft"), cards.map { it.rows.first().unit })
        // The text cell is asked for as a table text cell, which keeps a number as typed.
        assertTrue(kinds.all { it == "choice" })
    }

    @Test
    fun aChartKeepsItsSeriesAndAxisLabels() {
        val (spec, r) = report("liner-kill-sheet")
        val chart = spec.sections.flatMap { it.items }.filterIsInstance<Chart>().single()
        val block = r.sections.flatMap { it.blocks }.filterIsInstance<ReportBlock.Chart>().single()
        assertEquals(chart.series.map { it.label }, block.series.map { it.label })
        assertEquals(chart.xLabel, block.xLabel)
        assertEquals(chart.yLabel, block.yLabel)
        assertTrue(block.series.all { it.points.isNotEmpty() })
    }

    @Test
    fun everyBundledSpecMakesAReport() {
        SheetSpecs.all.forEach { spec ->
            val (_, r) = report(spec.id)
            assertTrue(r.sections.isNotEmpty(), spec.id)
        }
    }

    // ---- which table rows are shown ----

    private fun table(trim: Boolean = false, grow: Boolean = false) =
        Table(listOf(Column("A", "a"), Column("B", "b")), firstRow = 3, lastRow = 7, trim = trim, grow = grow)

    private fun input(cells: Map<String, CellValue>): (CellRef) -> CellValue? = { cells[it.addr] }

    @Test
    fun aPlainTableShowsEveryRow() {
        assertEquals(listOf(3, 4, 5, 6, 7), table().visibleRows("S", true, input(emptyMap())) { false })
    }

    @Test
    fun aGrowingTableShowsTheRowsWithDataAndOneEmptyRow() {
        val data = mapOf("A3" to CellValue.Num(1.0), "B4" to CellValue.Text("x"))
        assertEquals(listOf(3, 4, 5), table(grow = true).visibleRows("S", true, input(data)) { false })
        assertEquals(listOf(3), table(grow = true).visibleRows("S", true, input(emptyMap())) { false })
    }

    @Test
    fun aTrimmedTableDropsTrailingEmptyRowsOnlyOnceLoaded() {
        val data = mapOf("A5" to CellValue.Num(2.0), "A4" to CellValue.Text(" "))
        assertEquals(listOf(3, 4, 5), table(trim = true).visibleRows("S", true, input(data)) { false })
        assertEquals(listOf(3, 4, 5, 6, 7), table(trim = true).visibleRows("S", false, input(data)) { false })
    }
}
