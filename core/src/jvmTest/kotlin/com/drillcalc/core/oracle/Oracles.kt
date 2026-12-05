package com.drillcalc.core.oracle

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * The Java code the common engine replaced, kept verbatim (at 626215c) as the answer each replacement must give.
 * Only the wrapping objects are new.
 */
internal object OldNumberText {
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
}

/** Reading numbers as people type or paste them into an input box. */
internal object OldNumberInput {

    private const val MAX_LENGTH = 14
    private val TOKEN = Regex("""-?[0-9.,]*[0-9][0-9.,]*""")
    private val ONE_GROUP = Regex("""-?[1-9][0-9]{0,2},[0-9]{3}""")
    private val DOT_GROUPS = Regex("""-?[1-9][0-9]{0,2}(\.[0-9]{3})+,[0-9]+""")
    private val FRACTION = Regex("""(?:([0-9]+)[ -])?([0-9]+)/([0-9]+)(?![0-9./,])""")
    private val GROUP_GAP = Regex("""(?<=[0-9])[   '](?=[0-9]{3}(?![0-9]))""")

    /**
     * The text an input box holds after an edit: [previous] is what it held (always plain: digits, at most one
     * '.', a leading '-'), [next] is what the keyboard proposes.
     *
     * One key at a time, typed at the caret or over a selection, a key that cannot extend the number is ignored
     * and the text stays as it was: a letter or space, a second decimal mark, a decimal mark in an [integer] box,
     * a minus anywhere but in front. A typed ',' is a decimal mark. Anything else (a paste, a deletion) is read by
     * [parse]. A paste too long to be a real entry is refused instead of being cut short.
     */
    fun edit(previous: String, next: String, integer: Boolean = false, signed: Boolean = false): String {
        val text = ascii(next)
        val whole = parse(text, integer, signed)
        // Tapping a box hands back the grouped text it shows at rest ("6,892" for 6892): the same number, no edit.
        if (whole == previous) return previous
        val out = typedKey(previous, text)?.let { (at, rest) ->
            val ch = text[at]
            val allowed = when (ch) {
                in '0'..'9' -> !(at == 0 && rest.startsWith('-'))
                '.', ',' -> !integer && '.' !in rest
                '-' -> signed && at == 0 && !rest.startsWith('-')
                else -> false
            }
            if (!allowed) return previous
            rest.substring(0, at) + (if (ch == ',') '.' else ch) + rest.substring(at)
        } ?: whole
        return if (out.length > MAX_LENGTH && out.length >= previous.length) previous else out
    }

    /**
     * Whole text reduced to a plain number. Only the first number is read, so a unit after it adds no digits
     * ("1,234 m3"). A fraction is worked out ("9 5/8" is 9.625). With both '.' and ',' the commas are grouping
     * ("1,234.5"), unless the dots are ("1.234,5"). Several commas are grouping; a single comma is grouping only
     * in the form the app itself displays ("6,892") and otherwise a decimal comma ("12,5").
     */
    fun parse(raw: String, integer: Boolean = false, signed: Boolean = false): String {
        val text = ascii(raw)
        val first = text.indexOfFirst { it in '0'..'9' }
        if (first < 0) return plain(text.replace(',', '.'), integer, signed)
        fraction(text, first)?.let { return plain(it, integer, signed) }
        val token = TOKEN.find(text.replace(GROUP_GAP, ""))?.value ?: return ""
        val number = when {
            ',' !in token -> token
            '.' in token -> if (DOT_GROUPS.matches(token)) token.replace(".", "").replace(',', '.') else token.replace(",", "")
            token.count { it == ',' } > 1 || ONE_GROUP.matches(token) -> token.replace(",", "")
            else -> token.replace(',', '.')
        }
        return plain(number, integer, signed)
    }

    private fun plain(text: String, integer: Boolean, signed: Boolean): String {
        val sb = StringBuilder()
        var dot = false
        for (ch in text) {
            if (ch == '.' && integer) break
            when {
                ch in '0'..'9' -> sb.append(ch)
                ch == '.' && !dot -> { dot = true; sb.append(ch) }
                ch == '-' && signed && sb.isEmpty() -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * When [text] is [previous] with one character typed at the caret or over a selection: where that character
     * sits in [text], and [previous] without the selection it replaced. Null for any other edit.
     */
    private fun typedKey(previous: String, text: String): Pair<Int, String>? {
        var head = 0
        while (head < previous.length && head < text.length && previous[head] == text[head]) head++
        var tail = 0
        while (tail < previous.length - head && tail < text.length - head &&
            previous[previous.length - 1 - tail] == text[text.length - 1 - tail]
        ) tail++
        if (text.length - head - tail != 1) return null
        return head to previous.substring(0, head) + previous.substring(previous.length - tail)
    }

    /** "9 5/8", "5-1/2" or "7/8" starting at [first], as a decimal; null when the text there is not a fraction. */
    private fun fraction(text: String, first: Int): String? {
        val m = FRACTION.find(text, first)?.takeIf { it.range.first == first } ?: return null
        val whole = m.groupValues[1].toBigDecimalOrNull() ?: BigDecimal.ZERO
        val over = m.groupValues[3].toBigDecimalOrNull()?.takeIf { it.signum() != 0 } ?: return null
        val part = m.groupValues[2].toBigDecimal().divide(over, 6, RoundingMode.HALF_UP)
        val sign = if (text.substring(0, first).trimEnd().endsWith('-')) "-" else ""
        return sign + (whole + part).stripTrailingZeros().toPlainString()
    }

    /** Digits, separators and the minus sign of other keyboards as their ASCII forms. */
    private fun ascii(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            val digit = Character.digit(ch, 10)
            append(
                when {
                    digit >= 0 -> '0' + digit
                    ch == '−' || ch == '－' -> '-'
                    ch == '٫' || ch == '．' -> '.'
                    ch == '٬' || ch == '，' -> ','
                    else -> ch
                },
            )
        }
    }
}

/** app/.../ui/components/Format.kt: fmt's String.format and fmtInput's BigDecimal, without their guards. */
internal object OldFormat {
    fun fixed(v: Double, decimals: Int, grouping: Boolean): String =
        String.format(Locale.US, if (grouping) "%,.${decimals}f" else "%.${decimals}f", v)

    fun significant(v: Double, digits: Int): String =
        BigDecimal(v).round(MathContext(digits)).stripTrailingZeros().toPlainString()
}

/** app/.../ui/screens/SheetScreen.kt (serialToText gave DASH where this gives null), and Workbook's NOW() serial. */
internal object OldExcelTime {
    private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val EXCEL_EPOCH: LocalDateTime = LocalDateTime.of(1899, 12, 30, 0, 0)

    fun serialToText(serial: Double): String? =
        runCatching { EXCEL_EPOCH.plusSeconds((serial * 86400).roundToLong()).format(DATE_TIME) }.getOrNull()

    fun textToSerial(text: String): Double? = runCatching {
        val t = LocalDateTime.parse(text.trim(), DATE_TIME)
        java.time.Duration.between(EXCEL_EPOCH, t).seconds / 86400.0
    }.getOrNull()

    fun format(t: LocalDateTime): String = t.format(DATE_TIME)

    fun excelSerial(t: LocalDateTime): Double =
        ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), t.toLocalDate()) + t.toLocalTime().toNanoOfDay() / 86_400e9
}
