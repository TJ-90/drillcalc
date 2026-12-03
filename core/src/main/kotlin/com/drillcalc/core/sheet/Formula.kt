package com.drillcalc.core.sheet

/**
 * A parsed formula. Literals and references are their own values ([Scalar], [Arr], [Area] are both
 * a [Node] and an [Ev]), so evaluating them allocates nothing.
 */
internal sealed interface Node {
    /** A defined name, or a LET / LAMBDA variable; upper-cased. */
    class Name(val name: String) : Node
    class Unary(val op: Char, val x: Node) : Node                // '-', '+', '%'
    class Binary(val op: Op, val a: Node, val b: Node) : Node
    class Call(val fn: String, val args: List<Node>) : Node      // fn upper-cased
    /** An omitted argument, as in IF(A1,,2). */
    data object Missing : Node
}

internal enum class Op(val symbol: String) {
    ADD("+"), SUB("-"), MUL("*"), DIV("/"), POW("^"), CAT("&"),
    EQ("="), NE("<>"), LT("<"), GT(">"), LE("<="), GE(">=");
}

internal class FormulaException(message: String) : RuntimeException(message)

private val ERROR_CODES = listOf("#DIV/0!", "#VALUE!", "#NAME?", "#NULL!", "#REF!", "#NUM!", "#N/A", "#CALC!", "#SPILL!")
private val CELL = Regex("""\$?([A-Za-z]{1,3})\$?([0-9]+)""")

/** Column letters to number: A = 1, Z = 26, AA = 27. */
internal fun colNumber(letters: String): Int = letters.fold(0) { n, ch -> n * 26 + (ch.uppercaseChar() - 'A' + 1) }

internal fun colLetters(col: Int): String {
    var n = col
    val sb = StringBuilder()
    while (n > 0) {
        sb.append('A' + (n - 1) % 26)
        n = (n - 1) / 26
    }
    return sb.reverse().toString()
}

/** "B7" / "$B$7" to (row, col), or null. */
internal fun parseCell(addr: String): Pair<Int, Int>? {
    val m = CELL.matchEntire(addr.trim()) ?: return null
    val col = colNumber(m.groupValues[1])
    val row = m.groupValues[2].toIntOrNull() ?: return null
    return if (col in 1..16384 && row in 1..1_048_576) row to col else null
}

/**
 * Recursive-descent parser for Excel's A1 formula grammar, with Excel's precedence:
 * comparison < & < + - < * / < ^ < unary - < % < reference.
 * [sheet] is the sheet the formula lives on; [sheetIndex] resolves a sheet name to its index.
 */
internal class Parser(private val text: String, private val sheet: Int, private val sheetIndex: (String) -> Int?) {
    private var pos = 0

    fun parse(): Node {
        val n = comparison()
        skipSpace()
        if (pos < text.length) fail("unexpected '${text[pos]}'")
        return n
    }

    private fun fail(msg: String): Nothing = throw FormulaException("$msg at $pos in: $text")

    private fun skipSpace() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    private fun peek(): Char? {
        skipSpace()
        return text.getOrNull(pos)
    }

    private fun accept(s: String): Boolean {
        skipSpace()
        if (!text.startsWith(s, pos)) return false
        pos += s.length
        return true
    }

    private fun expect(s: String) {
        if (!accept(s)) fail("expected '$s'")
    }

    private fun comparison(): Node {
        var n = concat()
        while (true) {
            val op = when {
                accept("<>") -> Op.NE
                accept("<=") -> Op.LE
                accept(">=") -> Op.GE
                accept("=") -> Op.EQ
                accept("<") -> Op.LT
                accept(">") -> Op.GT
                else -> return n
            }
            n = Node.Binary(op, n, concat())
        }
    }

    private fun concat(): Node {
        var n = additive()
        while (accept("&")) n = Node.Binary(Op.CAT, n, additive())
        return n
    }

    private fun additive(): Node {
        var n = term()
        while (true) {
            n = when {
                accept("+") -> Node.Binary(Op.ADD, n, term())
                accept("-") -> Node.Binary(Op.SUB, n, term())
                else -> return n
            }
        }
    }

    private fun term(): Node {
        var n = power()
        while (true) {
            n = when {
                accept("*") -> Node.Binary(Op.MUL, n, power())
                accept("/") -> Node.Binary(Op.DIV, n, power())
                else -> return n
            }
        }
    }

    private fun power(): Node {
        var n = unary()
        while (accept("^")) n = Node.Binary(Op.POW, n, unary())
        return n
    }

    private fun unary(): Node = when {
        accept("-") -> Node.Unary('-', unary())
        accept("+") -> Node.Unary('+', unary())
        else -> percent()
    }

    private fun percent(): Node {
        var n = primary()
        while (accept("%")) n = Node.Unary('%', n)
        return n
    }

    private fun primary(): Node {
        val c = peek() ?: fail("unexpected end")
        return when {
            c == '(' -> { pos++; comparison().also { expect(")") } }
            c == '{' -> { pos++; arrayLiteral() }
            c == '"' -> Scalar(CellValue.Text(stringLiteral()))
            c == '#' -> Scalar(errorLiteral())
            c.isDigit() || c == '.' -> Scalar(CellValue.Num(numberLiteral()))
            c == '\'' -> { val name = quotedSheet(); reference(name) }
            c.isLetter() || c == '_' || c == '$' -> word()
            else -> fail("unexpected '$c'")
        }
    }

