package com.drillcalc.core.sheet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** What a cell holds or evaluates to. */
sealed interface CellValue {
    data class Num(val v: Double) : CellValue
    data class Text(val s: String) : CellValue
    data class Bool(val b: Boolean) : CellValue

    /**
     * An Excel error: "#DIV/0!", "#N/A", "#VALUE!", "#REF!", "#NAME?", "#NUM!", "#CALC!".
     * "#CIRC!" marks a circular reference (Excel shows 0 with a warning; the engine refuses to guess).
     */
    data class Err(val code: String) : CellValue
    data object Blank : CellValue
}

/** A cell address: sheet name as in the workbook ("Kick Tolerance") and an A1 address ("B7"). */
data class CellRef(val sheet: String, val addr: String)

/**
 * The workbook bundled with the app (ALL_IN_1_KILL_SHEET.xlsx exported by tools/workbook/export.py):
 * every sheet's constants and formulas. Immutable and safe to share between threads. Sheets load
 * lazily, so opening one calculator does not parse the whole workbook.
 */
class Workbook internal constructor(private val read: (String) -> String) {

    private val sheetList = Json.parseToJsonElement(read("index.json")).jsonObject

    val sheetNames: List<String> = sheetList.getValue("sheets").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }

    private val slugs = sheetList.getValue("sheets").jsonArray.map { it.jsonObject.getValue("slug").jsonPrimitive.content }
    private val byName = sheetNames.withIndex().associate { (i, n) -> n to i }
    private val byUpperName = sheetNames.withIndex().associate { (i, n) -> n.uppercase() to i }

    /** Defined names (upper-cased) and what they refer to. */
    private val names: Map<String, Node> = sheetList["names"]?.jsonObject.orEmpty().mapNotNull { (name, def) ->
        try {
            name.uppercase() to Parser(def.jsonPrimitive.content, -1, ::sheetIndex).parse()
        } catch (e: FormulaException) {
            null
        }
    }.toMap()

    private val sheets = arrayOfNulls<Sheet>(sheetNames.size)

    /** The constant stored in a cell, or null when the cell holds a formula. Empty cells are [CellValue.Blank]. */
    fun constant(ref: CellRef): CellValue? {
        val (s, k) = locate(ref)
        val sheet = sheet(s)
        return if (k in sheet.formulas) null else sheet.constants[k] ?: CellValue.Blank
    }

    /** The formula text (without the leading "=") or null. */
    fun formula(ref: CellRef): String? = locate(ref).let { (s, k) -> sheet(s).formulas[k]?.text }

    /** Addresses of every formula cell on a sheet. */
    fun formulaCells(sheet: String): Set<String> =
        sheet(requireSheet(sheet)).formulas.keys.mapTo(HashSet()) { colLetters(colOf(it)) + rowOf(it) }

    /**
     * A calculation over the workbook with some constant cells replaced by [inputs] (an input on a formula
     * cell replaces the formula). Results are memoised inside the returned [Calc]; create a new one when
     * inputs change. [clock] is what NOW() reads.
     */
    fun calc(inputs: Map<CellRef, CellValue> = emptyMap(), clock: Clock = Clock.systemDefaultZone()): Calc =
        Calc(this, inputs, clock)

    internal fun sheetIndex(name: String): Int? = byName[name] ?: byUpperName[name.uppercase()]

    internal fun definedName(name: String): Node? = names[name]

    internal fun sheet(i: Int): Sheet = sheets[i] ?: synchronized(sheets) { sheets[i] ?: load(i).also { sheets[i] = it } }

    internal fun locate(ref: CellRef): Pair<Int, Int> {
        val s = requireSheet(ref.sheet)
        val (row, col) = requireNotNull(parseCell(ref.addr)?.takeIf { it.first < MAX_ROW }) { "bad cell address ${ref.addr}" }
        return s to cellKey(row, col)
    }

    private fun requireSheet(name: String): Int = requireNotNull(sheetIndex(name)) { "no sheet named $name" }

    private fun load(i: Int): Sheet {
        val o = Json.parseToJsonElement(read(slugs[i] + ".json")).jsonObject
        val constants = HashMap<Int, CellValue>()
        for ((addr, v) in o.getValue("v").jsonObject) constants[key(addr)] = constant(v)
        val arrays = o["a"]?.jsonObject?.keys.orEmpty().mapTo(HashSet(), ::key)
        val formulas = HashMap<Int, Formula>()
        for ((addr, f) in o.getValue("f").jsonObject) {
            val text = f.jsonPrimitive.content
            val node = try {
                Parser(text, i, ::sheetIndex).parse()
            } catch (e: FormulaException) {
                Scalar(CellValue.Err("#NAME?"))
            }
            val k = key(addr)
            formulas[k] = Formula(text, node, k in arrays, references(node, mutableListOf()))
        }
        return Sheet(constants, formulas)
    }

    private fun key(addr: String): Int {
        val (row, col) = requireNotNull(parseCell(addr)?.takeIf { it.first < MAX_ROW }) { "bad cell address $addr" }
        return cellKey(row, col)
    }

    private fun constant(v: JsonElement): CellValue = when {
        v is JsonObject -> CellValue.Err(v.getValue("e").jsonPrimitive.content)
        v is JsonPrimitive && v.isString -> CellValue.Text(v.content)
        v is JsonPrimitive && (v.content == "true" || v.content == "false") -> CellValue.Bool(v.content == "true")
        else -> CellValue.Num(v.jsonPrimitive.content.toDouble())
    }

    /** The ranges a formula reads without evaluating anything (INDIRECT targets are found only at run time). */
    private fun references(n: Node, out: MutableList<Area>): List<Area> {
        when (n) {
            is Area -> out += n
            is Node.Name -> (names[n.name] as? Area)?.let { out += it }
            is Node.Unary -> references(n.x, out)
            is Node.Binary -> { references(n.a, out); references(n.b, out) }
            is Node.Call -> n.args.forEach { references(it, out) }
            else -> {}
        }
        return out
    }

    companion object {
        private val bundled by lazy {
            Workbook { name ->
                requireNotNull(Workbook::class.java.getResourceAsStream("/com/drillcalc/core/workbook/$name")) { "missing resource $name" }
                    .bufferedReader().use { it.readText() }
            }
        }

        fun bundled(): Workbook = bundled
    }
}

