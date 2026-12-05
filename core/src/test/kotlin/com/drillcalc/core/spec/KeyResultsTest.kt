package com.drillcalc.core.spec

import com.drillcalc.core.NumberFormat
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The results a screen shows first, and the same rows at the head of its report. */
class KeyResultsTest {

    private val spec = SheetSpecs.parse(
        """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Cementing",
            "hero": {"cell": "B1", "label": "Displacement", "unit": "bbl"},
            "key": ["B60", "B40", "B50", "B30"],
            "sections": [
              {"title": "Inputs", "items": [{"type": "in", "cell": "B5", "label": "Hole size", "unit": "in"}]},
              {"title": "Results", "items": [
                 {"type": "out", "cell": "B30", "label": "Status", "tone": {"good": ["OK"], "bad": ["*"]}},
                 {"type": "out", "cell": "B31", "label": "Not key", "unit": "bbl"},
                 {"type": "out", "cell": "B40", "label": "Cement volume", "unit": "bbl", "dp": 1, "hint": "With excess"}]},
              {"title": "Open hole", "when": {"cell": "B49", "is": ["VALID"]}, "items": [{"type": "out", "cell": "B50", "label": "Sacks", "dp": 0}]},
              {"title": "Cased hole", "when": {"cell": "B79", "is": ["VALID"]}, "items": [{"type": "out", "cell": "B60", "label": "Sacks", "dp": 0}]}]}""",
    )
    private fun cell(a: String) = CellRef("S", a)
    private val values = mapOf<CellRef, CellValue>(
        cell("B1") to CellValue.Num(104.4), cell("B5") to CellValue.Num(22.0), cell("B30") to CellValue.Text("OK"),
        cell("B31") to CellValue.Num(1.0), cell("B40") to CellValue.Num(65.04), cell("B50") to CellValue.Num(318.0),
        cell("B60") to CellValue.Num(290.0), cell("B49") to CellValue.Text("VALID"), cell("B79") to CellValue.Text("INVALID - Ignore Results"),
    )
    private fun source(v: Map<CellRef, CellValue>) = ReportSource(
        v, emptyMap(), v.mapValues { "1+1" }, { false },
        showResult = { x, dp, _ -> (x as? CellValue.Text)?.s ?: (x as? CellValue.Num)?.let { NumberFormat.fixed(it.v, dp, grouping = false) } ?: Reports.EMPTY },
        showInput = { x, _ -> (x as? CellValue.Num)?.v?.toString() ?: "" },
    )

    @Test
    fun keyResultsComeInTheOrderListedFromTheCaseThatApplies() {
        assertEquals(listOf("B40", "B50", "B30"), spec.keyResults(values).map { it.cell })
        val cased = values + (cell("B49") to CellValue.Text("INVALID")) + (cell("B79") to CellValue.Text("VALID"))
        assertEquals(listOf("B60", "B40", "B30"), spec.keyResults(cased).map { it.cell })
        // Before the sheet is evaluated no case is known to apply.
        assertEquals(listOf("B40", "B30"), spec.keyResults(emptyMap()).map { it.cell })
    }

    @Test
    fun aKeyRowIsTheItemsOwnRow() {
        val row = spec.keyResults(values).first()
        assertEquals(Output("B40", "Cement volume", unit = "bbl", dp = 1, hint = "With excess"), row)
        assertEquals(Tone.GOOD, spec.keyResults(values).last().toneOf(spec, values))
    }

    @Test
    fun theReportOpensWithTheSameKeyResults() {
        val report = Reports.build(spec, source(values), "S", "W", "now")
        assertEquals(listOf(SheetSpec.KEY_TITLE, "Inputs", "Results", "Open hole"), report.sections.map { it.title })
        val key = report.sections.first().blocks.filterIsInstance<ReportBlock.Rows>().single().rows
        assertEquals(listOf("Cement volume" to "65.0", "Sacks" to "318", "Status" to "OK"), key.map { it.label to it.value })
        assertEquals(listOf("bbl", null, null), key.map { it.unit })
        assertEquals(listOf(null, null, Tone.GOOD), key.map { it.tone })
        // Each key row reads exactly as its row further down.
        val below = report.sections.drop(1).flatMap { it.blocks }.filterIsInstance<ReportBlock.Rows>().flatMap { it.rows }
        assertTrue(key.all { it in below })
    }

    @Test
    fun aSheetWithNoKeyResultsHasNoSuchSection() {
        val plain = spec.copy(key = emptyList())
        assertEquals(emptyList<Output>(), plain.keyResults(values))
        assertEquals(listOf("Inputs", "Results", "Open hole"), Reports.build(plain, source(values), "S", "W", "now").sections.map { it.title })
    }

    @Test
    fun workingIsNeverAKeyResult() {
        val folded = SheetSpecs.parse(
            """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Cementing", "key": ["B26", "B27", "B51"],
                "sections": [
                  {"title": "Result", "items": [{"type": "out", "cell": "B26", "label": "Capacity", "detail": true}, {"type": "out", "cell": "B51", "label": "Sacks"}]},
                  {"title": "Capacities", "detail": true, "items": [{"type": "out", "cell": "B27", "label": "Casing capacity"}]}]}""",
        )
        assertEquals(listOf("B51"), folded.keyResults(mapOf(cell("B51") to CellValue.Num(1.0))).map { it.cell })
    }
}
