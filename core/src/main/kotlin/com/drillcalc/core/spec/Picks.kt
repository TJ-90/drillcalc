package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue

/**
 * The table behind a [Pick]: one row per entry of [values], and for each [by] column that row's cell. A row can be
 * chosen only when its value and every one of its [by] cells hold something; the others are ignored. Numbers and
 * numbers typed as text are the same entry (2000 and "2000"), as they are to the workbook's lookups.
 *
 * The pickers narrow in order. Picker k lists the distinct entries of by[k], in table order, among the rows that
 * match the choices made before it. A choice is a list with one entry per picker ([choicesOf]).
 */
class PickTable(val values: List<CellValue?>, val by: List<List<CellValue?>>) {
    private val size = (by.map { it.size } + values.size).min()

    private val listed: List<Int> = (0 until size).filter { r -> values[r].key() != null && by.all { it[r].key() != null } }

    /** The first row whose value is [current], or null when the cell holds something the table does not have. */
    fun rowOf(current: CellValue?): Int? {
        val key = current.key() ?: return null
        return (0 until size).firstOrNull { values[it].key() == key }
    }

    /** What each picker shows for [row]; all null for no row. */
    fun choicesOf(row: Int?): List<CellValue?> = by.map { column -> row?.let { column.getOrNull(it) } }

    /** What picker [level] offers, given the [choices] of the pickers before it. */
    fun options(level: Int, choices: List<CellValue?>): List<CellValue> {
        val seen = mutableSetOf<Any>()
        val out = mutableListOf<CellValue>()
        for (r in matching(choices, level)) {
            val v = by[level][r]!!
            if (seen.add(v.key()!!)) out += v
        }
        return out
    }

    /**
     * The row after [choice] is made at picker [level] with [choices] as they were. The pickers after it keep their
     * choice while it is still on offer, and otherwise take the first one that is. Null when [choice] is not on
     * offer at that level.
     */
    fun select(level: Int, choice: CellValue, choices: List<CellValue?>): Int? {
        if (options(level, choices).none { it.key() == choice.key() }) return null
        val next = choices.toMutableList()
        next[level] = choice
        for (k in level + 1 until by.size) {
            val offered = options(k, next)
            next[k] = offered.firstOrNull { it.key() == next[k].key() } ?: offered.firstOrNull() ?: return null
        }
        return matching(next, by.size).firstOrNull()
    }

    /** The entry to write into the cell for [row]. */
    fun valueAt(row: Int): CellValue = values[row] ?: CellValue.Blank

    private fun matching(choices: List<CellValue?>, levels: Int): List<Int> =
        listed.filter { r -> (0 until levels).all { k -> by[k][r].key() == choices.getOrNull(k).key() } }

    private fun CellValue?.key(): Any? = when (this) {
        is CellValue.Num -> v
        is CellValue.Text -> s.trim().let { t -> if (t.isEmpty()) null else t.toDoubleOrNull() ?: t }
        is CellValue.Bool -> b
        else -> null
    }
}

/** The table a pick draws on, read from the evaluated [values] of a sheet screen. */
fun SheetSpec.pickTable(pick: Pick, values: Map<CellRef, CellValue>): PickTable =
    PickTable(range(pick.value).map { values[it] }, pick.by.map { by -> range(by.range).map { values[it] } })
