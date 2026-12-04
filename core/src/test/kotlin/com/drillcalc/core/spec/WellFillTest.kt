package com.drillcalc.core.spec

import com.drillcalc.core.WellData
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Well data entered once: a sheet's own input can take the well's value, and never does so unasked. */
class WellFillTest {

    private val spec = SheetSpecs.parse(
        """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Cementing", "sections": [
            {"title": "Well", "items": [
                {"type": "in", "cell": "B5", "label": "Open hole diameter", "unit": "in", "well": "D1"},
                {"type": "in", "cell": "B7", "label": "Casing shoe depth", "unit": "ft", "well": "D9"},
                {"type": "in", "cell": "B8", "label": "Plug length", "unit": "ft"}]},
            {"title": "Other case", "when": {"cell": "B49", "is": ["VALID"]}, "items": [
                {"type": "in", "cell": "B9", "label": "Mud weight", "unit": "ppg", "well": "D3"}]}]}""",
    )
    private fun cell(a: String) = CellRef("S", a)
    private val well = WellData(holeSize = 12.25, shoeMd = 5778.0, mudWeight = 10.2)
    private val sheet = mapOf<CellRef, CellValue>(
        cell("B5") to CellValue.Num(22.0), cell("B7") to CellValue.Num(3787.0), cell("B8") to CellValue.Num(300.0),
        cell("B9") to CellValue.Num(9.0), cell("B49") to CellValue.Text("VALID"),
    )

    private fun differences(values: Map<CellRef, CellValue> = sheet, typed: Map<CellRef, CellValue> = emptyMap(), data: WellData = well) =
        WellFill.differences(spec, data, values) { typed[it] ?: values[it] }

    @Test
    fun anInputThatNamesAWellCellIsOfferedTheWellsValue() {
        assertEquals(
            listOf(cell("B5") to 12.25, cell("B7") to 5778.0, cell("B9") to 10.2),
            differences().map { it.ref to it.well },
        )
        assertEquals(listOf("Open hole diameter", "Casing shoe depth", "Mud weight"), differences().map { it.name })
    }

    @Test
    fun onceTakenNothingIsOfferedUntilTheWellChanges() {
        val taken = differences().associate { it.ref to CellValue.Num(it.well) as CellValue }
        assertEquals(emptyList<WellDifference>(), differences(typed = taken))
        // The hole is deepened to a new section: only what changed is offered again.
        assertEquals(listOf(cell("B5") to 8.5), differences(typed = taken, data = well.copy(holeSize = 8.5)).map { it.ref to it.well })
    }

    @Test
    fun whatTheUserTypedIsComparedNotTheWorkbooksValue() {
        assertEquals(listOf(cell("B7"), cell("B9")), differences(typed = mapOf(cell("B5") to CellValue.Num(12.25))).map { it.ref })
        // An emptied box differs from any well value.
        assertTrue(cell("B5") in differences(typed = mapOf(cell("B5") to CellValue.Blank)).map { it.ref })
    }

    @Test
    fun anInputOfACaseThatDoesNotApplyIsNotOffered() {
        val other = sheet + (cell("B49") to CellValue.Text("INVALID - Ignore Results"))
        assertEquals(listOf(cell("B5"), cell("B7")), differences(values = other).map { it.ref })
    }

    @Test
    fun twoInputsWithOneLabelAreToldApartByTheirSections() {
        val twice = SheetSpecs.parse(
            """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Cementing", "sections": [
                {"title": "Depths (MD)", "items": [{"type": "in", "cell": "B10", "label": "Hole TD", "unit": "ft", "well": "D4"},
                                                   {"type": "in", "cell": "B13", "label": "Previous casing shoe", "unit": "ft", "well": "D9"}]},
                {"title": "Depths (TVD)", "items": [{"type": "in", "cell": "C10", "label": "Hole TD", "unit": "ft", "well": "D5"}]}]}""",
        )
        val well = WellData(holeMd = 7000.0, holeTvd = 6900.0, shoeMd = 5000.0)
        val all = WellFill.differences(twice, well, mapOf(cell("B10") to CellValue.Num(1.0))) { null }
        assertEquals(listOf("Depths (MD): Hole TD", "Previous casing shoe", "Depths (TVD): Hole TD"), all.map { it.name })
        assertEquals(listOf(7000.0, 5000.0, 6900.0), all.map { it.well })
        // Only the TVD differs: it is still told apart from the MD the sheet also asks for.
        val taken = mapOf<CellRef, CellValue>(cell("B10") to CellValue.Num(7000.0), cell("B13") to CellValue.Num(5000.0), cell("C10") to CellValue.Num(6800.0))
        assertEquals(listOf("Depths (TVD): Hole TD"), WellFill.differences(twice, well, taken) { taken[it] }.map { it.name })
    }

    @Test
    fun onlyAnInputThatNamesAWellCellHasAWellValue() {
        val (hole, shoe, length) = spec.sections.first().items.map { it as Input }
        assertEquals(CellRef(WellDataCells.INPUT, "D1"), WellFill.source(hole))
        assertEquals(5778.0, WellFill.wellValue(shoe, well)!!, 0.0)
        assertNull(WellFill.source(length))
        assertNull(WellFill.wellValue(length, well))
        // A name that is not a shared well input gives nothing to offer.
        assertNull(WellFill.wellValue(hole.copy(well = "ZZ99"), well))
        // A text cell of the well (the casing grade) is not a number to offer.
        assertNull(WellFill.wellValue(hole.copy(well = "D7"), well))
    }
}
