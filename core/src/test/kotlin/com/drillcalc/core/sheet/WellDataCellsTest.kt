package com.drillcalc.core.sheet

import com.drillcalc.core.DrillCalc
import com.drillcalc.core.TubularType
import com.drillcalc.core.WellData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

class WellDataCellsTest {

    private val wb = Workbook.bundled()

    private fun same(a: CellValue, b: CellValue): Boolean =
        if (a is CellValue.Num && b is CellValue.Num) abs(a.v - b.v) <= max(1e-9, abs(b.v) * 1e-9) else a == b

    /** A fresh install must feed the other sheets exactly what the workbook holds in its input cells. */
    @Test
    fun defaultsEqualTheWorkbookInputCells() {
        val plain = wb.calc()
        val wrong = WellDataCells.toCells(WellData()).filter { (ref, v) -> !same(v, plain.value(ref)) }
        assertTrue("shared cells that differ from the workbook: " + wrong.map { (r, v) -> "${r.sheet}!${r.addr} app=$v workbook=${plain.value(r)}" }, wrong.isEmpty())
    }

    @Test
    fun writingACellBackChangesNothing() {
        val d = WellData()
        for ((ref, v) in WellDataCells.toCells(d)) {
            assertEquals("${ref.sheet}!${ref.addr}", d, WellDataCells.set(d, ref, v))
        }
    }

    @Test
    fun editsReachTheModelAndOtherCellsAreNotShared() {
        val d = WellDataCells.set(WellData(), CellRef(WellDataCells.INPUT, "D3"), CellValue.Num(14.2))!!
        assertEquals(14.2, d.mudWeight, 0.0)
        val jarRow = WellData().string.indexOfFirst { it.type == TubularType.JAR }
        val longer = WellDataCells.set(d, CellRef(WellDataCells.INPUT, "D${44 + jarRow}"), CellValue.Num(31.0))!!
        assertEquals(31.0, longer.string[jarRow].length, 0.0)
        assertNull(WellDataCells.set(d, CellRef("Kick Tolerance", "C5"), CellValue.Num(1.0)))
    }

    /** Typing a kill rate that is not in the KRP chart must not be accepted and then ignored. */
    @Test
    fun selectionCellsAreNotEditableThroughLinks() {
        val killScr = CellRef(WellDataCells.INPUT, "D38")
        assertTrue(WellDataCells.isShared(killScr))
        val d = WellData()
        assertTrue(!WellDataCells.isEditable(d, killScr))
        assertTrue(WellDataCells.isEditable(d, CellRef(WellDataCells.INPUT, "D3")))
        assertTrue(!WellDataCells.isEditable(d, CellRef("Kick Tolerance", "C5")))
    }

    /** A string-table row with no component behind it has nowhere to store a typed value. */
    @Test
    fun stringRowsBeyondTheLastComponentAreNotEditable() {
        val short = WellData(string = WellData().string.take(5))
        assertTrue(WellDataCells.isEditable(short, CellRef(WellDataCells.INPUT, "B48")))
        assertTrue(!WellDataCells.isEditable(short, CellRef(WellDataCells.INPUT, "B49")))
        assertEquals(CellValue.Blank, WellDataCells.get(short, CellRef(WellDataCells.INPUT, "B49")))
    }

    /** Clearing and retyping one nozzle on Bits & LCM must not move or drop the others. */
    @Test
    fun nozzleCellsKeepTheirPositions() {
        fun cell(col: Char) = CellRef(WellDataCells.BITS, "${col}2")
        var d = WellData()                                            // nine 16s in A2:I2
        d = WellDataCells.set(d, cell('E'), CellValue.Blank)!!        // clear nozzle 5
        assertEquals(CellValue.Blank, WellDataCells.get(d, cell('E')))
        assertEquals(CellValue.Num(16.0), WellDataCells.get(d, cell('I')))
        d = WellDataCells.set(d, cell('E'), CellValue.Num(1.0))!!     // typing "14": first keystroke
        d = WellDataCells.set(d, cell('E'), CellValue.Num(14.0))!!
        assertEquals(listOf(16.0, 16.0, 16.0, 16.0, 14.0, 16.0, 16.0, 16.0, 16.0), d.nozzles.flatMap { g -> List(g.count) { g.size32 } })
        d = WellDataCells.set(d, cell('L'), CellValue.Num(1.0))!!     // typing "12" into the last, empty cell
        d = WellDataCells.set(d, cell('L'), CellValue.Num(12.0))!!
        assertEquals(10, d.nozzles.sumOf { it.count })
        assertEquals(CellValue.Blank, WellDataCells.get(d, cell('J')))
        assertEquals(CellValue.Num(12.0), WellDataCells.get(d, cell('L')))
    }

    /** The hand-built screens and the workbook formulas must agree on INPUT DATA when inputs change. */
    @Test
    fun handBuiltEngineAgreesWithTheWorkbookFormulas() {
        val d = WellData(mudWeight = 13.4, holeMd = 7450.0, holeTvd = 7300.0, drillingSpm = 132.0, pitGain = 14.0, yieldPoint = 16.0, lossRateBph = 20.0)
        val calc = wb.calc(WellDataCells.toCells(d))
        val r = DrillCalc.compute(d)
        fun cell(addr: String) = (calc.value(WellDataCells.INPUT, addr) as CellValue.Num).v
        val pairs = mapOf(
            "D2" to r.well.holeCapacity, "R4" to r.well.presentBhp, "F12" to r.wellControl.pitGainM3,
            "R18" to r.killRate.pumpInUseBblPerStroke!!, "R33" to r.circulation.lagStrokes!!, "S33" to r.circulation.cycleStrokes!!,
            "R36" to r.circulation.currentGpm!!, "U36" to r.circulation.spmForRequiredGpm!!, "R23" to r.mud.apl!!, "R24" to r.mud.ecd!!,
            "R25" to r.mud.returnsFraction!!, "R39" to r.string.airWeight, "R41" to r.string.buoyedWeight, "R46" to r.string.maxWob80,
            "V42" to r.jar.pumpOpenForce!!, "V48" to r.jar.upJarHookLoad!!, "V50" to r.jar.downJarHookLoad!!, "I50" to r.string.rows[6].avOpenHole!!,
        )
        for ((addr, hand) in pairs) assertEquals("INPUT DATA!$addr", cell(addr), hand, max(1e-9, abs(hand) * 1e-9))
    }
}
