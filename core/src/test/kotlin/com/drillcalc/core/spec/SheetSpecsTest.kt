package com.drillcalc.core.spec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetSpecsTest {

    /** Every bundled spec must load in the app exactly as tools/sheetspec/validate.py accepted it. */
    @Test
    fun everyBundledSpecParses() {
        val specs = SheetSpecs.all
        assertTrue("no specs bundled", specs.isNotEmpty())
        assertEquals("duplicate ids", specs.size, specs.map { it.id }.toSet().size)
        assertEquals("two specs for one sheet", specs.size, specs.map { it.sheet }.toSet().size)
        specs.forEach { assertTrue("${it.id}: unknown group ${it.group}", it.group in Groups.all) }
    }
}
