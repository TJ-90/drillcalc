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
