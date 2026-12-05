package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BoreSceneTest {

    private fun fluid(label: String, kind: FluidKind, top: Double, bottom: Double, where: FluidWhere = FluidWhere.ANNULUS, length: Double? = null, callout: Boolean = true) =
        BoreScene.Fluid(label, kind, where, top, bottom, length, callout)

    /** A casing job: 9,000 ft shoe in a hole to 9,010 ft, lead from 6,000 ft, tail from 8,000 ft, previous shoe at 5,500 ft. */
    private val job = BoreScene.of(
        bottom = 9010.0,
        shoe = BoreScene.Mark("Previous casing shoe", 5500.0),
        string = BoreScene.Pipe("Casing", 0.0, 9000.0),
        fluids = listOf(
            fluid("Lead slurry", FluidKind.LEAD, 6000.0, 8000.0),
            fluid("Tail slurry", FluidKind.TAIL, 8000.0, 9000.0),
            fluid("Shoe track", FluidKind.TAIL, 8920.0, 9000.0, FluidWhere.STRING, callout = false),
        ),
        marks = listOf(BoreScene.Mark("Float collar", 8920.0)),
        unit = "ft",
    )!!

    @Test
    fun theDrawingHoldsEverythingNamedAndAShoeALittleAboveIt() {
        assertTrue(job.shoeInView)
        assertTrue(job.from < 5500.0 && job.from > 0.0)
        assertTrue(job.to > 9010.0)
        // Depth grows down the drawing and nothing named sits on its edge.
        val ys = listOf(5500.0, 6000.0, 8000.0, 8920.0, 9000.0, 9010.0).map { job.at(it) }
        assertEquals(ys.sorted(), ys)
        assertTrue(ys.first() > 0f && ys.last() < 1f)
        assertEquals(0f, job.at(0.0))
        assertEquals(1f, job.at(99999.0))
    }

    @Test
    fun aShoeFarAboveTheFluidsStaysOutOfTheDrawing() {
        val far = BoreScene.of(9010.0, BoreScene.Mark("Previous casing shoe", 500.0), null, listOf(fluid("Tail slurry", FluidKind.TAIL, 8000.0, 9000.0)), emptyList(), "ft")!!
        assertFalse(far.shoeInView)
        assertTrue(far.from > 500.0)
        assertEquals(listOf("Top of tail slurry"), far.callouts.map { it.label })
    }

    @Test
    fun aShoeBelowTheHoleDrawnOrAtSurfaceIsNotInTheDrawing() {
        val tail = fluid("Tail slurry", FluidKind.TAIL, 8536.0, 9036.0)
        // A tieback: the casing it runs inside is set deeper than the string being cemented.
        val tieback = BoreScene.of(9036.0, BoreScene.Mark("Previous casing shoe", 9050.0), BoreScene.Pipe("Casing", 0.0, 9036.0), listOf(tail), emptyList(), "ft")!!
        assertEquals(9050.0, tieback.shoe!!.depth, 0.0)
        // It lies inside the stretch drawn, under the hole's bottom, and is still not in view.
        assertTrue(9050.0 in tieback.from..tieback.to)
        assertFalse(tieback.shoeInView)
        assertEquals(listOf("Top of tail slurry"), tieback.callouts.map { it.label })
        // "Set 0 if there is no previous casing": no shoe, so nothing is named at surface.
        val none = BoreScene.of(9036.0, BoreScene.Mark("Previous casing shoe", 0.0), null, listOf(tail), emptyList(), "ft")!!
        assertNull(none.shoe)
        assertFalse(none.shoeInView)
    }

    @Test
    fun aDrawingAskedToStartAtTheShoeShowsAShortColumnAtItsTrueSize() {
        val influx = fluid("Max influx", FluidKind.INFLUX, 9036.0 - 92.8, 9036.0, length = 92.8)
        val shoe = BoreScene.Mark("Casing shoe", 5778.0)
        val close = BoreScene.of(9036.0, shoe, null, listOf(influx), emptyList(), "ft")!!
        val whole = BoreScene.of(9036.0, shoe, null, listOf(influx), emptyList(), "ft", fromShoe = true)!!
        // Closed in on the influx it fills most of the drawing; from the shoe it is the few percent of open hole it is.
        assertFalse(close.shoeInView)
        assertTrue(close.at(9036.0) - close.at(9036.0 - 92.8) > 0.6f)
        assertTrue(whole.shoeInView)
        assertEquals(92.8 / (9036.0 - 5778.0), (whole.at(9036.0) - whole.at(9036.0 - 92.8)).toDouble() / (whole.at(9036.0) - whole.at(5778.0)), 1e-4)
        assertEquals(listOf("Casing shoe", "Max influx height"), whole.callouts.map { it.label })
        // The bottom of the hole keeps clear of the drawing's lower edge.
        assertTrue(whole.at(9036.0) < 0.97f)
        // A shoe already in view, or none, changes nothing.
        assertEquals(job, BoreScene.of(job.bottom, job.shoe, job.string, job.fluids, job.marks, "ft", fromShoe = true))
        assertEquals(close.copy(shoe = null), BoreScene.of(9036.0, null, null, listOf(influx), emptyList(), "ft", fromShoe = true))
    }

    @Test
    fun whatIsNamedCarriesTheSheetsOwnNumbersTopDown() {
        assertEquals(
            listOf("Previous casing shoe" to 5500.0, "Top of lead slurry" to 6000.0, "Top of tail slurry" to 8000.0, "Float collar" to 8920.0),
            job.callouts.map { it.label to it.value },
        )
        assertEquals(job.callouts.map { it.value }, job.callouts.map { it.at })
    }

    @Test
    fun aFluidGivenByItsHeightIsNamedByThatHeight() {
        val kick = BoreScene.of(
            6892.0, null, BoreScene.Pipe("Drill string", 0.0, 6892.0),
            listOf(fluid("Influx", FluidKind.INFLUX, 6892.0 - 318.4, 6892.0, length = 318.4), fluid("LCM pill", FluidKind.PILL, 6000.0, 6300.0)), emptyList(), "ft",
        )!!
        // The height is the sheet's number; the depth of the top is only where it is drawn. An acronym keeps its capitals.
        assertEquals(listOf("Top of LCM pill" to 6000.0, "Influx height" to 318.4), kick.callouts.map { it.label to it.value })
        assertEquals(6892.0 - 318.4, kick.callouts.last().at, 1e-9)
    }

    @Test
    fun depthsThatDoNotDescribeAColumnAreLeftOut() {
        val good = fluid("Tail slurry", FluidKind.TAIL, 8000.0, 9000.0)
        fun scene(vararg fluids: BoreScene.Fluid, marks: List<BoreScene.Mark> = emptyList(), bottom: Double? = 9010.0) =
            BoreScene.of(bottom, null, null, fluids.toList(), marks, "ft")
        assertNull(scene(good, bottom = null))
        assertNull(scene(good, bottom = 0.0))
        assertNull(scene(good, bottom = Double.NaN))
        assertNull(scene())                                                    // nothing standing in the hole
        assertNull(scene(fluid("Lead slurry", FluidKind.LEAD, 9000.0, 9000.0)))        // no height
        assertNull(scene(fluid("Lead slurry", FluidKind.LEAD, 9000.0, 8000.0)))        // top below its base
        assertNull(scene(fluid("Lead slurry", FluidKind.LEAD, -5.0, 8000.0)))
        assertNull(scene(fluid("Lead slurry", FluidKind.LEAD, 8000.0, 9500.0)))        // base below the hole
        // One bad fluid or mark does not take the others with it.
        val mixed = scene(fluid("Lead slurry", FluidKind.LEAD, 9000.0, 8000.0), good, marks = listOf(BoreScene.Mark("Float collar", 9900.0), BoreScene.Mark("Liner top", 7000.0)))!!
        assertEquals(listOf("Tail slurry"), mixed.fluids.map { it.label })
        assertEquals(listOf("Liner top"), mixed.marks.map { it.label })
        // A string that is not a length of pipe is not drawn; the fluids still are.
        assertNull(BoreScene.of(9010.0, null, BoreScene.Pipe("Liner", 9000.0, 7000.0), listOf(good), emptyList(), "ft")!!.string)
        // A column from surface cannot be drawn above surface.
        assertEquals(0.0, scene(fluid("Cement", FluidKind.CEMENT, 0.0, 9000.0))!!.from, 0.0)
    }

    @Test
    fun aBoreItemReadsItsDepthsFromItsCells() {
        val spec = SheetSpecs.parse(
            """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Cementing", "sections": [{"items": [
                {"type": "bore", "bottom": "B1", "shoe": {"label": "Previous casing shoe", "depth": "B2"},
                 "string": {"label": "Liner", "bottom": "B3", "top": "B4"},
                 "fluids": [{"label": "Tail slurry", "kind": "tail", "bottom": "B3", "top": "B5"},
                            {"label": "Influx", "kind": "influx", "where": "hole", "bottom": "B1", "length": "B6", "callout": false}],
                 "marks": [{"label": "Landing collar", "depth": "B7"}]}]}]}""",
        )
        val bore = spec.sections.single().items.single() as Bore
        fun cell(a: String) = CellRef("S", a)
        assertEquals(listOf("B1", "B2", "B3", "B4", "B5", "B6", "B7").map(::cell).toSet(), spec.cells().toSet())
        val values = mapOf<CellRef, CellValue>(
            cell("B1") to CellValue.Num(9010.0), cell("B2") to CellValue.Num(7200.0), cell("B3") to CellValue.Num(9000.0),
            cell("B4") to CellValue.Num(7000.0), cell("B5") to CellValue.Num(7500.0), cell("B6") to CellValue.Num(10.0), cell("B7") to CellValue.Num(8900.0),
        )
        val scene = bore.scene(spec, values)!!
        assertEquals(BoreScene.Pipe("Liner", 7000.0, 9000.0), scene.string)
        assertEquals(listOf(7500.0 to 9000.0, 9000.0 to 9010.0), scene.fluids.map { it.top to it.bottom })
        assertEquals(listOf(null, 10.0), scene.fluids.map { it.length })
        assertEquals(FluidWhere.HOLE, scene.fluids.last().where)
        // A cell in error drops what it describes, and no bottom means no drawing.
        assertEquals(listOf("Influx"), bore.scene(spec, values + (cell("B5") to CellValue.Err("#DIV/0!")))!!.fluids.map { it.label })
        assertNull(bore.scene(spec, values + (cell("B4") to CellValue.Blank))!!.string)
        assertNull(bore.scene(spec, values - cell("B1")))
        assertNull(bore.scene(spec, emptyMap()))
    }

    @Test
    fun aFluidNeedsATopOrALengthNotBoth() {
        assertFailsWith<Exception> {
            SheetSpecs.parse(
                """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Cementing", "sections": [{"items": [
                    {"type": "bore", "bottom": "B1", "fluids": [{"label": "Tail", "kind": "tail", "bottom": "B3", "top": "B5", "length": "B6"}]}]}]}""",
            )
        }
    }
}
