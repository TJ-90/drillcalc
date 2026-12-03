package com.drillcalc.core.sheet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/**
 * The engine must reproduce the value Excel saved for every formula cell of every sheet
 * (core/src/test/resources/.../workbook-expected, written by tools/workbook/export.py).
 *
 * A cell may be excused only by an entry in parity-exceptions.json with a reason; the test
 * also fails when an excused cell matches after all, so the list cannot go stale.
 */
class WorkbookParityTest {

    private fun resource(path: String): String =
        requireNotNull(javaClass.getResourceAsStream(path)) { "missing test resource $path" }.bufferedReader().use { it.readText() }

    private fun describe(v: CellValue): String = when (v) {
        is CellValue.Num -> v.v.toString()
        is CellValue.Text -> "\"${v.s}\""
        is CellValue.Bool -> v.b.toString().uppercase()
        is CellValue.Err -> v.code
        CellValue.Blank -> "(blank)"
    }

    /** null = match, otherwise a description of what Excel saved. */
    private fun mismatch(expected: kotlinx.serialization.json.JsonElement, actual: CellValue): String? {
        when {
            expected is JsonNull ->                       // Excel saved nothing: the formula returned ""
                return if (actual == CellValue.Blank || actual == CellValue.Text("")) null else "(empty)"
            expected is JsonObject -> {
                val code = expected.getValue("e").jsonPrimitive.content
                return if (actual == CellValue.Err(code)) null else code
            }
            expected is JsonPrimitive && expected.isString ->
                return if (actual == CellValue.Text(expected.content)) null else "\"${expected.content}\""
            expected is JsonPrimitive && expected.booleanOrNull != null ->
                return if (actual == CellValue.Bool(expected.booleanOrNull!!)) null else expected.content.uppercase()
            expected is JsonPrimitive -> {
                val e = expected.doubleOrNull ?: return "unreadable ${expected.content}"
                val a = (actual as? CellValue.Num)?.v ?: return e.toString()
                return if (abs(a - e) <= max(1e-9, abs(e) * 1e-9)) null else e.toString()
            }
            else -> return "unreadable $expected"
        }
    }

    /**
     * Wall time to evaluate every formula cell of a fresh Workbook (so it includes loading and parsing every
     * sheet, whatever ran earlier in this JVM), then one small sheet with a fresh Calc, as after an input edit.
     */
    private fun time(): String {
        var t = System.nanoTime()
        val wb = Workbook { name -> resource("/com/drillcalc/core/workbook/$name") }
        val calc = wb.calc()
        var cells = 0
        for (sheet in wb.sheetNames) for (addr in wb.formulaCells(sheet)) {
            runCatching { calc.value(sheet, addr) }
            cells++
        }
        val fullMs = (System.nanoTime() - t) / 1e6
        val small = "Kick Tolerance"
        t = System.nanoTime()
        val fresh = wb.calc()
        val smallCells = wb.formulaCells(small).onEach { runCatching { fresh.value(small, it) } }.size
        val smallMs = (System.nanoTime() - t) / 1e6
        return String.format("TIMING all %d formula cells from a fresh Workbook (load + parse + evaluate): %.0f ms; %s (%d cells) with a fresh Calc: %.2f ms", cells, fullMs, small, smallCells, smallMs)
    }

    @Test
    fun everyFormulaCellMatchesExcel() {
        val json = Json
        val index = json.parseToJsonElement(resource("/com/drillcalc/core/workbook/index.json")).jsonObject
        val excused = json.parseToJsonElement(resource("/com/drillcalc/core/workbook-expected/parity-exceptions.json")).jsonObject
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
            val expected = json.parseToJsonElement(resource("/com/drillcalc/core/workbook-expected/$slug.json")).jsonObject
            val cells = expected.getValue("formula").jsonObject + expected.getValue("spill").jsonObject
            var sheetBad = 0
            val lines = mutableListOf<String>()
            for ((addr, want) in cells) {
                total++
                val key = "$sheet!$addr"
                val got = try {
                    calc.value(sheet, addr)
                } catch (t: Throwable) {
                    CellValue.Err("threw ${t.javaClass.simpleName}: ${t.message}")
                }
                val diff = mismatch(want, got)
                if (key in excused) {
                    usedExcuses += key
                    if (diff == null) stale += key
                    continue
                }
                if (diff != null) {
                    sheetBad++
                    if (lines.size < 12) lines += "    $addr  excel=$diff  engine=${describe(got)}  =${wb.formula(CellRef(sheet, addr))?.take(160)}"
                }
            }
            bad += sheetBad
            report.append(String.format("%-32s %6d cells %6d wrong%n", sheet, cells.size, sheetBad))
            lines.forEach { report.append(it).append('\n') }
        }
        println(report)
        println("TOTAL $total formula cells, $bad wrong, ${usedExcuses.size} excused")
        println(timing)
        assertTrue("excused cells that now match (remove them from parity-exceptions.json): $stale", stale.isEmpty())
        val unknown = excused.keys - usedExcuses
        assertTrue("parity-exceptions.json names cells that are not formula cells: $unknown", unknown.isEmpty())
        if (bad > 0) fail("$bad of $total formula cells differ from Excel:\n$report")
    }
}
