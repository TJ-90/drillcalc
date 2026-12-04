package com.drillcalc.core.spec

import com.drillcalc.core.WellData
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.WellDataCells

/** An input of a sheet that holds something other than the well's value for the same quantity. */
data class WellDifference(val input: Input, val ref: CellRef, val well: Double, val section: String?) {
    /**
     * What to call the input where every difference is listed together: its label, with its section's title when
     * another difference has the same label (a hole TD asked for in MD and again in TVD).
     */
    fun nameAmong(all: List<WellDifference>): String =
        if (section != null && all.count { it.input.label == input.label } > 1) "$section: ${input.label}" else input.label
}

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
    fun differences(spec: SheetSpec, data: WellData, values: Map<CellRef, CellValue>, input: (CellRef) -> CellValue?): List<WellDifference> =
        spec.sections.filter { it.applies(spec, values) }.flatMap { section ->
            section.items.filterIsInstance<Input>().mapNotNull { item ->
                val well = wellValue(item, data) ?: return@mapNotNull null
                val ref = spec.ref(item.cell)
                WellDifference(item, ref, well, section.title).takeIf { (input(ref) as? CellValue.Num)?.v != well }
            }
        }
}
