package com.drillcalc.core.spec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The figures exported from the workbook's own drawings. */
class FigureTest {

    private val flange = Figures.byName("flange-slide-rule")!!

    @Test
    fun theFlangeFigureCarriesEveryLetterTheSheetGivesAValueFor() {
        // The sheet lists a value for A to K, without I; each letter is on the figure once.
        assertEquals(listOf("A", "B", "C", "D", "E", "F", "G", "H", "J", "K"), flange.labels.sorted())
    }

    @Test
    fun everyDimensionOnTheSpecIsALetterOfTheFigure() {
        val spec = SheetSpecs.byId("flange-slide-rule")!!
        val named = spec.sections.flatMap { it.items }.filterIsInstance<Output>().mapNotNull { Regex("^Dimension ([A-Z])$").find(it.label)?.groupValues?.get(1) }.distinct()
        assertTrue(named.isNotEmpty())
        assertEquals(emptyList<String>(), named.filter { it !in flange.labels })
        assertEquals(flange.labels.sorted(), named.sorted())
    }

    @Test
    fun eachDimensionRowCarriesTheLetterTheSheetPutsBesideItsValue() {
        // The sheet repeats each letter beside the row that holds its value; a spec row must name the same letter.
        assertEquals(flange.labels.toSet(), flange.keys.keys)
        val spec = SheetSpecs.byId("flange-slide-rule")!!
        val rows = spec.sections.flatMap { it.items }.filterIsInstance<Output>().mapNotNull { out ->
            Regex("^Dimension ([A-Z])$").find(out.label)?.groupValues?.get(1)?.let { letter -> Triple(out.cell, letter, out.cell.dropWhile { it.isLetter() }.toInt()) }
        }
        assertTrue(rows.size >= flange.keys.size)
        rows.forEach { (cell, letter, row) -> assertEquals("$cell is labelled $letter", flange.keys[letter], row) }
    }

    @Test
    fun aReportCarriesTheFigureBeforeTheRowsItLetters() {
        val spec = SheetSpecs.byId("flange-slide-rule")!!
        val source = ReportSource(emptyMap(), emptyMap(), emptyMap(), { false }, showResult = { _, _, _ -> Reports.EMPTY }, showInput = { _, _ -> "" })
        val dimensions = Reports.build(spec, source, "T", "W", "now").sections.single { it.title == "Flange dimensions" }
        assertEquals(ReportBlock.Drawing(flange), dimensions.blocks.first())
        assertTrue(dimensions.blocks[1] is ReportBlock.Rows)
    }

    @Test
    fun everythingDrawnLiesInsideTheFigure() {
        assertTrue(flange.width > 100 && flange.height > 100)
        assertTrue(flange.lines.size > 40)
        flange.lines.forEach { l ->
            assertTrue("$l", listOf(l.x1, l.x2).all { it in 0.0..flange.width } && listOf(l.y1, l.y2).all { it in 0.0..flange.height })
            assertTrue("$l has no length", l.x1 != l.x2 || l.y1 != l.y2)
            assertTrue(l.color, Regex("^[0-9A-F]{6}$").matches(l.color))
        }
        flange.boxes.forEach { b ->
            assertTrue("$b", b.x >= 0 && b.y >= 0 && b.x + b.w <= flange.width && b.y + b.h <= flange.height && b.w > 0 && b.h > 0)
            assertTrue("$b draws nothing", b.fill != null || b.stroke != null || b.text != null)
        }
        // A dimension line carries an arrowhead at each end, and the figure has several.
        assertTrue(flange.lines.count { it.start && it.end } >= 5)
    }

    @Test
    fun aSpecsFigureItemResolvesAndAnUnknownNameGivesNone() {
        for (spec in SheetSpecs.all) for (item in spec.sections.flatMap { it.items }.filterIsInstance<FigureRef>()) {
            assertNotNull("${spec.id}: no figure named ${item.name}", item.figure())
        }
        assertNull(Figures.byName("no-such-figure"))
        assertEquals(flange, FigureRef("flange-slide-rule").figure())
    }
}
