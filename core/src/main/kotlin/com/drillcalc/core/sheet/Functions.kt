package com.drillcalc.core.sheet

import com.drillcalc.core.sheet.CellValue.Blank
import com.drillcalc.core.sheet.CellValue.Bool
import com.drillcalc.core.sheet.CellValue.Err
import com.drillcalc.core.sheet.CellValue.Num
import com.drillcalc.core.sheet.CellValue.Text
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

/** A worksheet function: gets its argument expressions unevaluated, so IF / IFERROR / CHOOSE evaluate lazily. */
internal typealias Fn = Ctx.(List<Node>) -> Ev

/** The functions the bundled workbook uses, by upper-case name. Anything else evaluates to #NAME?. */
internal val FUNCTIONS: Map<String, Fn> = HashMap<String, Fn>().apply {
    /** A function of single values; over arrays it applies element by element. */
    fun elementwise(name: String, f: (List<CellValue>) -> CellValue) {
        put(name) { args -> lift(args.map { value(it) }, f) }
    }

    fun math(name: String, f: (Double) -> CellValue) = elementwise(name) { a -> f(toNum(a[0])) }

    // ---- logic ----
    put("IF") { a ->
        val branch = { i: Int -> if (i < a.size) eval(a[i]) else Scalar(Bool(false)) }
        when (val c = value(a[0])) {
            is Scalar -> if (c.v is Err) c else if (toBool(c.v)) branch(1) else branch(2)
            else -> lift(listOf(c, value(branch(1)), value(branch(2)))) { (k, t, f) -> if (toBool(k)) t else f }
        }
    }
    put("IFERROR") { a ->
        when (val v = value(a[0])) {
            is Scalar -> if (v.v is Err) value(a[1]) else v
            else -> lift(listOf(v, value(a[1]))) { (x, alt) -> if (x is Err) alt else x }
        }
    }
    put("IFS") { a ->
        var i = 0
        while (i + 1 < a.size) {
            val c = scalar(a[i])
            if (c is Err) return@put Scalar(c)
            if (toBool(c)) return@put eval(a[i + 1])
            i += 2
        }
        Scalar(NA)
    }
    put("CHOOSE") { a ->
        val i = toInt(scalar(a[0]))
        if (i < 1 || i >= a.size) Scalar(VALUE) else eval(a[i])
    }
    put("AND") { a -> Scalar(logical(a, and = true)) }
    put("OR") { a -> Scalar(logical(a, and = false)) }
    elementwise("NOT") { a -> Bool(!toBool(a[0])) }

    // ---- information ----
    elementwise("ISNUMBER") { a -> Bool(a[0] is Num) }
    elementwise("N") { a ->
        when (val v = a[0]) {
            is Num, is Err -> v
            is Bool -> Num(if (v.b) 1.0 else 0.0)
            else -> Num(0.0)
        }
    }

    // ---- math ----
    put("PI") { Scalar(Num(PI)) }
    math("ABS") { num(kotlin.math.abs(it)) }
    math("INT") { num(floor(it)) }
    math("SQRT") { if (it < 0) NUM else num(sqrt(it)) }
    math("SIN") { num(kotlin.math.sin(it)) }
    math("COS") { num(kotlin.math.cos(it)) }
    math("TAN") { num(kotlin.math.tan(it)) }
    math("RADIANS") { num(it * PI / 180) }
    math("LOG10") { if (it <= 0) NUM else num(log10(it)) }
    elementwise("LOG") { a ->
        val x = toNum(a[0])
        val base = if (a.size > 1) toNum(a[1]) else 10.0
        when {
            x <= 0 || base <= 0 -> NUM
            base == 1.0 -> DIV0
            base == 10.0 -> num(log10(x))
            else -> num(ln(x) / ln(base))
        }
    }
    elementwise("ROUND") { a -> num(roundExcel(toNum(a[0]), toInt(a.getOrElse(1) { Blank }), RoundingMode.HALF_UP)) }
    elementwise("ROUNDUP") { a -> num(roundExcel(toNum(a[0]), toInt(a.getOrElse(1) { Blank }), RoundingMode.UP)) }
    elementwise("MOD") { a ->
        val n = toNum(a[0])
        val d = toNum(a[1])
        if (d == 0.0) DIV0 else num(n - d * floor(n / d))
    }

    // ---- aggregates: references and arrays contribute their numbers only; typed-in arguments are coerced ----
    put("SUM") { a -> Scalar(num(numbers(a).sum())) }
    put("PRODUCT") { a -> numbers(a).let { Scalar(if (it.isEmpty()) Num(0.0) else num(it.fold(1.0, Double::times))) } }
    put("MIN") { a -> Scalar(num(numbers(a).minOrNull() ?: 0.0)) }
    put("MAX") { a -> Scalar(num(numbers(a).maxOrNull() ?: 0.0)) }
    put("AVERAGE") { a -> numbers(a).let { Scalar(if (it.isEmpty()) DIV0 else num(it.sum() / it.size)) } }
    put("MEDIAN") { a ->
        val xs = numbers(a).sorted()
        val n = xs.size
        Scalar(if (n == 0) NUM else num(if (n % 2 == 1) xs[n / 2] else (xs[n / 2 - 1] + xs[n / 2]) / 2))
    }
    put("SMALL") { a ->
        val xs = numbers(a.subList(0, 1)).sorted()
        val k = ceil(toNum(scalar(a[1]))).toInt()
        Scalar(if (k < 1 || k > xs.size) NUM else Num(xs[k - 1]))
    }
    put("COUNT") { a ->
        var n = 0
        for (arg in a) {
            when (val ev = eval(arg)) {
                is Scalar -> when (val v = ev.v) {                  // typed-in values: numbers, logicals, numeric text
                    is Num, is Bool -> n++
                    is Text -> if (parseNumber(v.s) != null) n++
                    else -> {}
                }
                is Lambda -> {}
                else -> grid(ev).forEach { if (it is Num) n++ }
            }
        }
        Scalar(Num(n.toDouble()))
    }
    put("SUMIF") { a ->
        val range = eval(a[0])
        val test = criterion(scalar(a[1]))
        val g = grid(range)
        val sumGrid = if (a.size > 2) {
            when (val s = eval(a[2])) {
                is Area -> grid(Area(s.sheet, s.r1, s.c1, s.r1 + g.rows - 1, s.c1 + g.cols - 1))   // Excel sizes it like the range
                else -> grid(s)
            }
        } else g
        var sum = 0.0
        for (r in 0 until g.rows) for (c in 0 until g.cols) {
            if (!test(g[r, c])) continue
            when (val v = if (r < sumGrid.rows && c < sumGrid.cols) sumGrid[r, c] else Blank) {
                is Num -> sum += v.v
                is Err -> return@put Scalar(v)
                else -> {}
            }
        }
        Scalar(num(sum))
    }
    put("SUMPRODUCT") { a ->
        val arrays = a.map { arrayMode().grid(arrayMode().value(it)) }
        val rows = arrays[0].rows
        val cols = arrays[0].cols
        if (arrays.any { it.rows != rows || it.cols != cols }) return@put Scalar(VALUE)
        var sum = 0.0
        for (r in 0 until rows) for (c in 0 until cols) {
            var p = 1.0
            for (g in arrays) {
                when (val v = g[r, c]) {
                    is Num -> p *= v.v
                    is Err -> return@put Scalar(v)
                    else -> p = 0.0
                }
            }
            sum += p
        }
        Scalar(num(sum))
    }

    // ---- text ----
    elementwise("LEFT") { a ->
        val s = toText(a[0])
        val n = if (a.size > 1) toInt(a[1]) else 1
        if (n < 0) VALUE else Text(s.take(n))
    }
    elementwise("MID") { a ->
        val s = toText(a[0])
        val start = toInt(a[1])
        val n = toInt(a[2])
        if (start < 1 || n < 0) VALUE else Text(if (start > s.length) "" else s.substring(start - 1, minOf(s.length, start - 1 + n)))
    }
    elementwise("FIND") { a ->
        val find = toText(a[0])
        val within = toText(a[1])
        val start = if (a.size > 2) toInt(a[2]) else 1
        if (start < 1 || start > within.length + 1) VALUE
        else within.indexOf(find, start - 1).let { if (it < 0) VALUE else Num(it + 1.0) }
    }
    elementwise("VALUE") { a ->
        when (val v = a[0]) {
            is Num -> v
            Blank -> Num(0.0)
            is Text -> parseNumber(v.s)?.let { Num(it) } ?: VALUE
            is Err -> v
            is Bool -> VALUE
        }
    }
    elementwise("TEXT") { a ->
        val format = toText(a[1])
        when (val v = a[0]) {
            is Text -> parseNumber(v.s)?.let { formatNumber(it, format)?.let(::Text) ?: VALUE } ?: v
            is Bool -> Text(toText(v))
            else -> formatNumber(toNum(v), format)?.let(::Text) ?: VALUE
        }
    }
    elementwise("CHAR") { a -> toInt(a[0]).let { if (it in 1..127) Text(it.toChar().toString()) else VALUE } }
    elementwise("UPPER") { a -> Text(toText(a[0]).uppercase()) }
    elementwise("TRIM") { a -> Text(toText(a[0]).trim(' ').replace(Regex(" {2,}"), " ")) }
    elementwise("SUBSTITUTE") { a ->
        val s = toText(a[0])
        val old = toText(a[1])
        val new = toText(a[2])
        when {
            old.isEmpty() -> Text(s)
            a.size < 4 -> Text(s.replace(old, new))
            else -> {
                val nth = toInt(a[3])
                if (nth < 1) return@elementwise VALUE
                var at = -1
                repeat(nth) { at = s.indexOf(old, at + 1); if (at < 0) return@elementwise Text(s) }
                Text(s.substring(0, at) + new + s.substring(at + old.length))
            }
        }
    }

    // ---- lookup and reference ----
    put("ROW") { a ->
        if (a.isEmpty()) return@put Scalar(Num(row.toDouble()))
        val r = eval(a[0]) as? Area ?: return@put Scalar(VALUE)
        if (r.rows == 1) Scalar(Num(r.r1.toDouble())) else Arr(r.rows, 1, Array(r.rows) { Num((r.r1 + it).toDouble()) })
    }
    put("ROWS") { a ->
        when (val ev = eval(a[0])) {
            is Area -> Scalar(Num(ev.rows.toDouble()))
            is Arr -> Scalar(Num(ev.rows.toDouble()))
            is Scalar -> if (ev.v is Err) ev else Scalar(Num(1.0))
            is Lambda -> Scalar(VALUE)
        }
    }
    put("INDEX") { a ->
        val source = eval(a[0])
        val r = value(a[1])
        val c = if (a.size > 2) value(a[2]) else null
        if (r is Scalar && (c == null || c is Scalar)) index(source, r.v, (c as Scalar?)?.v)
        else lift(listOfNotNull(r, c)) { xs ->
            when (val picked = value(index(source, xs[0], xs.getOrNull(1)))) {
                is Scalar -> picked.v
                is Arr -> picked.cells[0]
                else -> VALUE
            }
        }
    }
    put("MATCH") { a ->
        val x = scalar(a[0])
        val type = if (a.size > 2) toInt(scalar(a[2])).coerceIn(-1, 1) else 1
        val v = vector(grid(eval(a[1]))) ?: return@put Scalar(NA)
        Scalar(find(v, x, type, wildcards = true)?.let { Num(it + 1.0) } ?: NA)
    }
    put("XMATCH") { a ->
        if (a.size > 2 && toInt(scalar(a[2])) != 0) return@put Scalar(VALUE)       // only exact match is used
        if (a.size > 3 && toInt(scalar(a[3])) != 1) return@put Scalar(VALUE)       // only first-to-last is used
        val x = scalar(a[0])
        val v = vector(grid(arrayMode().eval(a[1]))) ?: return@put Scalar(VALUE)
        Scalar(find(v, x, 0, wildcards = false)?.let { Num(it + 1.0) } ?: NA)
    }
    put("LOOKUP") { a ->
        val x = scalar(a[0])
        val keys = vector(grid(arrayMode().eval(a[1]))) ?: return@put Scalar(NA)  // only the vector form is used
        val results = if (a.size > 2) vector(grid(arrayMode().eval(a[2]))) ?: return@put Scalar(NA) else keys
        val i = find(keys, x, 1, wildcards = false) ?: return@put Scalar(NA)
        Scalar(if (i < results.size) results[i] else NA)
    }
    put("VLOOKUP") { a ->
        val x = scalar(a[0])
        val table = grid(eval(a[1]))
        val col = toInt(scalar(a[2]))
        val approximate = if (a.size > 3) toBool(scalar(a[3])) else true
        if (col < 1) return@put Scalar(VALUE)
        if (col > table.cols) return@put Scalar(REF)
        val keys = Vec(table.rows) { table[it, 0] }
        val i = find(keys, x, if (approximate) 1 else 0, wildcards = true) ?: return@put Scalar(NA)
        Scalar(table[i, col - 1])
    }
    put("INDIRECT") { a ->
        val text = toText(scalar(a[0]))
        if (a.size > 1 && !toBool(scalar(a[1]))) return@put Scalar(REF)           // R1C1 style is not used
        val node = try {
            Parser(text, sheet, calc.workbook::sheetIndex).parse()
        } catch (e: FormulaException) {
            return@put Scalar(REF)
        }
        when (node) {
            is Area -> node
            is Node.Name -> calc.workbook.definedName(node.name)?.let(::eval) ?: Scalar(REF)
            else -> Scalar(REF)
        }
    }

    // ---- dynamic arrays (one LET formula in Ver KILL SHEET) ----
    put("LET") { a ->
        var cx = this
        var i = 0
        while (i + 1 < a.size) {
            val n = a[i] as? Node.Name ?: return@put Scalar(VALUE)
            cx = cx.bind(n.name, cx.eval(a[i + 1]))
            i += 2
        }
        cx.eval(a.last())
    }
    put("LAMBDA") { a ->
        val params = a.dropLast(1).map { (it as? Node.Name)?.name ?: return@put Scalar(VALUE) }
        Lambda(params, a.last(), this)
    }
    put("SCAN") { a ->
        var acc = scalar(a[0])
        val g = grid(arrayMode().value(a[1]))
        val f = eval(a[2]) as? Lambda ?: return@put Scalar(VALUE)
        if (f.params.size != 2) return@put Scalar(VALUE)
        val out = Array<CellValue>(g.rows * g.cols) { Blank }
        for (k in out.indices) {
            val cx = f.closure.bind(f.params[0], Scalar(acc)).bind(f.params[1], Scalar(g[k / g.cols, k % g.cols]))
            acc = cx.scalar(f.body)
            out[k] = acc
        }
        Arr(g.rows, g.cols, out)
    }
    put("SORTBY") { a ->
        if (a.size > 3) return@put Scalar(VALUE)                                   // one sort key is used
        val g = grid(arrayMode().value(a[0]))
        val by = grid(arrayMode().value(a[1]))
        val order = if (a.size > 2) toInt(scalar(a[2])) else 1
        if (by.cols != 1 || by.rows != g.rows || (order != 1 && order != -1)) return@put Scalar(VALUE)
        val rows = (0 until g.rows).sortedWith { p, q -> order * compare(by[p, 0], by[q, 0]) }
        Arr(g.rows, g.cols, Array(g.rows * g.cols) { k -> g[rows[k / g.cols], k % g.cols] })
    }
    put("SEQUENCE") { a ->
        val rows = toInt(scalar(a[0]))
        val cols = if (a.size > 1) toInt(scalar(a[1])) else 1
        val start = if (a.size > 2) toNum(scalar(a[2])) else 1.0
        val step = if (a.size > 3) toNum(scalar(a[3])) else 1.0
        if (rows < 1 || cols < 1) Scalar(CALC) else Arr(rows, cols, Array(rows * cols) { num(start + step * it) })
    }

    // ---- volatile ----
    put("NOW") { Scalar(Num(calc.now())) }
}

