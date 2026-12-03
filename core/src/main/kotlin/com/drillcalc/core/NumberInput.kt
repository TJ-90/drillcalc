package com.drillcalc.core

/** Reading numbers as people type or paste them into an input box. */
object NumberInput {

    private val TOKEN = Regex("""-?[0-9.,]+|-""")
    private val ONE_GROUP = Regex("""-?[1-9][0-9]{0,2},[0-9]{3}""")

    /**
     * Typed or pasted text reduced to a plain number: digits, at most one '.', and a leading '-' when [signed].
     *
     * Only the first number in the text is read, so a unit or a fraction after it ("1,234 m3", "9 5/8") adds no
     * digits. With both '.' and ',' present the later one is the decimal mark ("1,234.5", "1.234,5"). Several
     * commas are grouping ("1,234,567"). A single comma is grouping only in the form the app itself displays
     * ("6,892"); otherwise it is a decimal comma ("12,5", "0,125"). Digits of other scripts are read as 0-9.
     */
    fun sanitize(raw: String, integer: Boolean = false, signed: Boolean = false): String {
        val token = TOKEN.find(ascii(raw))?.value ?: return ""
        val dot = token.lastIndexOf('.')
        val comma = token.lastIndexOf(',')
        val plain = when {
            comma < 0 -> token
            dot > comma -> token.replace(",", "")
            dot >= 0 -> token.replace(".", "").replace(',', '.')
            token.count { it == ',' } > 1 || ONE_GROUP.matches(token) -> token.replace(",", "")
            else -> token.replace(',', '.')
        }
        val sb = StringBuilder()
        var seenDot = false
        for (ch in plain) {
            when {
                ch in '0'..'9' -> sb.append(ch)
                ch == '.' && integer -> break
                ch == '.' && !seenDot -> { seenDot = true; sb.append(ch) }
                ch == '-' && signed && sb.isEmpty() -> sb.append(ch)
            }
            if (sb.length >= 14) break
        }
        return sb.toString()
    }

    /** Digits, separators and the minus sign of other keyboards as their ASCII forms. */
    private fun ascii(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            val digit = Character.digit(ch, 10)
            append(
                when {
                    digit >= 0 -> '0' + digit
                    ch == '\u2212' -> '-'
                    ch == '\u066B' -> '.'
                    ch == '\u066C' -> ','
                    else -> ch
                },
            )
        }
    }
}
