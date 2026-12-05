package com.drillcalc.core.sheet

import com.drillcalc.core.ControlFlowException
import com.drillcalc.core.sheet.CellValue.Blank
import com.drillcalc.core.sheet.CellValue.Bool
import com.drillcalc.core.sheet.CellValue.Err
import com.drillcalc.core.sheet.CellValue.Num
import com.drillcalc.core.sheet.CellValue.Text
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/** What an expression evaluates to before it lands in a cell. */
internal sealed interface Ev

internal class Scalar(val v: CellValue) : Ev, Node

/** A row-major 2-D array of values (array constants and array results). */
internal class Arr(override val rows: Int, override val cols: Int, val cells: Array<CellValue>) : Ev, Node, Grid {
    override fun get(r: Int, c: Int): CellValue = cells[r * cols + c]

    /** Element for a broadcast to a larger array: a single row or column repeats, beyond the edge is #N/A. */
    fun broadcast(r: Int, c: Int): CellValue {
        val rr = if (rows == 1) 0 else r
        val cc = if (cols == 1) 0 else c
        return if (rr < rows && cc < cols) cells[rr * cols + cc] else NA
    }
}

/** A reference to a rectangle of cells (1-based, inclusive). */
internal class Area(val sheet: Int, val r1: Int, val c1: Int, val r2: Int, val c2: Int) : Ev, Node {
    val rows get() = r2 - r1 + 1
    val cols get() = c2 - c1 + 1
    val isCell get() = r1 == r2 && c1 == c2
}

internal class Lambda(val params: List<String>, val body: Node, val closure: Ctx) : Ev

/** Anything with rows and columns of values: an array, or a reference read through a [Calc]. */
internal interface Grid {
    val rows: Int
    val cols: Int
    operator fun get(r: Int, c: Int): CellValue
}

internal val BLANK = Scalar(Blank)
internal val NA = Err("#N/A")
internal val VALUE = Err("#VALUE!")
internal val DIV0 = Err("#DIV/0!")
internal val NUM = Err("#NUM!")
internal val REF = Err("#REF!")
internal val NAME = Err("#NAME?")
internal val CALC = Err("#CALC!")

/** An Excel error raised from deep inside a function; caught where the function's result is formed. */
internal class XlError(val err: Err) : ControlFlowException()

internal inline fun guard(f: () -> CellValue): CellValue = try { f() } catch (e: XlError) { e.err }

internal fun num(d: Double): CellValue = if (d.isFinite()) Num(if (d == 0.0) 0.0 else d) else NUM

internal class Env(val name: String, val value: Ev, val parent: Env?)

/**
 * Where an expression is evaluated: the formula's cell, whether it is in array context (a CSE / dynamic
 * array formula, or an argument Excel evaluates as an array such as SUMPRODUCT's), and LET / LAMBDA bindings.
 */
internal class Ctx(val calc: Calc, val sheet: Int, val row: Int, val col: Int, val array: Boolean, val env: Env?) {
    fun arrayMode(): Ctx = if (array) this else Ctx(calc, sheet, row, col, true, env)
    fun bind(name: String, v: Ev): Ctx = Ctx(calc, sheet, row, col, array, Env(name, v, env))

    fun eval(n: Node): Ev = when (n) {
        is Scalar -> n
        is Arr -> n
        is Area -> n
        Node.Missing -> BLANK
        is Node.Name -> name(n.name)
        is Node.Unary -> unary(n)
        is Node.Binary -> binary(n)
        is Node.Call -> call(n)
    }

    /** [eval], then references become values: a cell's value, or in a scalar context the implicitly intersected cell. */
    fun value(n: Node): Ev = value(eval(n))

    fun value(ev: Ev): Ev = when (ev) {
        is Scalar -> ev
        is Arr -> if (array) ev else Scalar(ev.cells[0])
        is Area -> when {
            ev.isCell -> Scalar(calc.cell(ev.sheet, ev.r1, ev.c1))
            array -> materialize(ev)
            else -> Scalar(intersect(ev))
        }
        is Lambda -> Scalar(CALC)
    }

