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

    private val excelErrors = setOf("#DIV/0!", "#N/A", "#VALUE!", "#REF!", "#NAME?", "#NUM!")
}