/** A formula cell: its text, parsed once, whether Excel stores it as an array (CSE / dynamic) formula, and what it reads. */
internal class Formula(val text: String, val node: Node, val array: Boolean, val references: List<Area>)

internal class Sheet(val constants: Map<Int, CellValue>, val formulas: Map<Int, Formula>) {
    val formulaKeys: IntArray = formulas.keys.toIntArray()
}

/** Rows at or past this hold no data in the bundled workbook; it keeps a cell key in an Int. */
internal const val MAX_ROW = 1 shl 17

internal fun cellKey(row: Int, col: Int): Int = (row shl 14) or (col - 1)
internal fun rowOf(key: Int): Int = key ushr 14
internal fun colOf(key: Int): Int = (key and 0x3FFF) + 1

private val CYCLE = CellValue.Err("#CIRC!")

/** One evaluation of the workbook. Safe to query from one thread at a time. */
class Calc internal constructor(internal val workbook: Workbook, inputs: Map<CellRef, CellValue>, private val clock: Clock) {
    private val overrides = arrayOfNulls<HashMap<Int, CellValue>>(workbook.sheetNames.size)
    private val memo = Array(workbook.sheetNames.size) { HashMap<Int, CellValue>() }
    private val active = HashSet<Long>()
    private var now: Double? = null

    init {
        for ((ref, v) in inputs) {
            val (s, k) = workbook.locate(ref)
            (overrides[s] ?: HashMap<Int, CellValue>().also { overrides[s] = it })[k] = v
        }
    }

