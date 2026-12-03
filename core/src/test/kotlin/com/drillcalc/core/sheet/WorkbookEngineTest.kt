package com.drillcalc.core.sheet

import com.drillcalc.core.sheet.CellValue.Blank
import com.drillcalc.core.sheet.CellValue.Bool
import com.drillcalc.core.sheet.CellValue.Err
import com.drillcalc.core.sheet.CellValue.Num
import com.drillcalc.core.sheet.CellValue.Text
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs

/** What the engine does once a user edits inputs: behaviour the workbook's saved values do not exercise. */
class WorkbookEngineTest {

    private val wb = Workbook.bundled()

    private fun ref(sheet: String, addr: String) = CellRef(sheet, addr)

    private fun assertNum(expected: Double, actual: CellValue) {
        val v = (actual as? Num)?.v ?: throw AssertionError("expected $expected, got $actual")
        if (abs(v - expected) > 1e-9 * maxOf(1.0, abs(expected))) throw AssertionError("expected $expected, got $v")
    }

    // ---- the bundled workbook, driven through inputs ----

    @Test
    fun inputEditRecalculatesDependentsAcrossSheets() {
        // Kick Tolerance: C9 ='INPUT DATA'!D10 (shoe TVD), H5 =(C6-C5)*0.052*C9 (MAASP), C6 = 16.5, C5 = 15.5
        val calc = wb.calc(mapOf(ref("INPUT DATA", "D10") to Num(6000.0)))
        assertNum(6000.0, calc.value("Kick Tolerance", "C9"))
        assertNum((16.5 - 15.5) * 0.052 * 6000, calc.value("Kick Tolerance", "H5"))
        assertNum((16.5 - 15.5) * 0.052 * 5778, wb.calc().value("Kick Tolerance", "H5"))     // another Calc keeps the saved input
    }

    @Test
    fun inputOnAFormulaCellReplacesTheFormula() {
        val calc = wb.calc(mapOf(ref("Kick Tolerance", "C9") to Num(6000.0), ref("INPUT DATA", "D10") to Num(1.0)))
        assertNum(6000.0, calc.value("Kick Tolerance", "C9"))
        assertNum((16.5 - 15.5) * 0.052 * 6000, calc.value("Kick Tolerance", "H5"))
    }

    @Test
    fun divisionByZeroPropagatesToDependents() {
        // Influx Analysis: C9 ='INPUT DATA'!D5, H6 =H5/(0.052*C9), C20 =C15-H6, C19 =IF(H6<=C15,"YES - SAFE",...)
        val calc = wb.calc(mapOf(ref("INPUT DATA", "D5") to Num(0.0)))
        assertEquals(Err("#DIV/0!"), calc.value("Influx Analysis", "H6"))
        assertEquals(Err("#DIV/0!"), calc.value("Influx Analysis", "C20"))
        assertEquals(Err("#DIV/0!"), calc.value("Influx Analysis", "C19"))
    }

    @Test
    fun iferrorCatchesDivisionByZero() {
        // Ver KILL SHEET: E18 ='INPUT DATA'!$R$18 (a formula, overridden here), I23 =IFERROR(G23/$E$18,0)
        val calc = wb.calc(mapOf(ref("INPUT DATA", "R18") to Num(0.0)))
        assertNum(0.0, calc.value("Ver KILL SHEET", "E18"))
        assertNum(0.0, calc.value("Ver KILL SHEET", "I23"))
        assertNotEquals(Num(0.0), wb.calc().value("Ver KILL SHEET", "I23"))
    }

    @Test
    fun numericTextInInputCountsAsTheNumber() {
        // Kick Tolerance H8 =C5*0.052*C9 with C9 = 5778
        assertNum(15.5 * 0.052 * 5778, wb.calc(mapOf(ref("Kick Tolerance", "C5") to Text("15.5"))).value("Kick Tolerance", "H8"))
        assertNum(16.0 * 0.052 * 5778, wb.calc(mapOf(ref("Kick Tolerance", "C5") to Text(" 16 "))).value("Kick Tolerance", "H8"))
    }