    /** One value: the top-left of an array result. */
    fun scalar(n: Node): CellValue = when (val v = value(n)) {
        is Scalar -> v.v
        is Arr -> v.cells[0]
        else -> VALUE
    }

    fun grid(ev: Ev): Grid = when (ev) {
        is Arr -> ev
        is Area -> AreaGrid(ev)
        is Scalar -> Arr(1, 1, arrayOf(ev.v))
        is Lambda -> throw XlError(VALUE)
    }

    /** What the formula leaves in its cell. */
    fun result(ev: Ev): CellValue {
        val v = when (ev) {
            is Scalar -> ev.v
            is Arr -> ev.cells[0]
            is Area -> if (array || ev.isCell) calc.cell(ev.sheet, ev.r1, ev.c1) else intersect(ev)
            is Lambda -> CALC
        }
        return when {
            v === Blank -> Num(0.0)
            v is Num -> num(v.v)
            else -> v
        }
    }

    private inner class AreaGrid(val a: Area) : Grid {
        override val rows get() = a.rows
        override val cols get() = a.cols
        override fun get(r: Int, c: Int) = calc.cell(a.sheet, a.r1 + r, a.c1 + c)
    }

    private fun materialize(a: Area): Arr =
        Arr(a.rows, a.cols, Array(a.rows * a.cols) { k -> calc.cell(a.sheet, a.r1 + k / a.cols, a.c1 + k % a.cols) })

    /** Excel's implicit intersection: a range used where one value is expected takes the cell in the formula's row or column. */
    private fun intersect(a: Area): CellValue = when {
        a.c1 == a.c2 && row in a.r1..a.r2 -> calc.cell(a.sheet, row, a.c1)
        a.r1 == a.r2 && col in a.c1..a.c2 -> calc.cell(a.sheet, a.r1, col)
        row in a.r1..a.r2 && col in a.c1..a.c2 -> calc.cell(a.sheet, row, col)
        else -> VALUE
    }

    private fun name(n: String): Ev {
        var e = env
        while (e != null) {
            if (e.name == n) return e.value
            e = e.parent
        }
        return calc.workbook.definedName(n)?.let(::eval) ?: Scalar(NAME)
    }

    private fun unary(n: Node.Unary): Ev {
        val x = value(n.x)
        return when (n.op) {
            '-' -> lift(listOf(x)) { (v) -> num(-toNum(v)) }
            '%' -> lift(listOf(x)) { (v) -> num(toNum(v) / 100) }
            else -> x
        }
    }

    private fun binary(n: Node.Binary): Ev = lift(listOf(value(n.a), value(n.b))) { (x, y) -> operate(n.op, x, y) }

    private fun call(n: Node.Call): Ev {
        val f = FUNCTIONS[n.fn] ?: return Scalar(NAME)
        return try {
            f(this, n.args)
        } catch (e: XlError) {
            Scalar(e.err)
        }
    }
}

/** Applies [f] to scalars, or element by element when any argument is an array (broadcasting like Excel). */
internal fun lift(xs: List<Ev>, f: (List<CellValue>) -> CellValue): Ev {
    if (xs.all { it is Scalar }) return Scalar(guard { f(xs.map { (it as Scalar).v }) })
    var rows = 1
    var cols = 1
    for (x in xs) if (x is Arr) { rows = max(rows, x.rows); cols = max(cols, x.cols) }
    val cells = Array(rows * cols) { k ->
        val r = k / cols
        val c = k % cols
        guard {
            f(xs.map { x ->
                when (x) {
                    is Scalar -> x.v
                    is Arr -> x.broadcast(r, c)
                    else -> VALUE
                }
            })
        }
    }
    return Arr(rows, cols, cells)
}

// ---- coercion (throwing XlError on failure, so functions read straight-line) ----

internal fun toNum(v: CellValue): Double = when (v) {
    is Num -> v.v
    Blank -> 0.0
    is Bool -> if (v.b) 1.0 else 0.0
    is Text -> parseNumber(v.s) ?: throw XlError(VALUE)
    is Err -> throw XlError(v)
}

