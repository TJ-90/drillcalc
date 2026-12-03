package com.drillcalc.core

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberInputTest {

    private fun read(text: String) = NumberInput.parse(text, signed = true)
    private fun key(previous: String, next: String) = NumberInput.edit(previous, next, signed = true)

    /** The app shows 6892 as "6,892"; that text coming back through the field must not become 6.892. */
    @Test
    fun groupedTextIsThousands() {
        assertEquals("6892", read("6,892"))
        assertEquals("1234.5", read("1,234.5"))
        assertEquals("-1234.5", read("-1,234.5"))
        assertEquals("1234567", read("1,234,567"))
        assertEquals("123456", read("1,23,456"))
        assertEquals("1234567.8", read("1,234,567.8"))
    }

    @Test
    fun aLoneCommaIsADecimalComma() {
        assertEquals("12.5", read("12,5"))
        assertEquals("1.5", read("1,5"))
        assertEquals("0.125", read("0,125"))
        assertEquals("-0.125", read("-0,125"))
    }

    @Test
    fun dotsAreGroupingOnlyInThreesBeforeADecimalComma() {
        assertEquals("1234.5", read("1.234,5"))
        assertEquals("12345.67", read("12.345,67"))
        assertEquals("10.5", read("10.5,"))
        assertEquals("1.2", read("1.2,"))
    }

    @Test
    fun onlyTheFirstNumberInPastedTextIsRead() {
        assertEquals("1234", read("1,234 psi"))
        assertEquals("1234", read("$1,234"))
        assertEquals("1234", read("1,234 m3"))
        assertEquals("1234.5", read("1,234.5 m3"))
        assertEquals("18", read("18 lb/100ft2"))
        assertEquals("18.625", read("18.625 in"))
        assertEquals("10.5", read("approx. 10.5"))
        assertEquals("-5", read("--5"))
    }

    @Test
    fun casingSizesWrittenAsFractions() {
        assertEquals("9.625", read("9 5/8"))
        assertEquals("5.5", read("5-1/2"))
        assertEquals("13.375", read("13 3/8 in"))
        assertEquals("0.875", read("7/8"))
        assertEquals("7", read("7"))
        assertEquals("-9.625", read("-9 5/8"))
        assertEquals("-0.5", read("-1/2"))
        assertEquals("9.625", NumberInput.parse("-9 5/8"))
    }

    /** A date is not a fraction; only its first number is read. */
    @Test
    fun aDateIsNotAFraction() {
        assertEquals("12", read("12/5/2026"))
        assertEquals("2", read("2/3.5"))
    }

    /** A key typed over a selected digit follows the same rules as a key typed at the caret. */
    @Test
    fun aKeyTypedOverASelection() {
        assertEquals("21.91827", key("21.91827", "21.918,7"))
        assertEquals("72.431", key("729431", "72,431"))
        assertEquals("36891", key("36891", "36x91"))
        assertEquals("7", key("15.5", "7"))
        assertEquals(".", key("15.5", ","))
        assertEquals("-", key("15.5", "-"))
        assertEquals("1.5", key("1.5", "1.5"))
        assertEquals("15", key("1.5", "15"))
    }

    @Test
    fun aDigitCannotGoInFrontOfTheMinusSign() {
        assertEquals("-4.7", key("-4.7", "1-4.7"))
        assertEquals("-14.7", key("-4.7", "-14.7"))
    }

    @Test
    fun spacesAndApostrophesBetweenThousands() {
        assertEquals("12500", read("12 500"))
        assertEquals("1234.5", read("1 234,5"))
        assertEquals("1234.5", read("1'234.5"))
    }

    @Test
    fun digitsOfOtherKeyboardsAreReadAsNumbers() {
        assertEquals("12.5", read("١٢٫٥"))
        assertEquals("1234", read("١٬٢٣٤"))
        assertEquals("42", read("４２"))
        assertEquals("12.5", read("１２．５"))
        assertEquals("-3", read("−3"))
    }

    @Test
    fun typingOneKeyAtATime() {
        assertEquals("1", key("", "1"))
        assertEquals("-", key("", "-"))
        assertEquals("-5", key("-", "-5"))
        assertEquals("-5", key("5", "-5"))
        assertEquals(".", key("", "."))
        assertEquals("12.", key("12", "12."))
        assertEquals("12.", key("12", "12,"))
        assertEquals("12.5", key("12.", "12.5"))
        assertEquals("1.", key("1", "1,"))
        assertEquals("1", key("12", "1"))
        assertEquals("", key("1", ""))
    }

    /** With 10.5 in the box, a comma must not turn it into 105. */
    @Test
    fun aKeyThatCannotExtendTheNumberChangesNothing() {
        assertEquals("10.5", key("10.5", "10.5,"))
        assertEquals("10.5", key("10.5", "10.5."))
        assertEquals("12.5", key("12.5", "1.2.5"))
        assertEquals("0.5", key("0.5", "0.5,"))
        assertEquals("125", key("125", "12 5"))
        assertEquals("125", key("125", "125x"))
        assertEquals("12", key("12", "1-2"))
        assertEquals("-5", key("-5", "--5"))
        assertEquals("125", NumberInput.edit("125", "12.5", integer = true))
        assertEquals("5", NumberInput.edit("5", "-5"))
    }

    /** Tapping a box hands back the grouped text it shows at rest; the number in it must not change. */
    @Test
    fun theGroupedTextShownAtRestReadsBackAsTheSameNumber() {
        assertEquals("6892", key("6892", "6,892"))
        assertEquals("-6892", key("-6892", "-6,892"))
        assertEquals("1234.5", key("1234.5", "1,234.5"))
        assertEquals("1234567.891", key("1234567.891", "1,234,567.891"))
        assertEquals("6892", NumberInput.edit("6892", "6,892", integer = true))
        assertEquals("0.00001234567891", key("0.00001234567891", "0.00001234567891"))
        assertEquals("12345.678", key("12345.678", "12,345.678"))
        assertEquals("999999.999", key("999999.999", "999,999.999"))
        assertEquals("1000000000", key("1000000000", "1,000,000,000"))
        assertEquals("0.001", key("0.001", "0.001"))
    }

    @Test
    fun pasteOverWhatIsThere() {
        assertEquals("1234.5", key("15.5", "1,234.5 psi"))
        assertEquals("9.625", key("", "9 5/8"))
        assertEquals("12", NumberInput.edit("", "12.5", integer = true))
    }

    /** A paste too long to be an entry is refused; cutting it short would give a number 100,000 times smaller. */
    @Test
    fun anOverLongPasteIsRefused() {
        assertEquals("15.5", key("15.5", "1234567890123456789"))
        assertEquals("12345678901234", key("1234567890123", "12345678901234"))
        assertEquals("12345678901234", key("12345678901234", "123456789012345"))
        assertEquals("0.0000123456789", key("0.00001234567891", "0.0000123456789"))
    }
}
