package com.drillcalc.core.sheet

import com.drillcalc.core.resourceText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The engine must reproduce the workbook recalculated with changed inputs (core/src/test/resources/.../workbook-scenarios,
 * written by tools/workbook/scenarios.py): deviated wells, nested liners, multi-component pills and other branches the
 * saved inputs never take. The values come from LibreOffice, and only for cells where LibreOffice reproduces every value
 * Excel saved, so LibreOffice stands in for Excel; where the two are known to differ, Excel's documented behaviour wins.
 *
 * A cell may be excused only by an entry in workbook-scenarios/exceptions.json ("scenario|Sheet!A1": reason); the test
 * also fails when an excused cell matches after all, so the list cannot go stale.
 */
class WorkbookScenarioTest {

    private val dir = "com/drillcalc/core/workbook-scenarios"

    private fun resource(path: String): String = requireNotNull(resourceText(path)) { "missing test resource $path" }

    @Test
    fun everyScenarioMatchesTheRecalculatedWorkbook() {
        val wb = Workbook.bundled()
        val excused = Json.parseToJsonElement(resource("$dir/exceptions.json")).jsonObject
        val usedExcuses = mutableSetOf<String>()
        val stale = mutableListOf<String>()
        val report = StringBuilder()
        var bad = 0
        for (name in Json.parseToJsonElement(resource("$dir/index.json")).jsonArray.map { it.jsonPrimitive.content }) {
            val scenario = Json.parseToJsonElement(resource("$dir/$name.json")).jsonObject
            val calc = wb.calc(SheetInputs.decode(scenario.getValue("inputs").toString()))
            var cells = 0
            var wrong = 0
            var excusedHere = 0
            val lines = mutableListOf<String>()
            for ((sheet, expected) in scenario.getValue("expected").jsonObject) {
                for ((addr, want) in expected.jsonObject) {
                    cells++
                    val key = "$name|$sheet!$addr"
                    val got = ExcelMatch.evaluate(calc, sheet, addr)
                    val diff = ExcelMatch.mismatch(want, got)
                    if (key in excused) {
                        usedExcuses += key
                        excusedHere++
                        if (diff == null) stale += key
                        continue
                    }
                    if (diff != null) {
                        wrong++
                        if (lines.size < 12) {
                            lines += "    $sheet!$addr  recalculated=$diff  engine=${ExcelMatch.describe(got)}  " +
                                "=${wb.formula(CellRef(sheet, addr))?.take(160)}"
                        }
                    }
                }
            }
            bad += wrong
            report.append("${name.padEnd(20)} ${cells.toString().padStart(6)} cells ${wrong.toString().padStart(5)} wrong ${excusedHere.toString().padStart(4)} excused\n")
            lines.forEach { report.append(it).append('\n') }
        }
        println(report)
        assertTrue(stale.isEmpty(), "excused cells that now match (remove them from exceptions.json): $stale")
        val unknown = excused.keys - usedExcuses
        assertTrue(unknown.isEmpty(), "exceptions.json names cells no scenario checks: $unknown")
        if (bad > 0) fail("$bad cells differ from the recalculated workbook:\n$report")
    }
}
