package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlugSceneTest {

    /** The workbook's own example: a 65 bbl plug in 22 in open hole, shoe far above at 3,787 ft. */
    private val openHole = PlugScene.of(shoe = 3787.0, bottom = 5640.0, top = 5501.75, topPipeIn = 5498.63)!!

    @Test
    fun thePlugFillsTheDrawingAndAFarShoeStaysOutOfIt() {
        assertEquals(PlugScene.Position.OPEN_HOLE, openHole.position)
        assertFalse(openHole.shoeInView)
        assertTrue(openHole.shoe < openHole.from)
        // Depth grows down the drawing, and the plug takes most of its height.
        val (pipeIn, settled, base) = listOf(openHole.topPipeIn, openHole.top, openHole.bottom).map { openHole.at(it) }
        assertTrue(0f < pipeIn && pipeIn < settled && settled < base && base < 1f)
        assertTrue(base - pipeIn > 0.4f)
        assertEquals(0f, openHole.at(0.0))
        assertEquals(1f, openHole.at(99999.0))
    }

    @Test
    fun aShoeNearThePlugIsDrawn() {
        val across = PlugScene.of(shoe = 5560.0, bottom = 5640.0, top = 5500.0, topPipeIn = 5495.0)!!
        assertEquals(PlugScene.Position.ACROSS_SHOE, across.position)
        assertTrue(across.shoeInView)
        val justAbove = PlugScene.of(shoe = 5300.0, bottom = 5640.0, top = 5500.0, topPipeIn = 5495.0)!!
        assertEquals(PlugScene.Position.OPEN_HOLE, justAbove.position)
        assertTrue(justAbove.shoeInView)
        val cased = PlugScene.of(shoe = 5700.0, bottom = 5640.0, top = 5500.0, topPipeIn = 5495.0)!!
        assertEquals(PlugScene.Position.CASED_HOLE, cased.position)
        assertTrue(cased.shoeInView)
        val deepShoe = PlugScene.of(shoe = 9000.0, bottom = 5640.0, top = 5500.0, topPipeIn = 5495.0)!!
        assertEquals(PlugScene.Position.CASED_HOLE, deepShoe.position)
        assertFalse(deepShoe.shoeInView)
    }

    @Test
    fun theCementRisesWithThePipeInThenSettlesAsThePipeLeaves() {
        val s = openHole
        assertEquals(PlugScene.Frame(cementTop = s.bottom, pipeEnd = s.bottom, settled = false), s.frame(0f))
        assertEquals(s.bottom, s.frame(0.5f).pipeEnd, 0.0)
        assertEquals((s.bottom + s.topPipeIn) / 2, s.frame(0.5f).cementTop, 1e-9)
        assertEquals(PlugScene.Frame(cementTop = s.topPipeIn, pipeEnd = s.bottom, settled = false), s.frame(1f))
        // The cement never stands above its balanced height or below its settled top, and falls as the pipe rises.
        val frames = (10..20).map { s.frame(it / 10f) }
        assertTrue(frames.zipWithNext().all { (a, b) -> b.pipeEnd < a.pipeEnd && b.cementTop >= a.cementTop })
        assertTrue(frames.all { it.cementTop in s.topPipeIn..s.top })
        // Settled exactly when the end of the pipe clears the cement, and the pipe ends above the drawing.
        val clearing = frames.first { it.pipeEnd <= s.top }
        assertEquals(s.top, clearing.cementTop, 1e-9)
        assertEquals(s.top, s.frame(2f).cementTop, 1e-9)
        assertTrue(s.frame(2f).pipeEnd < s.from)
        assertEquals(s.frame(2f), s.frame(7f))
    }

    @Test
    fun thePlugIsSettledOnlyOnceThePipeHasClearedIt() {
        // While cement is pumped and while the pipe is still in it, the plug is not settled: the drawing must not
        // say "pipe pulled" during the first half of the job.
        for (s in listOf(openHole, PlugScene.of(0.0, 100.0, 40.0, 30.0)!!, PlugScene.of(9000.0, 5640.0, 5500.0, 5500.0)!!)) {
            val frames = (0..200).map { s.frame(it / 100f) }
            assertTrue(frames.take(101).none { it.settled })
            assertEquals(frames.map { it.pipeEnd <= s.top }, frames.map { it.settled })
            // It settles once and stays settled, exactly at the plug's top.
            assertEquals(1, frames.zipWithNext().count { (a, b) -> a.settled != b.settled })
            assertTrue(frames.last().settled)
            assertTrue(frames.filter { it.settled }.all { it.cementTop == s.top })
            assertTrue(frames.all { it.cementTop >= s.topPipeIn })
        }
    }

    @Test
    fun depthsThatAreNotAPlugGiveNoScene() {
        assertNull(PlugScene.of(null, 5640.0, 5500.0, 5495.0))
        assertNull(PlugScene.of(3787.0, 5640.0, null, 5495.0))
        assertNull(PlugScene.of(3787.0, 5640.0, 5640.0, 5495.0))                // no height
        assertNull(PlugScene.of(3787.0, 5640.0, 5700.0, 5495.0))                // top below the base
        assertNull(PlugScene.of(3787.0, 5640.0, 5500.0, 5510.0))                // lower with the pipe in
        assertNull(PlugScene.of(3787.0, 5640.0, 5500.0, Double.NaN))
        assertNull(PlugScene.of(-1.0, 5640.0, 5500.0, 5495.0))
        // Pipe that displaces nothing leaves the cement where it was.
        assertNotNull(PlugScene.of(3787.0, 5640.0, 5500.0, 5500.0))
        // A shallow plug cannot be drawn above surface.
        assertEquals(0.0, PlugScene.of(0.0, 100.0, 40.0, 30.0)!!.from, 0.0)
    }

    @Test
    fun aPlugItemReadsItsDepthsFromItsCells() {
        val spec = SheetSpecs.parse(
            """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Cementing",
                "sections": [{"items": [{"type": "plug", "shoe": "B7", "bottom": "B20", "top": "B45", "topPipeIn": "B55"}]}]}""",
        )
        val plug = spec.sections.single().items.single() as Plug
        fun cell(a: String) = CellRef("S", a)
        assertEquals(listOf("B7", "B20", "B45", "B55").map(::cell), spec.cells())
        val values = mapOf<CellRef, CellValue>(
            cell("B7") to CellValue.Num(3787.0), cell("B20") to CellValue.Num(5640.0),
            cell("B45") to CellValue.Num(5501.75), cell("B55") to CellValue.Num(5498.63),
        )
        assertEquals(openHole, plug.scene(spec, values))
        assertNull(plug.scene(spec, values + (cell("B45") to CellValue.Err("#DIV/0!"))))
        assertNull(plug.scene(spec, emptyMap()))
    }
}