    @Test
    fun nonNumericTextInInputIsValueErrorUntilAGuardCatchesIt() {
        // H14 =IF((0.052*C5-C16)>0, (H7-H8)/(0.052*C5-C16), "ERR"), H15 =IF(ISNUMBER(H14), H14*H10, "ERR")
        val calc = wb.calc(mapOf(ref("Kick Tolerance", "C5") to Text("abc")))
        assertEquals(Err("#VALUE!"), calc.value("Kick Tolerance", "H8"))
        assertEquals(Err("#VALUE!"), calc.value("Kick Tolerance", "H14"))
        assertEquals(Text("ERR"), calc.value("Kick Tolerance", "H15"))
    }

    @Test
    fun clearedInputCountsAsZero() {
        val calc = wb.calc(mapOf(ref("Kick Tolerance", "C5") to Blank))
        assertNum(0.0, calc.value("Kick Tolerance", "H8"))
        assertNum(16.5 * 0.052 * 5778, calc.value("Kick Tolerance", "H5"))
    }

    @Test
    fun unitTextComparesWithoutCase() {
        // Mud Engg Calc converts when $B$3="m3"; "M3" must behave the same, "bbls" differently
        val sheet = "Mud Engg Calc"
        val m3 = wb.calc(mapOf(ref(sheet, "B3") to Text("m3")))
        val upper = wb.calc(mapOf(ref(sheet, "B3") to Text("M3")))
        val bbls = wb.calc(mapOf(ref(sheet, "B3") to Text("bbls")))
        val cells = wb.formulaCells(sheet).toList()
        fun numbers(c: Calc) = cells.map { c.value(sheet, it) as? Num }        // label cells echo the unit text itself
        assertEquals(numbers(m3), numbers(upper))
        assertNotEquals(numbers(m3), numbers(bbls))
    }

    @Test
    fun nowReadsTheInjectedClock() {
        val clock = Clock.fixed(Instant.parse("2026-12-01T04:54:00Z"), ZoneOffset.UTC)
        // Excel serial: days since 1899-12-30, plus the fraction of the day
        assertNum(46357 + (4 * 3600 + 54 * 60) / 86400.0, wb.calc(clock = clock).value("Wiper plug Cementation", "Q1"))
    }

    // ---- small workbooks for what the bundled one cannot show ----

    /** One sheet "S"; a String starting with "=" is a formula, anything else a constant. */
    private fun sheet(vararg cells: Pair<String, Any>): Workbook {
        val sheet = buildJsonObject {
            put("name", "S")
            put("v", JsonObject(cells.filter { (_, v) -> !(v is String && v.startsWith("=")) }.associate { (a, v) ->
                a to when (v) {
                    is Number -> JsonPrimitive(v)
                    is Boolean -> JsonPrimitive(v)
                    else -> JsonPrimitive(v.toString())
                }
            }))
            put("f", JsonObject(cells.filter { (_, v) -> v is String && v.startsWith("=") }.associate { (a, v) -> a to JsonPrimitive((v as String).drop(1)) }))
            put("a", JsonObject(emptyMap()))
        }.toString()
        val index = """{"sheets":[{"name":"S","slug":"s","visible":true}],"names":{}}"""
        return Workbook { name -> if (name == "index.json") index else sheet }
    }

    @Test
    fun circularReferenceIsAnErrorNotACrash() {
        val calc = sheet("A1" to "=B1+1", "B1" to "=A1+1", "C1" to "=C1*2", "D1" to "=5").calc()
        assertEquals(Err("#CIRC!"), calc.value("S", "A1"))
        assertEquals(Err("#CIRC!"), calc.value("S", "B1"))
        assertEquals(Err("#CIRC!"), calc.value("S", "C1"))
        assertNum(5.0, calc.value("S", "D1"))
    }

    @Test
    fun aCycleOnlyInBranchesNotTakenIsNotAnError() {
        // A1 and B1 reference each other, but only through IF branches that are not taken
        val calc = sheet("C1" to 0, "A1" to "=IF(C1=1,B1,10)", "B1" to "=IF(C1=1,5,A1+1)").calc()
        assertNum(10.0, calc.value("S", "A1"))
        assertNum(11.0, calc.value("S", "B1"))
    }

    @Test
    fun longChainsDoNotOverflowTheStack() {
        val n = 50_000
        val cells = arrayOf<Pair<String, Any>>("A1" to 1) + (2..n).map { "A$it" to "=A${it - 1}+1" }
        assertNum(n.toDouble(), sheet(*cells).calc().value("S", "A$n"))
    }

