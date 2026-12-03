package com.drillcalc.core.sheet

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

/** Excel keeps 15 significant digits: the decimal value Excel shows, rounds and formats for [d]. */
internal fun excelDecimal(d: Double): BigDecimal = BigDecimal(d).round(MathContext(15, RoundingMode.HALF_UP))

/** ROUND / ROUNDUP: rounding applies to the 15-digit decimal, so ROUND(1.005, 2) is 1.01 as in Excel. */
internal fun roundExcel(d: Double, digits: Int, mode: RoundingMode): Double =
    excelDecimal(d).setScale(digits, mode).toDouble()

private val NUMBER_TEXT = Regex("""[+-]?(\d+(,\d{3})*(\.\d*)?|\.\d+)([eE][+-]?\d+)?""")

/**
 * Text Excel accepts where it wants a number: "12", " 1,234.5 ", "-.5", "1e3", "50%".
 * Currency, dates and times written as text are not recognised (they become #VALUE!).
 */
internal fun parseNumber(s: String): Double? {
    var t = s.trim()
    var percent = 0
    while (t.endsWith("%")) {
        percent++
        t = t.dropLast(1).trimEnd()
    }
    if (!NUMBER_TEXT.matches(t)) return null
    var d = t.replace(",", "").toDouble()
    repeat(percent) { d /= 100 }
    return d
}

/** A number as Excel turns it into text (the "General" format): 15 significant digits, E notation only for extremes. */
internal fun generalText(d: Double): String {
    if (d == 0.0) return "0"
    val bd = excelDecimal(abs(d)).stripTrailingZeros()
    val digits = bd.unscaledValue().toString()
    val exp = digits.length - 1 - bd.scale()
    val body = when {
        exp < 0 -> ("0." + "0".repeat(-exp - 1) + digits).let { if (it.length > 20) scientific(digits, exp) else it }
        exp > 19 -> scientific(digits, exp)
        digits.length > exp + 1 -> digits.substring(0, exp + 1) + "." + digits.substring(exp + 1)
        else -> digits + "0".repeat(exp + 1 - digits.length)
    }
    return if (d < 0) "-$body" else body
}

private fun scientific(digits: String, exp: Int): String =
    digits[0] + (if (digits.length > 1) "." + digits.substring(1) else "") +
        (if (exp < 0) "E-" else "E+") + abs(exp).toString().padStart(2, '0')

/**
 * TEXT(value, format) for the number formats this workbook uses: digit placeholders 0 # ?, thousands
 * separators, decimals, percent, literal prefixes/suffixes, up to three sections, and fractions with a
 * fixed denominator ("# ??/16"). Returns null for any other format so the caller reports #VALUE!.
 */
internal fun formatNumber(d: Double, format: String): String? {
    val sections = splitSections(format)
    return when {
        sections.size >= 3 && d == 0.0 -> formatSection(sections[2], 0.0)
        sections.size >= 2 && d < 0 -> formatSection(sections[1], -d)
        d < 0 -> formatSection(sections[0], -d)?.let { "-$it" }
        else -> formatSection(sections[0], d)
    }
}

private fun splitSections(format: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quoted = false
    var i = 0
    while (i < format.length) {
        val c = format[i]
        when {
            c == '"' -> { quoted = !quoted; cur.append(c) }
            c == '\\' && i + 1 < format.length -> { cur.append(c).append(format[i + 1]); i++ }
            c == ';' && !quoted -> { out += cur.toString(); cur.clear() }
            else -> cur.append(c)
        }
        i++
    }
    out += cur.toString()
    return out
}

/** One format section applied to a non-negative value. */
private fun formatSection(section: String, v: Double): String? {
    val prefix = StringBuilder()
    val pattern = StringBuilder()
    val suffix = StringBuilder()
    var percent = 0
    val fraction = section.contains('/')
    var state = 0                                   // 0 before the digit pattern, 1 inside it, 2 after it
    fun literal(s: String) {
        if (state == 1) state = 2
        (if (state == 0) prefix else suffix).append(s)
    }
    var i = 0
    while (i < section.length) {
        val c = section[i]
        when {
            c == '"' -> {
                val end = section.indexOf('"', i + 1).let { if (it < 0) section.length else it }
                literal(section.substring(i + 1, end))
                i = end
            }
            c == '\\' && i + 1 < section.length -> { literal(section[i + 1].toString()); i++ }
            c in "0#?" || (c == '.' && state != 2) || (c == ',' && state == 1) ||
                (fraction && state == 1 && (c == ' ' || c == '/' || c.isDigit())) -> {
                if (state == 2) return null                       // digits split by a literal: not supported
                state = 1
                pattern.append(c)
            }
            c == '%' -> { percent++; literal("%") }
            else -> literal(c.toString())
        }
        i++
    }
    var value = excelDecimal(v)
    if (percent > 0) value = value.movePointRight(2 * percent)
    val digits = (if (fraction) formatFraction(value, pattern.toString()) else formatDecimal(value, pattern.toString()))
        ?: return null
    return "$prefix$digits$suffix"
}

private fun formatDecimal(value: BigDecimal, pattern: String): String? {
    val intPattern = pattern.substringBefore('.')
    val fracPattern = if ('.' in pattern) pattern.substringAfter('.') else null
    if (intPattern.endsWith(",") || fracPattern?.any { it !in "0#?" } == true) return null
    val grouping = ',' in intPattern
    val intPlaces = intPattern.replace(",", "")
    val decimals = fracPattern?.length ?: 0
    val rounded = value.setScale(decimals, RoundingMode.HALF_UP)
    val whole = rounded.toBigInteger().toString()
    var intText = (if (whole == "0") "" else whole).padStart(intPlaces.count { it == '0' }, '0')
    if ('?' in intPlaces) intText = intText.padStart(intPlaces.length, ' ')
    if (grouping) intText = intText.reversed().chunked(3).joinToString(",").reversed()
    if (fracPattern == null) return intText
    val frac = StringBuilder(rounded.toPlainString().substringAfter('.', ""))
    var k = frac.length - 1
    while (k >= 0 && frac[k] == '0' && fracPattern[k] != '0') {             // trailing zeros show only for '0'
        if (fracPattern[k] == '?') frac.setCharAt(k, ' ') else frac.deleteCharAt(k)
        k--
    }
    return "$intText.$frac"
}

private val FRACTION = Regex("""([#0?]*)(\s*)([#0?]+)/(\d+)""")

private fun formatFraction(value: BigDecimal, pattern: String): String? {
    val m = FRACTION.matchEntire(pattern) ?: return null           // only fixed denominators ("# ??/16")
    val (intPattern, gap, numPattern, denText) = m.destructured
    val den = denText.toInt()
    if (den == 0) return null
    var whole = value.setScale(0, RoundingMode.FLOOR).toBigInteger()
    var num = (value - BigDecimal(whole)).multiply(BigDecimal(den)).setScale(0, RoundingMode.HALF_UP).toInt()
    if (num == den) { whole += java.math.BigInteger.ONE; num = 0 }
    if (intPattern.isEmpty()) { num += whole.toInt() * den; whole = java.math.BigInteger.ZERO }
    val wholeText = (if (whole.signum() == 0) "" else whole.toString()).padStart(intPattern.count { it == '0' }, '0')
    val numText = num.toString().let {
        when {
            '?' in numPattern -> it.padStart(numPattern.length, ' ')
            '0' in numPattern -> it.padStart(numPattern.length, '0')
            else -> it
        }
    }
    return "$wholeText$gap$numText/$denText"
}