/** The numbers SUM / MIN / MAX / AVERAGE / MEDIAN / SMALL see. */
private fun Ctx.numbers(args: List<Node>): List<Double> {
    val out = ArrayList<Double>()
    for (arg in args) {
        when (val ev = eval(arg)) {
            is Scalar -> out += toNum(ev.v)
            is Lambda -> throw XlError(VALUE)
            else -> grid(ev).forEach {
                when (it) {
                    is Num -> out += it.v
                    is Err -> throw XlError(it)
                    else -> {}
                }
            }
        }
    }
    return out
}

/** AND / OR: references and arrays contribute logicals and numbers (text and blanks are skipped). */
private fun Ctx.logical(args: List<Node>, and: Boolean): CellValue {
    var seen = false
    var acc = and
    fun take(b: Boolean) {
        seen = true
        acc = if (and) acc && b else acc || b
    }
    for (arg in args) {
        when (val ev = eval(arg)) {
            is Scalar -> if (ev.v !== Blank) take(toBool(ev.v))
            is Lambda -> throw XlError(VALUE)
            else -> grid(ev).forEach {
                when (it) {
                    is Bool -> take(it.b)
                    is Num -> take(it.v != 0.0)
                    is Err -> throw XlError(it)
                    else -> {}
                }
            }
        }
    }
    return if (seen) Bool(acc) else VALUE
}

