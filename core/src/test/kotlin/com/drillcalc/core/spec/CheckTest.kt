package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckTest {

    private fun spec(vararg items: String) = SheetSpecs.parse(
        """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Tools & reference",
            "sections": [{"title": "T", "items": [${items.joinToString(",")}]}]}""",
    )

    @Test
    fun aCheckItemParsesWithLevelWarnByDefault() {
        val s = spec("""{"type": "check", "cell": "K3"}""", """{"type": "check", "cell": "S!K4", "level": "stop"}""")
        assertEquals(listOf(Check("K3", CheckLevel.WARN), Check("S!K4", CheckLevel.STOP)), s.sections.single().items)
    }

    @Test
    fun anUnknownLevelIsRefused() {
        val result = runCatching { spec("""{"type": "check", "cell": "K3", "level": "info"}""") }
        assertTrue(result.isFailure)
    }

    @Test
    fun theCellAndItsSheetAreEvaluatedWithTheRestOfTheSpec() {
        val s = spec("""{"type": "check", "cell": "K3"}""", """{"type": "check", "cell": "Other!K4"}""", """{"type": "in", "cell": "B2", "label": "x"}""")
        assertEquals(listOf(CellRef("S", "K3"), CellRef("Other", "K4"), CellRef("S", "B2")), s.cells())
    }

    @Test
    fun onlyNonBlankTextIsAMessage() {
        val check = Check("K3")
        assertEquals("Shoe too shallow", check.message(CellValue.Text("Shoe too shallow")))
        assertEquals("trimmed", check.message(CellValue.Text("  trimmed ")))
        assertNull(check.message(CellValue.Text("")))
        assertNull(check.message(CellValue.Text("   ")))
        assertNull(check.message(CellValue.Blank))
        assertNull(check.message(null))
        assertNull(check.message(CellValue.Num(0.0)))
        assertNull(check.message(CellValue.Bool(true)))
        assertNull(check.message(CellValue.Err("#N/A")))
    }

    @Test
    fun aStopInErrorSaysItCouldNotCheckWhereAWarningStaysQuiet() {
        assertEquals("Could not check (#N/A)", Check("K3", CheckLevel.STOP).message(CellValue.Err("#N/A")))
        assertNull(Check("K3", CheckLevel.WARN).message(CellValue.Err("#N/A")))
        assertEquals("Stop pumping", Check("K3", CheckLevel.STOP).message(CellValue.Text("Stop pumping")))
        assertNull(Check("K3", CheckLevel.STOP).message(CellValue.Text("")))
    }

    @Test
    fun aReportListsOnlyTheMessagesBeingRaised() {
        val s = spec(
            """{"type": "check", "cell": "K1"}""", """{"type": "check", "cell": "K2", "level": "stop"}""",
            """{"type": "check", "cell": "K3"}""", """{"type": "in", "cell": "B2", "label": "x"}""",
        )
        val values = mapOf(
            CellRef("S", "K1") to CellValue.Text(""),
            CellRef("S", "K2") to CellValue.Text("Stop pumping"),
            CellRef("S", "K3") to CellValue.Text("Check the shoe"),
            CellRef("S", "B2") to CellValue.Num(1.0),
        )
        val source = ReportSource(values, emptyMap(), values.mapValues { null }, { false }, { v, _, _ -> v.toString() }, { v, _ -> v.toString() })
        val report = Reports.build(s, source, "S", "Well 1", "now")
        assertEquals(listOf(ReportWarning(CheckLevel.STOP, "Stop pumping"), ReportWarning(CheckLevel.WARN, "Check the shoe")), report.warnings)
        // A check is never a row of the report.
        assertEquals(listOf("x"), report.sections.single().blocks.filterIsInstance<ReportBlock.Rows>().single().rows.map { it.label })
    }
}