internal fun toText(v: CellValue): String = when (v) {
    is Text -> v.s
    is Num -> generalText(v.v)
    is Bool -> if (v.b) "TRUE" else "FALSE"
    Blank -> ""
    is Err -> throw XlError(v)
}

internal fun toBool(v: CellValue): Boolean = when (v) {
    is Bool -> v.b
    is Num -> v.v != 0.0
    Blank -> false
    is Text -> when {
        v.s.equals("TRUE", ignoreCase = true) -> true
        v.s.equals("FALSE", ignoreCase = true) -> false
        else -> throw XlError(VALUE)
    }
    is Err -> throw XlError(v)
}

/** Whole-number argument (Excel truncates toward zero). */
internal fun toInt(v: CellValue): Int = toNum(v).let { if (it >= Int.MAX_VALUE) Int.MAX_VALUE else if (it <= Int.MIN_VALUE) Int.MIN_VALUE else it.toInt() }

// ---- numbers compared and added the way Excel does: equal within the last few bits ----

/** Two doubles that differ only in the last few bits are equal, as in Excel (0.1+0.2=0.3 is TRUE). */
internal fun approxEqual(a: Double, b: Double): Boolean {
    if (a == b) return true
    if (a == 0.0 || b == 0.0) return false
    val d = abs(a - b)
    return d < abs(a) * EPS && d < abs(b) * EPS
}

private val EPS = 1.0 / (1L shl 48)

/** Excel returns exactly 0 when adding numbers of opposite sign that cancel to within 15 digits. */
private fun approxAdd(a: Double, b: Double): Double =
    if (((a < 0 && b > 0) || (a > 0 && b < 0)) && approxEqual(a, -b)) 0.0 else a + b

/**
 * Excel's ordering across types: numbers < text < logicals; text compares case-insensitively.
 * A blank compares as 0, "" or FALSE, whichever matches the other side.
 */
internal fun compare(a: CellValue, b: CellValue): Int {
    val x = if (a === Blank) blankLike(b) else a
    val y = if (b === Blank) blankLike(a) else b
    val tx = typeRank(x)
    val ty = typeRank(y)
    if (tx != ty) return tx.compareTo(ty)
    return when (x) {
        is Num -> { val p = x.v; val q = (y as Num).v; if (approxEqual(p, q)) 0 else p.compareTo(q) }
        is Text -> x.s.compareTo((y as Text).s, ignoreCase = true).coerceIn(-1, 1)
        is Bool -> x.b.compareTo((y as Bool).b)
        else -> 0
    }
}

private fun blankLike(other: CellValue): CellValue = when (other) {
    is Text -> Text("")
    is Bool -> Bool(false)
    else -> Num(0.0)
}

private fun typeRank(v: CellValue) = when (v) {
    is Num, Blank -> 0
    is Text -> 1
    is Bool -> 2
    is Err -> 3
}

internal fun operate(op: Op, x: CellValue, y: CellValue): CellValue {
    if (x is Err) return x
    if (y is Err) return y
    return when (op) {
        Op.ADD -> num(approxAdd(toNum(x), toNum(y)))
        Op.SUB -> num(approxAdd(toNum(x), -toNum(y)))
        Op.MUL -> num(toNum(x) * toNum(y))
        Op.DIV -> { val n = toNum(x); val d = toNum(y); if (d == 0.0) DIV0 else num(n / d) }
        Op.POW -> power(toNum(x), toNum(y))
        Op.CAT -> Text(toText(x) + toText(y))
        Op.EQ -> Bool(compare(x, y) == 0)
        Op.NE -> Bool(compare(x, y) != 0)
        Op.LT -> Bool(compare(x, y) < 0)
        Op.GT -> Bool(compare(x, y) > 0)
        Op.LE -> Bool(compare(x, y) <= 0)
        Op.GE -> Bool(compare(x, y) >= 0)
    }
}

private fun power(b: Double, e: Double): CellValue = when {
    b == 0.0 && e == 0.0 -> NUM
    b == 0.0 && e < 0 -> DIV0
    else -> num(b.pow(e))
}
