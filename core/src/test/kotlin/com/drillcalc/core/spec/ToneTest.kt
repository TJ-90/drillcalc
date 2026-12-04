package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Result colours, sections that show for one case only, and working that is folded away. */
class ToneTest {

    private fun text(s: String) = CellValue.Text(s)
    private fun num(v: Double) = CellValue.Num(v)

    private fun spec(sections: String) = SheetSpecs.parse(
        """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Tools & reference", "sections": [$sections]}""",
    )

    private fun source(values: Map<CellRef, CellValue>) = ReportSource(
        values, emptyMap(), values.mapValues { "1+1" }, { false },
        showResult = { v, _, _ -> (v as? CellValue.Text)?.s ?: (v as? CellValue.Num)?.v?.toString() ?: Reports.EMPTY },
        showInput = { v, _ -> (v as? CellValue.Num)?.v?.toString() ?: "" },
    )

    private fun cell(addr: String) = CellRef("S", addr)

    // ---- tones

    private val status = ToneRule(good = listOf("GOOD", "ADEQUATE"), warn = listOf("MARGINAL"), bad = listOf("POOR"))

    @Test
    fun aVerdictIsMatchedByHowItsTextStarts() {
        assertEquals(Tone.GOOD, status.of(text("GOOD")))
        assertEquals(Tone.GOOD, status.of(text("Adequate")))
        assertEquals(Tone.WARN, status.of(text("  MARGINAL ")))
        assertEquals(Tone.BAD, status.of(text("POOR - INCREASE GPM")))
    }

    @Test
    fun textThatFitsNothingAnEmptyCellAndAnErrorHaveNoTone() {
        assertNull(status.of(text("UNKNOWN")))
        assertNull(status.of(text("NOT GOOD")))
        assertNull(status.of(text("")))
        assertNull(status.of(CellValue.Blank))
        assertNull(status.of(null))
        assertNull(status.of(CellValue.Err("#DIV/0!")))
        assertNull(status.of(num(1.0)))
    }

    @Test
    fun theLongerFitWinsAndAStarTakesWhatIsLeft() {
        val rule = ToneRule(good = listOf("OK"), bad = listOf("*"))
        assertEquals(Tone.GOOD, rule.of(text("OK - all inputs consistent")))
        assertEquals(Tone.BAD, rule.of(text("Pull type must be DRY or WET.")))
        val nested = ToneRule(good = listOf("OK"), warn = listOf("OK BUT"))
        assertEquals(Tone.WARN, nested.of(text("OK but check the depth")))
        assertEquals(Tone.GOOD, nested.of(text("OK")))
    }

    @Test
    fun betweenEqualFitsTheWorseToneWins() {
        assertEquals(Tone.BAD, ToneRule(good = listOf("CHECK"), bad = listOf("CHECK")).of(text("CHECK")))
        assertEquals(Tone.WARN, ToneRule(good = listOf("*"), warn = listOf("*")).of(text("anything")))
    }

    @Test
    fun aNumberIsJudgedByComparisons() {
        val force = ToneRule(good = listOf(">0"), bad = listOf("<0"))
        assertEquals(Tone.GOOD, force.of(num(76.1)))
        assertEquals(Tone.BAD, force.of(num(-0.5)))
        assertNull(force.of(num(0.0)))
        // Text in a cell that usually holds a number ("N/A - conventional") is not judged by a comparison.
        assertNull(force.of(text("N/A - conventional")))
        val ratio = ToneRule(good = listOf(">= 1.2"), warn = listOf(">=1"), bad = listOf("<1"))
        assertEquals(Tone.BAD, ratio.of(num(0.99)))
        // 1.25 fits both ">= 1.2" and ">=1": equal fits, so the worse tone. Write ranges that do not overlap.
        assertEquals(Tone.WARN, ratio.of(num(1.25)))
        assertEquals(Tone.GOOD, ToneRule(good = listOf("=0"), bad = listOf("<>0")).of(num(0.0)))
        assertEquals(Tone.BAD, ToneRule(good = listOf("=0"), bad = listOf("<>0")).of(num(-3.5)))
    }

    @Test
    fun aResultCanTakeItsToneFromAnotherCell() {
        val s = spec(
            """{"items": [
                {"type": "out", "cell": "H22", "label": "Ratio", "tone": {"cell": "H24", "good": ["GOOD"], "bad": ["POOR"]}},
                {"type": "out", "cell": "H24", "label": "Status", "tone": {"good": ["GOOD"], "bad": ["POOR"]}},
                {"type": "out", "cell": "H30", "label": "Plain"}]}""",
        )
        val (ratio, verdict, plain) = s.sections.single().items.map { it as Output }
        val values = mapOf(cell("H22") to num(0.7), cell("H24") to text("POOR - INCREASE GPM"), cell("H30") to num(1.0))
        assertEquals(Tone.BAD, ratio.toneOf(s, values))
        assertEquals(Tone.BAD, verdict.toneOf(s, values))
        assertNull(plain.toneOf(s, values))
        // The judged cell is evaluated with the rest of the sheet.
        assertTrue(cell("H24") in s.cells())
        val row = Reports.build(s, source(values), "S", "W", "now").sections.single().blocks.filterIsInstance<ReportBlock.Rows>().single().rows
        assertEquals(listOf(Tone.BAD, Tone.BAD, null), row.map { it.tone })
    }

