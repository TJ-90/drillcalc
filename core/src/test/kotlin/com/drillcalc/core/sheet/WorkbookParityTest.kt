package com.drillcalc.core.sheet

import com.drillcalc.core.resourceText
import com.drillcalc.core.NumberFormat
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/**
 * The engine must reproduce the value Excel saved for every formula cell of every sheet
 * (core/src/test/resources/.../workbook-expected, written by tools/workbook/export.py).
 *
 * A cell may be excused only by an entry in parity-exceptions.json with a reason; the test
 * also fails when an excused cell matches after all, so the list cannot go stale.
 */
class WorkbookParityTest {

    private fun resource(path: String): String = requireNotNull(resourceText(path)) { "missing test resource $path" }

    /**
     * Wall time to evaluate every formula cell of a fresh Workbook (so it includes loading and parsing every
     * sheet, whatever ran earlier in this JVM), then one small sheet with a fresh Calc, as after an input edit.
     */
    private fun time(): String {
        var t = TimeSource.Monotonic.markNow()
        val wb = Workbook { name -> resource("com/drillcalc/core/workbook/$name") }
        val calc = wb.calc()
        var cells = 0
        for (sheet in wb.sheetNames) for (addr in wb.formulaCells(sheet)) {
            runCatching { calc.value(sheet, addr) }
            cells++
        }
        val fullMs = t.elapsedNow().toDouble(DurationUnit.MILLISECONDS)
        val small = "Kick Tolerance"
        t = TimeSource.Monotonic.markNow()
        val fresh = wb.calc()
        val smallCells = wb.formulaCells(small).onEach { runCatching { fresh.value(small, it) } }.size
        val smallMs = t.elapsedNow().toDouble(DurationUnit.MILLISECONDS)
        return "TIMING all $cells formula cells from a fresh Workbook (load + parse + evaluate): " +
            "${NumberFormat.fixed(fullMs, 0, false)} ms; $small ($smallCells cells) with a fresh Calc: ${NumberFormat.fixed(smallMs, 2, false)} ms"
    }

    @Test
    fun everyFormulaCellMatchesExcel() {
        val json = Json
        val index = json.parseToJsonElement(resource("com/drillcalc/core/workbook/index.json")).jsonObject
        val excused = json.parseToJsonElement(resource("com/drillcalc/core/workbook-expected/parity-exceptions.json")).jsonObject
        val wb = Workbook.bundled()
        val calc = wb.calc()
        val timing = time()
        val report = StringBuilder()
        var total = 0
        var bad = 0
        val stale = mutableListOf<String>()
        val usedExcuses = mutableSetOf<String>()
        for (entry in index.getValue("sheets").jsonArray) {
            val sheet = entry.jsonObject.getValue("name").jsonPrimitive.content
            val slug = entry.jsonObject.getValue("slug").jsonPrimitive.content
            val expected = json.parseToJsonElement(resource("com/drillcalc/core/workbook-expected/$slug.json")).jsonObject
            val cells = expected.getValue("formula").jsonObject + expected.getValue("spill").jsonObject
            var sheetBad = 0
            val lines = mutableListOf<String>()
            for ((addr, want) in cells) {
                total++
                val key = "$sheet!$addr"
                val got = ExcelMatch.evaluate(calc, sheet, addr)
                val diff = ExcelMatch.mismatch(want, got)
                if (key in excused) {
                    usedExcuses += key
                    if (diff == null) stale += key
                    continue
                }
                if (diff != null) {
                    sheetBad++
                    if (lines.size < 12) lines += "    $addr  excel=$diff  engine=${ExcelMatch.describe(got)}  =${wb.formula(CellRef(sheet, addr))?.take(160)}"
                }
            }
            bad += sheetBad
            report.append("${sheet.padEnd(32)} ${cells.size.toString().padStart(6)} cells ${sheetBad.toString().padStart(6)} wrong\n")
            lines.forEach { report.append(it).append('\n') }
        }
        println(report)
        println("TOTAL $total formula cells, $bad wrong, ${usedExcuses.size} excused")
        println(timing)
        assertTrue(stale.isEmpty(), "excused cells that now match (remove them from parity-exceptions.json): $stale")
        val unknown = excused.keys - usedExcuses
        assertTrue(unknown.isEmpty(), "parity-exceptions.json names cells that are not formula cells: $unknown")
        if (bad > 0) fail("$bad of $total formula cells differ from Excel:\n$report")
    }
}
