package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef

private val RANGE = Regex("""^\$?([A-Z]+)\$?(\d+):\$?([A-Z]+)\$?(\d+)$""")
private val LINK = Regex("""^'?([^'!]+)'?!\$?([A-Z]+)\$?(\d+)$""")

/** The cell an address in this spec names: "C5" is on the spec's sheet, "Other Sheet!B7" on another. */
fun SheetSpec.ref(cell: String): CellRef =
    if ('!' in cell) CellRef(sheetName(cell.substringBeforeLast('!')), cell.substringAfterLast('!')) else CellRef(sheet, cell)

/** A sheet name as the workbook has it: Excel quotes names with spaces ('INPUT DATA'!A1) and the quotes are not part of it. */
private fun sheetName(written: String): String = written.removeSurrounding("'")

/** The cells of a one-column or one-row range such as "B15:B45". */
fun SheetSpec.range(range: String): List<CellRef> {
    val onSheet = if ('!' in range) sheetName(range.substringBeforeLast('!')) else sheet
    val m = RANGE.matchEntire(range.substringAfterLast('!')) ?: return emptyList()
    val (c1, r1, c2, r2) = m.destructured
    return if (c1 == c2) (r1.toInt()..r2.toInt()).map { CellRef(onSheet, "$c1$it") }
    else (columnNumber(c1)..columnNumber(c2)).map { CellRef(onSheet, "${columnLetters(it)}$r1") }
}

private fun columnNumber(letters: String): Int = letters.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) }

private fun columnLetters(number: Int): String {
    var n = number
    val sb = StringBuilder()
    while (n > 0) {
        sb.append('A' + (n - 1) % 26)
        n = (n - 1) / 26
    }
    return sb.reverse().toString()
}

/** Every cell a spec shows, so they can be evaluated in one pass. */
fun SheetSpec.cells(): List<CellRef> = buildList {
    hero?.let { h ->
        add(ref(h.cell))
        h.tone?.cell?.let { add(ref(it)) }
    }
    for (section in sections) section.whenIs?.let { add(ref(it.cell)) }
    for (section in sections) for (item in section.items) when (item) {
        is Input -> add(ref(item.cell))
        is Output -> {
            add(ref(item.cell))
            item.tone?.cell?.let { add(ref(it)) }
        }
        is Link -> add(ref(item.cell))
        is Check -> add(ref(item.cell))
        is Pick -> {
            add(ref(item.cell))
            addAll(range(item.value))
            item.by.forEach { addAll(range(it.range)) }
        }
        is Table -> for (row in item.firstRow..item.lastRow) for (col in item.columns) add(CellRef(sheet, "${col.col}$row"))
        is Chart -> {
            addAll(range(item.x))
            item.series.forEach { addAll(range(it.range)) }
        }
        is Plug -> listOf(item.shoe, item.bottom, item.top, item.topPipeIn).forEach { add(ref(it)) }
        is Bore -> item.cells().forEach { add(ref(it)) }
        is Note, is FigureRef -> Unit
    }
}.distinct()

/** The cell a link formula such as 'INPUT DATA'!$D$15 points at, or null when the formula is anything else. */
fun linkTarget(formula: String?): CellRef? =
    formula?.let { LINK.matchEntire(it.trim()) }?.let { m -> CellRef(m.groupValues[1], m.groupValues[2] + m.groupValues[3]) }
