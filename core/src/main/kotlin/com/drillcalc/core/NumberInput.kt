package com.drillcalc.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Reading numbers as people type or paste them into an input box. */
object NumberInput {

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