    @Test
    fun excelSemantics() {
        val cases = listOf(
            "=0.1+0.2=0.3" to Bool(true),                    // numbers equal to 15 digits compare equal
            "=\"abc\"=\"ABC\"" to Bool(true),                 // text compares without case
            "=\"a\"<\"B\"" to Bool(true),
            "=1<\"a\"" to Bool(true),                         // numbers sort before text
            "=-2^2" to Num(4.0),                              // negation binds tighter than ^
            "=2^3^2" to Num(64.0),                            // ^ is left-associative
            "=ROUND(2.5,0)" to Num(3.0),                      // halves round away from zero
            "=ROUND(-2.5,0)" to Num(-3.0),
            "=ROUND(1.005,2)" to Num(1.01),                   // on the 15-digit decimal, not the binary 1.00499...
            "=ROUNDUP(-3.2,0)" to Num(-4.0),
            "=\"12\"+1" to Num(13.0),
            "=\"abc\"+1" to Err("#VALUE!"),
            "=Z99+1" to Num(1.0),                             // an empty cell is 0 in arithmetic
            "=Z99&\"x\"" to Text("x"),                        // and "" in text
            "=Z99=\"\"" to Bool(true),
            "=Z99=0" to Bool(true),
            "=Z99" to Num(0.0),                               // a formula showing an empty cell shows 0
            "=1/0" to Err("#DIV/0!"),
            "=IFERROR(1/0,7)" to Num(7.0),
            "=IF(\"abc\",1,2)" to Err("#VALUE!"),
            "=1/3&\"\"" to Text("0.333333333333333"),        // 15 significant digits
            "=TEXT(2,\"0.###\")" to Text("2."),
            "=TEXT(1234.5,\"#,##0\")" to Text("1,235"),
            "=TEXT(-0.05,\"+0%;-0%;0%\")" to Text("-5%"),
            "=MOD(-3,2)" to Num(1.0),                         // result takes the divisor's sign
            "=INT(-0.5)" to Num(-1.0),
            "=MATCH(2.5,{1,2,3},1)" to Num(2.0),
            "=MATCH(\"B\",{\"a\",\"b\",\"c\"},0)" to Num(2.0),
            "=LOOKUP(2,1/({1;\"\";3}<>\"\"),{10;20;30})" to Num(30.0),   // last non-empty entry
            "=SUMPRODUCT(({1;2;3}>1)*{10;20;30})" to Num(50.0),
            "=AND(TRUE,Z99)" to Bool(true),                   // empty cells are skipped
            "=SUM(C1,5)" to Num(5.0),                         // text in a referenced cell is skipped
            "=AVERAGE(Z98:Z99)" to Err("#DIV/0!"),
            "=VALUE(\"1,234.5\")" to Num(1234.5),
            "=VALUE(\"50%\")" to Num(0.5),
            "=ISNUMBER(\"1\")" to Bool(false),
            "=N(\"1\")" to Num(0.0),
            "=MID(\"abcdef\",3,2)" to Text("cd"),
            "=TRIM(\"  a   b \")" to Text("a b"),
            "=SUBSTITUTE(\"a-b-c\",\"-\",\" \")" to Text("a b c"),
            "=VLOOKUP(\"b\",{\"a\",1;\"b\",2},2,FALSE)" to Num(2.0),
            "=INDEX({1,2;3,4},2,1)" to Num(3.0),
            "=SMALL({3,1,2},2)" to Num(2.0),
            "=MEDIAN(1,2,3,4)" to Num(2.5),
        )
        val cells = cases.mapIndexed { i, (formula, _) -> "F${i + 1}" to formula }
        val calc = sheet("A1" to 1, "A2" to 2, "A3" to 3, "C1" to "abc", "E2" to "=A1:A3*10", "E5" to "=A1:A3*10", *cells.toTypedArray()).calc()
        val wrong = cases.mapIndexedNotNull { i, (formula, want) ->
            val got = calc.value("S", "F${i + 1}")
            val same = if (want is Num && got is Num) abs(want.v - got.v) <= 1e-12 * maxOf(1.0, abs(want.v)) else want == got
            if (same) null else "$formula: expected $want, got $got"
        }
        assertEquals(emptyList<String>(), wrong)
        assertNum(20.0, calc.value("S", "E2"))                     // a range in a single-value context takes the formula's row
        assertEquals(Err("#VALUE!"), calc.value("S", "E5"))        // and is #VALUE! outside it
    }
}
