package com.drillcalc.core.spec

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.Workbook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PicksTest {

    private fun n(v: Double) = CellValue.Num(v)
    private fun t(s: String) = CellValue.Text(s)

    /** Rows: (size, rating) = A1 A2 B1 B3 C1, entries 10..14. */
    private val table = PickTable(
        values = listOf(n(10.0), n(11.0), n(12.0), n(13.0), n(14.0)),
        by = listOf(
            listOf(t("A"), t("A"), t("B"), t("B"), t("C")),
            listOf(n(1.0), n(2.0), n(1.0), n(3.0), n(1.0)),
        ),
    )

    private fun valueOf(row: Int?) = row?.let { (table.valueAt(it) as CellValue.Num).v }

    @Test
    fun theCurrentRowIsTheFirstOneWhoseEntryEqualsTheCell() {
        assertEquals(2, table.rowOf(n(12.0)))
        assertNull(table.rowOf(n(99.0)))
        assertNull(table.rowOf(CellValue.Blank))
        assertNull(table.rowOf(null))
        val dup = PickTable(listOf(n(5.0), n(5.0)), listOf(listOf(t("x"), t("y"))))
        assertEquals(0, dup.rowOf(n(5.0)))
    }

    @Test
    fun aNumberAndTheSameNumberTypedAsTextAreOneEntry() {
        val textual = PickTable(listOf(t("29"), t("30")), listOf(listOf(t("2000"), n(3000.0))))
        assertEquals(0, textual.rowOf(n(29.0)))
        assertEquals(1, textual.rowOf(t(" 30 ")))
        // Listed once, as the first row writes it.
        assertEquals(listOf(t("2000")), PickTable(listOf(n(1.0), n(2.0)), listOf(listOf(t("2000"), n(2000.0)))).options(0, listOf(null)))
    }

    @Test
    fun eachPickerListsTheDistinctEntriesLeftByTheOnesBeforeIt() {
        assertEquals(listOf(t("A"), t("B"), t("C")), table.options(0, listOf(null, null)))
        assertEquals(listOf(n(1.0), n(2.0)), table.options(1, listOf(t("A"), null)))
        assertEquals(listOf(n(1.0), n(3.0)), table.options(1, listOf(t("B"), null)))
        assertEquals(listOf(n(1.0)), table.options(1, listOf(t("C"), null)))
    }

    @Test
    fun changingAnEarlierPickerKeepsALaterChoiceThatIsStillOnOffer() {
        val fromA1 = table.choicesOf(0)
        assertEquals(14.0, valueOf(table.select(0, t("C"), fromA1))!!, 0.0)        // rating 1 exists for C
        val fromB3 = table.choicesOf(3)
        assertEquals(10.0, valueOf(table.select(0, t("A"), fromB3))!!, 0.0)        // 3 is not offered for A: first, 1
        val fromA2 = table.choicesOf(1)
        assertEquals(12.0, valueOf(table.select(0, t("B"), fromA2))!!, 0.0)        // 2 is not offered for B: first, 1
    }

    @Test
    fun changingTheLastPickerPicksTheRowOfThatCombination() {
        assertEquals(13.0, valueOf(table.select(1, n(3.0), table.choicesOf(2)))!!, 0.0)
        assertEquals(11.0, valueOf(table.select(1, n(2.0), table.choicesOf(0)))!!, 0.0)
    }

    @Test
    fun withNoCurrentRowAnyPickerStillGivesARow() {
        val none = table.choicesOf(null)
        assertEquals(listOf(null, null), none)
        assertEquals(12.0, valueOf(table.select(0, t("B"), none))!!, 0.0)
    }

    @Test
    fun aChoiceThatIsNotOnOfferChangesNothing() {
        assertNull(table.select(0, t("Z"), table.choicesOf(0)))
        assertNull(table.select(1, n(3.0), table.choicesOf(0)))      // 3 is not offered for A
    }

    @Test
    fun theSameCombinationTwiceTakesTheFirstRow() {
        val dup = PickTable(listOf(n(1.0), n(2.0)), listOf(listOf(t("A"), t("A"))))
        assertEquals(0, dup.select(0, t("A"), dup.choicesOf(1)))
    }

    @Test
    fun rowsWithABlankCellAreIgnored() {
        val gaps = PickTable(
            values = listOf(n(1.0), n(2.0), n(3.0), CellValue.Blank),
            by = listOf(
                listOf(t("A"), CellValue.Blank, t("B"), t("C")),
                listOf(n(1.0), n(2.0), CellValue.Text(""), n(3.0)),
            ),
        )
        assertEquals(listOf(t("A")), gaps.options(0, listOf(null, null)))
    }

    @Test
    fun rangesOfDifferentLengthAreCutToTheShortest() {
        val short = PickTable(listOf(n(1.0), n(2.0), n(3.0)), listOf(listOf(t("A"), t("B"))))
        assertEquals(listOf(t("A"), t("B")), short.options(0, listOf(null)))
    }

    // ---- the flange table of the real workbook ----

    private val wb = Workbook.bundled()
    private val calc = wb.calc()

    private val flange = SheetSpecs.parse(
        """{"sheet": "Kick Tolerance", "id": "k", "title": "K", "blurb": "b", "group": "Tools & reference",
            "sections": [{"items": [{"type": "pick", "cell": "Sheet1!B69", "label": "Flange", "value": "Sheet1!A2:A66",
              "by": [{"label": "Flange size", "range": "Sheet1!X2:X66", "unit": "in"}, {"label": "Pressure rating", "range": "Sheet1!D2:D66", "unit": "psi"}]}]}]}""",
    )
    private val pick = flange.sections.single().items.single() as Pick
    private val values = flange.cells().associateWith { calc.value(it) }
    private val real = flange.pickTable(pick, values)

    @Test
    fun theFlangeTableAndItsCellAreEvaluatedWithTheSpec() {
        val cells = flange.cells()
        assertTrue(CellRef("Sheet1", "B69") in cells)
        assertTrue(CellRef("Sheet1", "A66") in cells && CellRef("Sheet1", "X2") in cells && CellRef("Sheet1", "D66") in cells)
        assertEquals(65, real.values.size)
        assertEquals((1..65).map { it.toDouble() }, real.values.map { (it as CellValue.Num).v })
    }

    @Test
    fun theCellsFlangeIsFoundAndItsPickersShowItsSizeAndRating() {
        val row = real.rowOf(calc.value(CellRef("Sheet1", "B69")))
        assertNotNull(row)
        val shown = real.choicesOf(row)
        assertEquals(values[CellRef("Sheet1", "X${row!! + 2}")], shown[0])
        assertEquals(values[CellRef("Sheet1", "D${row + 2}")], shown[1])
    }

    @Test
    fun everyListedFlangeCanBeReachedBySizeThenRating() {
        for (row in 0 until real.values.size) {
            val c = real.choicesOf(row)
            if (c.any { it == null || it == CellValue.Blank }) continue
            // Opening the size picker offers this flange's size; choosing it and then its rating lands on the first flange having both.
            assertTrue("size at row $row", real.options(0, c).any { it == c[0] })
            val sized = real.select(0, c[0]!!, c)
            assertNotNull(sized)
            assertEquals(c[0], real.choicesOf(sized)[0])
            val landed = real.select(1, c[1]!!, real.choicesOf(sized))
            assertNotNull("rating at row $row", landed)
            assertEquals(c, real.choicesOf(landed))
            assertTrue(landed!! <= row)       // the first flange with that size and rating
        }
    }

    @Test
    fun changingTheSizeAlwaysLeavesARatingThatSizeOffers() {
        val sizes = real.options(0, listOf(null, null))
        assertTrue(sizes.isNotEmpty())
        var choices = real.choicesOf(real.rowOf(calc.value(CellRef("Sheet1", "B69"))))
        for (size in sizes) {
            val row = real.select(0, size, choices)
            assertNotNull(row)
            choices = real.choicesOf(row)
            assertEquals(size, choices[0])
            assertTrue(real.options(1, choices).any { it == choices[1] })
        }
    }

    @Test
    fun choosingTheSizeThenTheRatingGivesTheFlangeTheSlideRuleReads() {
        val start = real.choicesOf(real.rowOf(calc.value(CellRef("Sheet1", "B69"))))
        val sized = real.select(0, t("21.1/4"), start)
        val row = real.select(1, n(5000.0), real.choicesOf(sized))
        assertEquals(62.0, (real.valueAt(row!!) as CellValue.Num).v, 0.0)
        val chosen = wb.calc(mapOf(CellRef("Sheet1", "B69") to real.valueAt(row)))
        assertEquals(345.0, (chosen.value(CellRef("Flange-Slide rule", "D4")) as CellValue.Num).v, 0.0)
    }

    @Test
    fun aNineInchFlangeComesInTheseRatings() {
        val ratings = real.options(1, listOf(n(9.0), null)).map { (it as CellValue.Num).v }
        assertEquals(listOf(2000.0, 3000.0, 5000.0, 10000.0, 15000.0), ratings)
    }

    @Test
    fun theSizeMenuReadsSmallestFirst() {
        val sizes = real.options(0, listOf(null, null)).map { optionNumber(it)!! }
        assertEquals(sizes.sorted(), sizes)
        val text = real.options(0, listOf(null, null)).map { it.display() }
        assertTrue(text.indexOf("3.1/16") < text.indexOf("3.1/8"))
        assertTrue(text.indexOf("20.3/4") < text.indexOf("21.1/4"))
    }

    private fun CellValue.display() = (this as? CellValue.Text)?.s ?: (this as CellValue.Num).v.toString().removeSuffix(".0")

    @Test
    fun optionsAreOrderedByWhatTheyMeanWhenEveryOneIsANumber() {
        fun order(vararg o: CellValue) = orderByMeaning(o.toList()).map { it.display() }
        // 7.1/16 is 7 + 1/16, as the slide rule writes it; plain numbers and numbers typed as text mix freely.
        assertEquals(listOf("3.1/16", "3.1/8", "7.1/16", "9", "11", "13.5/8", "20.3/4", "21.1/4"), order(t("3.1/8"), t("21.1/4"), t("3.1/16"), n(11.0), t("20.3/4"), t("7.1/16"), n(9.0), t("13.5/8")))
        assertEquals(listOf("2000", "3000", "10000", "15000"), order(n(10000.0), t("2000"), n(15000.0), n(3000.0)))
        // One entry that is no number leaves the table's order alone, and so does an empty list.
        assertEquals(listOf("B", "A", "10"), order(t("B"), t("A"), n(10.0)))
        assertEquals(listOf("2.x/4", "1"), order(t("2.x/4"), n(1.0)))
        assertEquals(emptyList<String>(), order())
        // A fraction over zero is no number.
        assertEquals(listOf("5.1/0", "1"), order(t("5.1/0"), n(1.0)))
    }

    @Test
    fun aReportShowsTheChosenValuesAsInputs() {
        val source = ReportSource(
            values, emptyMap(), values.mapValues { null }, { false },
            { v, _, _ -> v.toString() }, { v, kind -> "$kind:${(v as? CellValue.Num)?.v ?: (v as? CellValue.Text)?.s}" },
        )
        val report = Reports.build(flange, source, "K", "Well 1", "now")
        val block = report.sections.single().blocks.single() as ReportBlock.Rows
        assertEquals("Flange", block.title)
        assertEquals(listOf("Flange size", "Pressure rating"), block.rows.map { it.label })
        assertEquals(listOf("in", "psi"), block.rows.map { it.unit })
        assertTrue(block.rows.all { it.input })
        val row = real.rowOf(calc.value(CellRef("Sheet1", "B69")))!!
        assertEquals(real.choicesOf(row).map { v -> "${if (v is CellValue.Num) "number" else "choice"}:${(v as? CellValue.Num)?.v ?: (v as? CellValue.Text)?.s}" }, block.rows.map { it.value })
    }

    @Test
    fun aPickItemParsesAndNeedsAtLeastOneColumn() {
        assertEquals(2, pick.by.size)
        assertEquals("Sheet1!B69", pick.cell)
        assertTrue(runCatching { SheetSpecs.parse(flange.let { """{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Tools & reference", "sections": [{"items": [{"type": "pick", "cell": "B1", "label": "x", "value": "A1:A3", "by": []}]}]}""" }) }.isFailure)
    }

    @Test
    fun quotedSheetNamesInCellsAndRangesAreUnquoted() {
        val s = SheetSpecs.parse("""{"sheet": "S", "id": "s", "title": "S", "blurb": "b", "group": "Tools & reference", "sections": []}""")
        assertEquals(CellRef("INPUT DATA", "D3"), s.ref("'INPUT DATA'!D3"))
        assertEquals(listOf(CellRef("INPUT DATA", "D3"), CellRef("INPUT DATA", "D4")), s.range("'INPUT DATA'!D3:D4"))
        assertEquals(CellRef("S", "A1"), s.ref("A1"))
    }
}
