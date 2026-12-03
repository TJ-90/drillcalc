package com.drillcalc.core

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberInputTest {

    private fun read(text: String) = NumberInput.sanitize(text, signed = true)

    /** The app shows 6892 as "6,892"; that text coming back through the field must not become 6.892. */
    @Test
    fun groupedTextIsThousands() {
        assertEquals("6892", read("6,892"))
        assertEquals("1234.5", read("1,234.5"))
        assertEquals("-1234.5", read("-1,234.5"))
        assertEquals("1234567", read("1,234,567"))
        assertEquals("123456", read("1,23,456"))
    }

    @Test
    fun aLoneCommaIsADecimalComma() {
        assertEquals("12.5", read("12,5"))
        assertEquals("1.5", read("1,5"))
        assertEquals("0.125", read("0,125"))
        assertEquals("-0.125", read("-0,125"))
    }

    @Test
    fun withBothSeparatorsTheLaterOneIsTheDecimalMark() {
        assertEquals("1234.5", read("1.234,5"))
        assertEquals("12345.67", read("12.345,67"))
        assertEquals("1234567.8", read("1,234,567.8"))
    }

    @Test
    fun onlyTheFirstNumberInPastedTextIsRead() {
        assertEquals("1234", read("1,234 psi"))
        assertEquals("1234", read("$1,234"))
        assertEquals("1234", read("1,234 m3"))
        assertEquals("1234.5", read("1,234.5 m3"))
        assertEquals("18", read("18 lb/100ft2"))
        assertEquals("9", read("9 5/8"))
        assertEquals("5", read("5-1/2"))
        assertEquals("18.625", read("18.625 in"))
    }

    @Test
    fun typingOneKeyAtATime() {
        assertEquals("", read(""))
        assertEquals("-", read("-"))
        assertEquals("12.", read("12."))
        assertEquals("12.", read("12,"))
        assertEquals("18.625", read("18.625"))
        assertEquals("-3", read("\u22123"))
        assertEquals("1.2", read("1.2."))
    }

    @Test
    fun digitsOfOtherKeyboardsAreReadAsNumbers() {
        assertEquals("12.5", read("\u0661\u0662\u066B\u0665"))
        assertEquals("1234", read("\u0661\u066C\u0662\u0663\u0664"))
        assertEquals("42", read("\uFF14\uFF12"))
    }

    @Test
    fun signAndDecimalsFollowTheFieldKind() {
        assertEquals("3", NumberInput.sanitize("-3"))
        assertEquals("12", NumberInput.sanitize("12.5", integer = true))
    }

    @Test
    fun longInputStopsAtFourteenCharacters() {
        assertEquals("12345678901234", read("1234567890123456789"))
    }
}
