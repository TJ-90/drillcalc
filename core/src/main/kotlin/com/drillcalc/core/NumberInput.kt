package com.drillcalc.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Reading numbers as people type or paste them into an input box. */
object NumberInput {

    private const val MAX_LENGTH = 14
    private val TOKEN = Regex("""-?[0-9.,]*[0-9][0-9.,]*""")
    private val ONE_GROUP = Regex("""-?[1-9][0-9]{0,2},[0-9]{3}""")
    private val DOT_GROUPS = Regex("""-?[1-9][0-9]{0,2}(\.[0-9]{3})+,[0-9]+""")
    private val FRACTION = Regex("""(?:([0-9]+)[ -])?([0-9]+)/([0-9]+)""")
    private val GROUP_GAP = Regex("""(?<=[0-9])[   '](?=[0-9]{3}(?![0-9]))""")

    /**
     * The text an input box holds after an edit: [previous] is what it held (always plain: digits, at most one
     * '.', a leading '-'), [next] is what the keyboard proposes.
     *
     * One key at a time, a key that cannot extend the number is ignored and the text stays as it was: a letter
     * or space, a second decimal mark, a decimal mark in an [integer] box, a minus anywhere but in front. A typed
     * ',' is a decimal mark. Anything else (a paste, a deletion, the grouped text the box shows at rest) is read
     * by [parse]. A paste too long to be a real entry is refused instead of being cut short.
     */
    fun edit(previous: String, next: String, integer: Boolean = false, signed: Boolean = false): String {
        val text = ascii(next)
        val key = insertedAt(previous, text)
        if (key >= 0) {
            val allowed = when (text[key]) {
                in '0'..'9' -> true
                '.', ',' -> !integer && '.' !in previous
                '-' -> signed && key == 0 && !previous.startsWith('-')
                else -> false
            }
            if (!allowed) return previous
        }
        val out = parse(text, integer, signed)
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

    /** The index of the one character [text] has more than [previous], or -1 when the edit is anything else. */
    private fun insertedAt(previous: String, text: String): Int {
        if (text.length != previous.length + 1) return -1
        var i = 0
        while (i < previous.length && previous[i] == text[i]) i++
        return if (previous.regionMatches(i, text, i + 1, previous.length - i)) i else -1
    }

    /** "9 5/8", "5-1/2" or "7/8" starting at [first], as a decimal; null when the text there is not a fraction. */
    private fun fraction(text: String, first: Int): String? {
        val m = FRACTION.find(text, first)?.takeIf { it.range.first == first } ?: return null
        val whole = m.groupValues[1].toBigDecimalOrNull() ?: BigDecimal.ZERO
        val over = m.groupValues[3].toBigDecimalOrNull()?.takeIf { it.signum() != 0 } ?: return null
        val part = m.groupValues[2].toBigDecimal().divide(over, 6, RoundingMode.HALF_UP)
        return (whole + part).stripTrailingZeros().toPlainString()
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