    @Test
    fun theHeroIsTonedLikeAnyResult() {
        val s = SheetSpecs.parse(
            """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Tools & reference",
                "hero": {"cell": "H18", "label": "KT", "tone": {"cell": "AA5", "warn": ["*"]}},
                "sections": [{"items": [{"type": "note", "text": "n"}]}]}""",
        )
        assertTrue(cell("AA5") in s.cells())
        val low = mapOf(cell("H18") to num(12.9), cell("AA5") to text("Kick tolerance is below 20 bbl."))
        assertEquals(Tone.WARN, Reports.build(s, source(low), "S", "W", "now").hero!!.tone)
        val fine = mapOf(cell("H18") to num(60.0), cell("AA5") to text(""))
        assertNull(Reports.build(s, source(fine), "S", "W", "now").hero!!.tone)
    }

    // ---- sections for one case

    private val cases = spec(
        """{"title": "Always", "items": [{"type": "out", "cell": "B1", "label": "Common"}]},
           {"title": "Open hole", "when": {"cell": "B49", "is": ["VALID"]}, "items": [
               {"type": "check", "cell": "AA1"}, {"type": "out", "cell": "B50", "label": "Open hole volume"}]},
           {"title": "Across shoe", "when": {"cell": "B61", "is": ["VALID"]}, "items": [
               {"type": "check", "cell": "AA2"}, {"type": "out", "cell": "B66", "label": "Across shoe volume"}]}""",
    )

    private fun caseValues(open: String, across: String) = mapOf(
        cell("B1") to num(1.0), cell("B49") to text(open), cell("B61") to text(across),
        cell("B50") to num(65.0), cell("B66") to num(70.0),
        cell("AA1") to text("Open hole warning"), cell("AA2") to text("Across shoe warning"),
    )

    @Test
    fun aSectionShowsOnlyWhileItsCaseApplies() {
        val values = caseValues("VALID", "INVALID - Ignore Results")
        assertEquals(listOf(true, true, false), cases.sections.map { it.applies(cases, values) })
        // "INVALID" does not start with "VALID", and a case is not shown before the sheet has been evaluated.
        assertEquals(listOf(true, false, false), cases.sections.map { it.applies(cases, emptyMap()) })
        assertTrue(cell("B49") in cases.cells() && cell("B61") in cases.cells())
    }

    @Test
    fun aReportLeavesOutTheCasesThatDoNotApplyAndTheirWarnings() {
        val r = Reports.build(cases, source(caseValues("INVALID - Ignore Results", "VALID")), "S", "W", "now")
        assertEquals(listOf("Always", "Across shoe"), r.sections.map { it.title })
        assertEquals(listOf("Across shoe warning"), r.warnings.map { it.message })
    }

    @Test
    fun aCaseInErrorIsNotShown() {
        val values = caseValues("VALID", "VALID") + (cell("B49") to CellValue.Err("#VALUE!"))
        assertEquals(listOf(true, false, true), cases.sections.map { it.applies(cases, values) })
    }

    @Test
    fun whenNoCaseAppliesTheScreenAndTheReportSaySo() {
        val broken = caseValues("VALID", "VALID") + (cell("B49") to CellValue.Err("#DIV/0!")) + (cell("B61") to CellValue.Err("#DIV/0!"))
        assertTrue(cases.noCaseApplies(broken))
        assertEquals(listOf(SheetSpec.NO_CASE), Reports.build(cases, source(broken), "S", "W", "now").warnings.map { it.message })
        assertTrue(cases.noCaseApplies(caseValues("INVALID - Ignore Results", "INVALID - Ignore Results")))
        // One case applying is enough, nothing is said before the sheet is evaluated, and a sheet without cases never says it.
        assertFalse(cases.noCaseApplies(caseValues("INVALID - Ignore Results", "VALID")))
        assertFalse(cases.noCaseApplies(emptyMap()))
        assertFalse(working.noCaseApplies(workingValues))
    }

    // ---- working

    private val working = spec(
        """{"title": "Result", "items": [
               {"type": "in", "cell": "B17", "label": "Conversion", "detail": true},
               {"type": "out", "cell": "B26", "label": "Capacity", "detail": true},
               {"type": "out", "cell": "B51", "label": "Sacks"}]},
           {"title": "Capacities", "detail": true, "items": [{"type": "out", "cell": "B27", "label": "Casing capacity"}]}""",
    )
    private val workingValues = mapOf(cell("B17") to num(5.6146), cell("B26") to num(0.47), cell("B51") to num(318.0), cell("B27") to num(0.49))

    private fun Report.labels() = sections.map { s -> s.title to s.blocks.filterIsInstance<ReportBlock.Rows>().flatMap { it.rows }.map { it.label } }

    @Test
    fun workingIsMarkedOnItemsAndOnSections() {
        assertEquals(listOf(true, true, false), working.sections[0].items.map { it.isDetail })
        assertFalse(working.sections[0].detail)
        assertTrue(working.sections[1].detail)
        // Working is still evaluated: opening it must not wait for a second pass.
        assertTrue(listOf("B17", "B26", "B27").all { cell(it) in working.cells() })
    }

    @Test
    fun aReportShowsWorkingOnlyInTheSectionsTheUserOpened() {
        val closed = Reports.build(working, source(workingValues), "S", "W", "now")
        assertEquals(listOf("Result" to listOf("Sacks")), closed.labels())
        val first = Reports.build(working, source(workingValues), "S", "W", "now", expanded = setOf(0))
        assertEquals(listOf("Result" to listOf("Conversion", "Capacity", "Sacks")), first.labels())
        val both = Reports.build(working, source(workingValues), "S", "W", "now", expanded = setOf(0, 1))
        assertEquals(listOf("Result" to listOf("Conversion", "Capacity", "Sacks"), "Capacities" to listOf("Casing capacity")), both.labels())
    }
}