    fun value(ref: CellRef): CellValue {
        val (s, k) = workbook.locate(ref)
        return cell(s, rowOf(k), colOf(k))
    }

    fun value(sheet: String, addr: String): CellValue = value(CellRef(sheet, addr))

    internal fun cell(s: Int, row: Int, col: Int): CellValue {
        if (row >= MAX_ROW) return CellValue.Blank
        val k = cellKey(row, col)
        overrides[s]?.get(k)?.let { return it }
        val sheet = workbook.sheet(s)
        sheet.constants[k]?.let { return it }
        if (k !in sheet.formulas) return CellValue.Blank
        memo[s][k]?.let { return it }
        if (pack(s, k) in active) return CYCLE
        evaluateWithPrecedents(s, k)
        return memo[s].getValue(k)
    }

    internal fun now(): Double = now ?: excelSerial(LocalDateTime.now(clock)).also { now = it }

    private fun excelSerial(t: LocalDateTime): Double =
        ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), t.toLocalDate()) + t.toLocalTime().toNanoOfDay() / 86_400e9

    private class Frame(val sheet: Int, val key: Int, val precedents: LongArray) {
        var next = 0
    }

    /**
     * Evaluates a formula cell after the formula cells it reads, deepest first, with an explicit stack: chains
     * hundreds of rows deep (Loss monitoring) then never recurse more than one formula at a time. A precedent
     * already on the stack is a cycle in the static graph; it is skipped here and caught by [active] if the
     * evaluation really reaches it.
     */
    private fun evaluateWithPrecedents(s: Int, k: Int) {
        val stack = ArrayList<Frame>()
        val queued = HashSet<Long>()
        stack += Frame(s, k, formulaPrecedents(s, k))
        queued += pack(s, k)
        while (stack.isNotEmpty()) {
            val f = stack.last()
            if (f.next < f.precedents.size) {
                val p = f.precedents[f.next++]
                val ps = (p ushr 32).toInt()
                val pk = p.toInt()
                if (p !in queued && needsEvaluation(ps, pk)) {
                    queued += p
                    stack += Frame(ps, pk, formulaPrecedents(ps, pk))
                }
            } else {
                stack.removeAt(stack.size - 1)
                if (needsEvaluation(f.sheet, f.key)) evaluate(f.sheet, f.key)
            }
        }
    }

    private fun needsEvaluation(s: Int, k: Int): Boolean =
        overrides[s]?.containsKey(k) != true && k !in memo[s] && pack(s, k) !in active

    private fun evaluate(s: Int, k: Int) {
        val f = workbook.sheet(s).formulas.getValue(k)
        val p = pack(s, k)
        active += p
        val ctx = Ctx(this, s, rowOf(k), colOf(k), f.array, null)
        memo[s][k] = try {
            ctx.result(ctx.eval(f.node))
        } finally {
            active -= p
        }
    }

    /** The formula cells inside the ranges a formula reads. */
    private fun formulaPrecedents(s: Int, k: Int): LongArray {
        val out = ArrayList<Long>()
        for (a in workbook.sheet(s).formulas.getValue(k).references) {
            val target = workbook.sheet(a.sheet)
            if (a.rows.toLong() * a.cols <= target.formulaKeys.size) {
                for (r in a.r1..minOf(a.r2, MAX_ROW - 1)) for (c in a.c1..a.c2) {
                    val key = cellKey(r, c)
                    if (key in target.formulas) out += pack(a.sheet, key)
                }
            } else {
                for (key in target.formulaKeys) {
                    if (rowOf(key) in a.r1..a.r2 && colOf(key) in a.c1..a.c2) out += pack(a.sheet, key)
                }
            }
        }
        return out.toLongArray()
    }

    private fun pack(s: Int, k: Int): Long = (s.toLong() shl 32) or (k.toLong() and 0xFFFFFFFFL)
}