private inline fun Grid.forEach(f: (CellValue) -> Unit) {
    for (r in 0 until rows) for (c in 0 until cols) f(get(r, c))
}

/** A one-dimensional view of a grid for the lookup functions. */
private class Vec(val size: Int, val at: (Int) -> CellValue) {
    operator fun get(i: Int) = at(i)
}

private fun vector(g: Grid): Vec? = when {
    g.cols == 1 -> Vec(g.rows) { g[it, 0] }
    g.rows == 1 -> Vec(g.cols) { g[0, it] }
    else -> null
}

/**
 * Position of [x] in [v] (0-based) or null. Type 0 is an exact match (case-insensitive, with * ? ~ wildcards
 * for text when [wildcards]). Type 1 / -1 are the sorted-data searches: the last value <= x (resp. >= x)
 * before the first value past x, among values of x's type; errors and other types are skipped, so
 * LOOKUP(2, 1/(range<>""), range) finds the last non-empty entry as in Excel.
 */
private fun find(v: Vec, x: CellValue, type: Int, wildcards: Boolean): Int? {
    if (x is Err) throw XlError(x)
    if (x === Blank) return null
    if (type == 0) {
        val pattern = if (wildcards && x is Text && x.s.any { it in "*?~" }) wildcard(x.s) else null
        for (i in 0 until v.size) {
            val e = v[i]
            if (pattern != null) { if (e is Text && pattern.matches(e.s)) return i } else if (sameType(e, x) && compare(e, x) == 0) return i
        }
        return null
    }
    var hit: Int? = null
    for (i in 0 until v.size) {
        val e = v[i]
        if (!sameType(e, x)) continue
        val cmp = compare(e, x) * type
        if (cmp > 0) break
        hit = i
    }
    return hit
}

