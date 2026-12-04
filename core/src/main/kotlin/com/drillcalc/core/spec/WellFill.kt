package com.drillcalc.core.spec

import com.drillcalc.core.WellData
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells

/**
 * An input of a sheet that holds something other than the well's value for the same quantity. [name] is what to call it
 * where the differences are listed together: its label, led by its section's title when the sheet asks for the same
 * label twice (a hole TD in MD and again in TVD), whether or not the other one differs just now.
 */
data class WellDifference(val input: Input, val ref: CellRef, val well: Double, val name: String)

/**
 * Well data entered once. Many sheets ask again for the hole size, the casing shoe or the mud weight, as constants
 * of their own. An input that names its INPUT DATA cell ([Input.well]) can take the well's value in one tap. It is
 * never taken silently: a sheet filled in yesterday must read today as it was left.
 */
object WellFill {
    /** The shared well input [input] names, or null when it names none. */
    fun source(input: Input): CellRef? = input.well?.let { CellRef(WellDataCells.INPUT, it) }

    /** What the well holds for [input]: a number, or null when it names no well input or the well has none there. */
    fun wellValue(input: Input, data: WellData): Double? =
        source(input)?.takeIf { WellDataCells.isEditable(data, it) }?.let { (WellDataCells.get(data, it) as? CellValue.Num)?.v }

    /**
     * The inputs on screen whose value is not the well's, in the order the sheet shows them. [input] gives what an
     * input holds now (what was typed, else the workbook's value); [values] decide which cases are on screen.
     */
    fun differences(spec: SheetSpec, data: WellData, values: Map<CellRef, CellValue>, input: (CellRef) -> CellValue?): List<WellDifference> {
        val onScreen = spec.sections.filter { it.applies(spec, values) }
        val asked = onScreen.flatMap { it.items }.filterIsInstance<Input>().filter { it.well != null }.groupingBy { it.label }.eachCount()
        return onScreen.flatMap { section ->
            section.items.filterIsInstance<Input>().mapNotNull { item ->
                val well = wellValue(item, data) ?: return@mapNotNull null
                val ref = spec.ref(item.cell)
                val name = if (section.title != null && asked.getValue(item.label) > 1) "${section.title}: ${item.label}" else item.label
                WellDifference(item, ref, well, name).takeIf { (input(ref) as? CellValue.Num)?.v != well }
            }
        }
    }
}
