package com.drillcalc.core

/** Reading numbers as people type or paste them into an input box. */
object NumberInput {

    private val GROUPED = Regex("""-?[1-9]\d{0,2}(,\d{3})+(\.\d*)?""")

    /**
     * Typed or pasted text reduced to a plain number: digits, at most one '.', and a leading '-' when [signed].
     * A comma is a thousands separator when the text is grouped the way the app displays numbers ("6,892",
     * "1,234.5"); otherwise it is read as a decimal comma ("12,5", "0,125"). Units or currency around the number
     * are dropped first, so they cannot change how its commas are read.
     */
    fun sanitize(raw: String, integer: Boolean = false, signed: Boolean = false): String {
        val text = raw.replace('\u2212', '-').filter { it.isDigit() || it == ',' || it == '.' || it == '-' }
        val plain = if (GROUPED.matches(text) || ('.' in text && ',' in text)) text.replace(",", "") else text.replace(',', '.')
        val sb = StringBuilder()
        var dot = false
        for (ch in plain) {
            when {
                ch.isDigit() -> sb.append(ch)
                ch == '.' && !integer && !dot -> { dot = true; sb.append(ch) }
                ch == '-' && signed && sb.isEmpty() -> sb.append(ch)
            }
            if (sb.length >= 14) break
        }
        return sb.toString()
    }
}