private fun sameType(a: CellValue, b: CellValue) = when (a) {
    is Num -> b is Num
    is Text -> b is Text
    is Bool -> b is Bool
    else -> false
}

private fun wildcard(p: String): Regex {
    val sb = StringBuilder()
    var i = 0
    while (i < p.length) {
        val c = p[i]
        when {
            c == '~' && i + 1 < p.length -> { sb.append(Regex.escape(p[i + 1].toString())); i++ }
            c == '*' -> sb.append("(?s).*")
            c == '?' -> sb.append("(?s).")
            else -> sb.append(Regex.escape(c.toString()))
        }
        i++
    }
    return Regex(sb.toString(), RegexOption.IGNORE_CASE)
}

/** SUMIF criteria: a value, or text such as "Y", "Open Hole", "<0", "<>x", with wildcards for text. */
private fun criterion(c: CellValue): (CellValue) -> Boolean {
    if (c is Err) throw XlError(c)
    if (c is Num) return { it is Num && approxEqual(it.v, c.v) }
    if (c is Bool) return { it is Bool && it.b == c.b }
    val s = (c as? Text)?.s ?: ""
    val op = listOf("<=", ">=", "<>", "<", ">", "=").firstOrNull { s.startsWith(it) } ?: ""
    val operand = s.substring(op.length)
    val n = parseNumber(operand)
    if (n != null) {
        return { v ->
            if (v !is Num) op == "<>"
            else {
                val cmp = if (approxEqual(v.v, n)) 0 else v.v.compareTo(n)
                when (op) { "<" -> cmp < 0; ">" -> cmp > 0; "<=" -> cmp <= 0; ">=" -> cmp >= 0; "<>" -> cmp != 0; else -> cmp == 0 }
            }
        }
    }
    if (op == "" || op == "=" || op == "<>") {
        val matches: (CellValue) -> Boolean =
            if (operand.isEmpty()) { v -> v === Blank || (v is Text && v.s.isEmpty()) }
            else wildcard(operand).let { re -> { v -> v is Text && re.matches(v.s) } }
        return if (op == "<>") { v -> !matches(v) } else matches
    }
    return { v ->
        v is Text && v.s.compareTo(operand, ignoreCase = true).let {
            when (op) { "<" -> it < 0; ">" -> it > 0; "<=" -> it <= 0; else -> it >= 0 }
        }
    }
}

