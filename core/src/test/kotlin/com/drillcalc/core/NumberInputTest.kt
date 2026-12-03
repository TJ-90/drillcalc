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
    }

    @Test
    fun aLoneCommaIsADecimalComma() {
        assertEquals("12.5", read("12,5"))
        assertEquals("1.5", read("1,5"))
        assertEquals("0.125", read("0,125"))
        assertEquals("-0.125", read("-0,125"))
    }

    @Test
    fun unitsAndCurrencyAroundAPastedNumberAreDropped() {
        assertEquals("1234", read("1,234 psi"))
        assertEquals("1234", read("$1,234"))
        assertEquals("18.625", read("18.625 in"))
    }

    @Test
    fun plainTypingIsUntouched() {
        assertEquals("18.625", read("18.625"))
        assertEquals("", read(""))
        assertEquals("12.", read("12."))
        assertEquals("-3", read("\u22123"))
    }

    @Test
    fun signAndDecimalsFollowTheFieldKind() {
        assertEquals("3", NumberInput.sanitize("-3"))
        assertEquals("125", NumberInput.sanitize("12.5", integer = true))
    }
}