    private fun stringLiteral(): String {
        val sb = StringBuilder()
        pos++                                                    // opening quote
        while (true) {
            if (pos >= text.length) fail("unterminated string")
            val ch = text[pos++]
            if (ch != '"') { sb.append(ch); continue }
            if (text.getOrNull(pos) == '"') { sb.append('"'); pos++ } else break
        }
        return sb.toString()
    }

    private fun errorLiteral(): CellValue.Err {
        val code = ERROR_CODES.firstOrNull { text.startsWith(it, pos, ignoreCase = true) } ?: fail("unknown error literal")
        pos += code.length
        return CellValue.Err(code)
    }

    private fun numberLiteral(): Double {
        val start = pos
        while (pos < text.length && text[pos].isDigit()) pos++
        if (pos < text.length && text[pos] == '.') { pos++; while (pos < text.length && text[pos].isDigit()) pos++ }
        if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
            val save = pos
            pos++
            if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
            if (pos < text.length && text[pos].isDigit()) { while (pos < text.length && text[pos].isDigit()) pos++ } else pos = save
        }
        return text.substring(start, pos).toDouble()
    }

    private fun quotedSheet(): String {
        val sb = StringBuilder()
        pos++
        while (true) {
            if (pos >= text.length) fail("unterminated sheet name")
            val ch = text[pos++]
            if (ch != '\'') { sb.append(ch); continue }
            if (text.getOrNull(pos) == '\'') { sb.append('\''); pos++ } else break
        }
        if (text.getOrNull(pos) != '!') fail("expected '!' after sheet name")
        pos++
        return sb.toString()
    }

    /** An identifier: a function call, a cell or range, a sheet-qualified reference, TRUE/FALSE, or a name. */
    private fun word(): Node {
        val start = pos
        while (pos < text.length && (text[pos].isLetterOrDigit() || text[pos] in "_.$")) pos++
        val w = text.substring(start, pos)
        if (text.getOrNull(pos) == '(') {
            pos++
            return Node.Call(w.uppercase(), arguments())
        }
        if (text.getOrNull(pos) == '!') {
            pos++
            return reference(w)
        }
        if (CELL.matches(w)) {
            pos = start
            return reference(null)
        }
        return when (w.uppercase()) {
            "TRUE" -> Scalar(CellValue.Bool(true))
            "FALSE" -> Scalar(CellValue.Bool(false))
            else -> Node.Name(w.uppercase())
        }
    }

    private fun arguments(): List<Node> {
        val args = mutableListOf<Node>()
        if (accept(")")) return args
        while (true) {
            val c = peek()
            args += if (c == ',' || c == ')') Node.Missing else comparison()
            if (accept(")")) return args
            expect(",")
        }
    }

    /** A cell or range after an optional sheet qualifier; a sheet the workbook lacks, or #REF!, gives #REF!. */
    private fun reference(sheetName: String?): Node {
        if (text.startsWith("#REF!", pos)) { pos += 5; return Scalar(CellValue.Err("#REF!")) }
        val s = if (sheetName == null) sheet else sheetIndex(sheetName) ?: -1
        val (r1, c1) = cellAt()
        var r2 = r1
        var c2 = c1
        val save = pos
        if (accept(":")) {
            skipSpace()
            if (CELL.matchesAt(text, pos)) cellAt().let { r2 = it.first; c2 = it.second } else pos = save
        }
        if (s < 0) return Scalar(CellValue.Err("#REF!"))
        return Area(s, minOf(r1, r2), minOf(c1, c2), maxOf(r1, r2), maxOf(c1, c2))
    }

    private fun cellAt(): Pair<Int, Int> {
        val m = CELL.matchAt(text, pos) ?: fail("expected a cell reference")
        val end = m.range.last + 1
        if (end < text.length && (text[end].isLetterOrDigit() || text[end] == '_')) fail("bad cell reference")
        pos = end
        return parseCell(m.value) ?: fail("cell out of range")
    }

    private fun arrayLiteral(): Node {
        val rows = mutableListOf(mutableListOf<CellValue>())
        while (true) {
            rows.last() += arrayElement()
            when {
                accept(",") -> {}
                accept(";") -> rows += mutableListOf<CellValue>()
                accept("}") -> break
                else -> fail("bad array constant")
            }
        }
        val cols = rows[0].size
        if (rows.any { it.size != cols }) fail("ragged array constant")
        return Arr(rows.size, cols, rows.flatten().toTypedArray())
    }

    private fun arrayElement(): CellValue {
        val c = peek() ?: fail("unexpected end")
        return when {
            c == '"' -> CellValue.Text(stringLiteral())
            c == '#' -> errorLiteral()
            c == '-' -> { pos++; skipSpace(); CellValue.Num(-numberLiteral()) }
            c == '+' -> { pos++; skipSpace(); CellValue.Num(numberLiteral()) }
            c.isDigit() || c == '.' -> CellValue.Num(numberLiteral())
            accept("TRUE") -> CellValue.Bool(true)
            accept("FALSE") -> CellValue.Bool(false)
            else -> fail("bad array element")
        }
    }
}
