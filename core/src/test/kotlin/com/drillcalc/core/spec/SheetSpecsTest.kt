package com.drillcalc.core.spec

import com.drillcalc.core.WellData
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.sheet.Workbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetSpecsTest {

    /** Every bundled spec must load in the app exactly as tools/sheetspec/validate.py accepted it. */
    @Test
    fun everyBundledSpecParses() {
        val specs = SheetSpecs.all
        assertTrue("no specs bundled", specs.isNotEmpty())
        assertEquals("duplicate ids", specs.size, specs.map { it.id }.toSet().size)
        assertEquals("two specs for one sheet", specs.size, specs.map { it.sheet }.toSet().size)
        specs.forEach { assertTrue("${it.id}: unknown group ${it.group}", it.group in Groups.all) }
    }

    /**
     * What the app does when a calculator opens: evaluate every cell the spec shows. With the workbook's own
     * inputs nothing may fail, every result must be a formula, every link must point at a cell, and the hero
     * must be a number.
     */
    @Test
    fun everySpecEvaluatesOnTheBundledWorkbook() {
        val wb = Workbook.bundled()
        val calc = wb.calc(WellDataCells.toCells(WellData()))
        val problems = mutableListOf<String>()
        for (spec in SheetSpecs.all) {
            for (ref in spec.cells()) {
                val v = runCatching { calc.value(ref) }.getOrElse { CellValue.Err("threw $it") }
                if (v is CellValue.Err && v.code !in excelErrors) problems += "${spec.id} ${ref.addr}: ${v.code}"
            }
            spec.hero?.let { if (calc.value(spec.ref(it.cell)) !is CellValue.Num) problems += "${spec.id}: hero ${it.cell} is not a number" }
            for (item in spec.sections.flatMap { it.items }) when (item) {
                is Output -> if (wb.formula(spec.ref(item.cell)) == null) problems += "${spec.id} ${item.cell}: out is not a formula"
                is Link -> if (linkTarget(wb.formula(spec.ref(item.cell))) == null) problems += "${spec.id} ${item.cell}: link is not a single-cell reference"
                is Check -> calc.value(spec.ref(item.cell)).let {
                    if (it is CellValue.Num || it is CellValue.Bool || it is CellValue.Err) problems += "${spec.id} ${item.cell}: check must give text, not $it"
                }
                else -> Unit
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** A tone or a case is read from a cell the workbook calculates, and the workbook's own example must be coloured. */
    @Test
    fun everyToneAndCaseIsJudgedOnAFormulaCell() {
        val wb = Workbook.bundled()
        val calc = wb.calc(WellDataCells.toCells(WellData()))
        val problems = mutableListOf<String>()
        for (spec in SheetSpecs.all) {
            val outputs = listOfNotNull(spec.hero) + spec.sections.flatMap { it.items }.filterIsInstance<Output>()
            for (out in outputs) {
                val rule = out.tone ?: continue
                val judged = spec.ref(rule.cell ?: out.cell)
                if (wb.formula(judged) == null) problems += "${spec.id} ${out.cell}: tone judges ${judged.addr}, which is not a formula"
                val v = calc.value(judged)
                val textRule = (rule.good + rule.warn + rule.bad).any { it != Match.ANY && !Match.isComparison(it) }
                if (v is CellValue.Text && v.s.isNotBlank() && textRule && rule.of(v) == null) problems += "${spec.id} ${out.cell}: \"${v.s}\" gets no tone"
            }
            for (section in spec.sections) section.whenIs?.let {
                if (wb.formula(spec.ref(it.cell)) == null) problems += "${spec.id}: section \"${section.title}\" depends on ${it.cell}, which is not a formula"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /**
     * The balanced plug sheet works three cases side by side and marks one VALID. Whatever the depths, the screen
     * shows that case's drawing and results and no other, and the drawing agrees with the workbook on where the plug is.
     */
    @Test
    fun theBalancedPlugShowsOnlyTheCaseTheWorkbookMarksValid() {
        val spec = SheetSpecs.byId("balanced-cement-plug")!!
        val wb = Workbook.bundled()
        fun cell(a: String) = spec.ref(a)
        val cases = listOf(
            // the workbook's example: 65 bbl with its base at 5,640 ft, shoe at 3,787 ft
            Triple(emptyMap(), "Plug entirely in open hole", PlugScene.Position.OPEN_HOLE),
            Triple(mapOf(cell("B20") to CellValue.Num(3850.0)), "Plug across the casing shoe", PlugScene.Position.ACROSS_SHOE),
            Triple(mapOf(cell("B20") to CellValue.Num(3700.0)), "Plug entirely in cased hole", PlugScene.Position.CASED_HOLE),
            // a plug whose base is exactly at the shoe is inside the casing
            Triple(mapOf(cell("B20") to CellValue.Num(3787.0)), "Plug entirely in cased hole", PlugScene.Position.CASED_HOLE),
        )
        for ((typed, title, position) in cases) {
            val calc = wb.calc(WellDataCells.toCells(WellData()) + typed)
            val values = spec.cells().associateWith { calc.value(it) }
            val shown = spec.sections.filter { it.whenIs != null && it.applies(spec, values) }
            assertEquals("$title: one drawing and one set of results", listOf(null, title), shown.map { it.title })
            val scene = (shown.first().items.single() as Plug).scene(spec, values)
            assertEquals(title, position, scene?.position)
            // The drawing's settled top is the sheet's top of plug, and its balanced top that case's top of cement.
            val results = shown.last().items.filterIsInstance<Output>()
            val toc = results.single { it.label == "Top of cement" }
            assertEquals(title, (values[cell(toc.cell)] as CellValue.Num).v, scene!!.topPipeIn, 0.0)
            assertEquals(title, (values[cell("B45")] as CellValue.Num).v, scene.top, 0.0)
            assertTrue("$title: cement stands higher with the pipe in", scene.topPipeIn < scene.top)
        }
    }

    /**
     * What a spec promises about the three things added to a screen's top: a key result is a row further down, an
     * input that names a well cell names a number the app shares between screens, and a drawing can be drawn from
     * the workbook's own example.
     */
    @Test
    fun keyResultsWellInputsAndDrawingsHoldOnTheBundledWorkbook() {
        val wb = Workbook.bundled()
        val well = WellData()
        val calc = wb.calc(WellDataCells.toCells(well))
        val problems = mutableListOf<String>()
        for (spec in SheetSpecs.all) {
            val values = spec.cells().associateWith { calc.value(it) }
            val rows = spec.sections.filter { !it.detail }.flatMap { it.items }.filterIsInstance<Output>().filter { !it.detail }.map { it.cell }
            spec.key.filter { it !in rows }.forEach { problems += "${spec.id}: key $it is not a result on screen" }
            if (spec.key.isNotEmpty() && spec.keyResults(values).isEmpty()) problems += "${spec.id}: no key result shows for the workbook's example"
            for (item in spec.sections.flatMap { it.items }) when (item) {
                is Input -> if (item.well != null) {
                    if (WellFill.wellValue(item, well) == null) problems += "${spec.id} ${item.cell}: well ${item.well} is not a shared number input"
                    if (values[spec.ref(item.cell)] !is CellValue.Num) problems += "${spec.id} ${item.cell}: takes a well value but holds no number"
                }
                is Bore -> {
                    // Every address holds a depth, and the example gives something to draw. A fluid may have no
                    // height in the example (a job with no lead slurry), so not every fluid need appear.
                    item.cells().filter { values[spec.ref(it)] !is CellValue.Num }.forEach { problems += "${spec.id}: bore cell $it holds no number" }
                    if (item.scene(spec, values) == null) problems += "${spec.id}: bore at ${item.bottom} cannot be drawn from the workbook's example"
                }
                else -> Unit
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private val excelErrors = setOf("#DIV/0!", "#N/A", "#VALUE!", "#REF!", "#NAME?", "#NUM!")
}