/** INDEX(source, row, [col]) for one position; 0 selects a whole row or column, as a reference when [source] is one. */
private fun Ctx.index(source: Ev, rowArg: CellValue, colArg: CellValue?): Ev {
    val (rows, cols) = when (source) {
        is Area -> source.rows to source.cols
        is Arr -> source.rows to source.cols
        is Scalar -> 1 to 1
        is Lambda -> return Scalar(VALUE)
    }
    var r = toInt(rowArg)
    var c = if (colArg != null) toInt(colArg) else 0
    if (colArg == null && rows == 1) { c = r; r = 1 }          // INDEX(row_range, n) picks the nth column
    if (r < 0 || c < 0) return Scalar(VALUE)
    if (r > rows || c > cols) return Scalar(REF)
    val rr = if (r == 0) 0 until rows else (r - 1)..(r - 1)
    val cc = if (c == 0) 0 until cols else (c - 1)..(c - 1)
    return when (source) {
        is Area -> Area(source.sheet, source.r1 + rr.first, source.c1 + cc.first, source.r1 + rr.last, source.c1 + cc.last)
        is Arr -> if (rr.first == rr.last && cc.first == cc.last) Scalar(source[rr.first, cc.first])
        else Arr(rr.count(), cc.count(), Array(rr.count() * cc.count()) { k -> source[rr.first + k / cc.count(), cc.first + k % cc.count()] })
        else -> source
    }
}
