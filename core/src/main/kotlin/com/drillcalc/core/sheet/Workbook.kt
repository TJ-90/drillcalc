package com.drillcalc.core.sheet

/** What a cell holds or evaluates to. */
sealed interface CellValue {
    data class Num(val v: Double) : CellValue
    data class Text(val s: String) : CellValue
    data class Bool(val b: Boolean) : CellValue

    /** An Excel error: "#DIV/0!", "#N/A", "#VALUE!", "#REF!", "#NAME?", "#NUM!". */
    data class Err(val code: String) : CellValue
    data object Blank : CellValue
}

/** A cell address: sheet name as in the workbook ("Kick Tolerance") and an A1 address ("B7"). */
data class CellRef(val sheet: String, val addr: String)

/**
 * The workbook bundled with the app (ALL_IN_1_KILL_SHEET.xlsx exported by tools/workbook/export.py):
 * every sheet's constants and formulas. Immutable. Sheets load lazily, so opening one calculator
 * does not parse the whole workbook.
 */
class Workbook private constructor() {

    val sheetNames: List<String> get() = TODO("engine")

    /** The constant stored in a cell, or null when the cell holds a formula. Empty cells are [CellValue.Blank]. */
    fun constant(ref: CellRef): CellValue? = TODO("engine")

    /** The formula text (without the leading "=") or null. */
    fun formula(ref: CellRef): String? = TODO("engine")

    /** Addresses of every formula cell on a sheet. */
    fun formulaCells(sheet: String): Set<String> = TODO("engine")

    /**
     * A calculation over the workbook with some constant cells replaced by [inputs].
     * Results are memoised inside the returned [Calc]; create a new one when inputs change.
     */
    fun calc(inputs: Map<CellRef, CellValue> = emptyMap()): Calc = TODO("engine")

    companion object {
        fun bundled(): Workbook = TODO("engine")
    }
}

/** One evaluation of the workbook. Safe to query from one thread at a time. */
class Calc internal constructor() {
    fun value(ref: CellRef): CellValue = TODO("engine")
    fun value(sheet: String, addr: String): CellValue = value(CellRef(sheet, addr))
}
