package com.drillcalc.core

import com.drillcalc.core.oracle.OldNumberText
import com.drillcalc.core.sheet.excelDecimal
import com.drillcalc.core.sheet.formatNumber
import com.drillcalc.core.sheet.generalText
import com.drillcalc.core.sheet.roundExcel
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import java.util.SplittableRandom
import kotlin.test.Test

/**
 * Dec, and the engine functions built on it, against the BigDecimal code they replaced: the same digits and
 * scale, the same text, the same double, bit for bit, on millions of numbers.
 */
class DecMatchesBigDecimalTest {

    private val modes = listOf(Rounding.UP to RoundingMode.UP, Rounding.HALF_UP to RoundingMode.HALF_UP, Rounding.FLOOR to RoundingMode.FLOOR)

    /** Every format a TEXT() formula in the workbook uses, then others the formatter accepts. */
    private val formats = listOf(
        "0.00", "00", "+0%;-0%;0%", "0", "0.###", "# ??/16", "+0.00;-0.00", "0.000", "0.0", "#,##0",
        "#,##0.00", "0.0%", "0%", "# ?/8", "0 ??/64", "?/4", "0.00\" m\"", "#,##0.###", "?.??", "0.0;(0.0)",
        "\"\$\"#,##0.00", "000.000", "#.#", ".00", "0.000000000000000", "#,##0.0;-#,##0.0;\"zero\"", "0%%",
    )

    private fun text(d: Dec) = "${if (d.negative) "-" else "+"}${d.digits}e${-d.scale}"
    private fun text(b: BigDecimal) = "${if (b.signum() < 0) "-" else "+"}${b.unscaledValue().abs()}e${-b.scale()}"
    private fun big(d: Dec) = BigDecimal(BigInteger(d.digits).let { if (d.negative) it.negate() else it }, d.scale)

    @Test
    fun engineFunctionsMatchTheirBigDecimalOriginalsOnRandomAndTargetedDoubles() {
        val started = System.nanoTime()
        val decimal = Tally("excelDecimal")
        val general = Tally("generalText")
        val round = Tally("roundExcel")
        val format = Tally("formatNumber")

        fun all(d: Double, digits: Iterable<Int>, modes: Iterable<Pair<Rounding, RoundingMode>>, fmts: Iterable<String>) {
            decimal.same({ "$d" }, { text(OldNumberText.excelDecimal(d)) }, { text(excelDecimal(d)) })
            general.same({ "$d" }, { OldNumberText.generalText(d) }, { generalText(d) })
            for (n in digits) for ((mine, java) in modes) {
                round.same({ "ROUND($d, $n, $java)" }, { OldNumberText.roundExcel(d, n, java) }, { roundExcel(d, n, mine) })
            }
            for (f in fmts) format.same({ "TEXT($d, $f)" }, { OldNumberText.formatNumber(d, f) }, { formatNumber(d, f) })
        }

        val roundModes = modes.take(2)
        TARGETED_DOUBLES.forEach { all(it, -6..15, roundModes, formats) }
        forEachChunk { _, r ->
            repeat(RANDOM_DOUBLES / 64) {
                val d = r.nextFiniteDouble()
                all(d, List(2) { r.nextInt(-6, 16) }, listOf(roundModes[r.nextInt(2)]), List(2) { formats[r.nextInt(formats.size)] })
            }
        }
        listOf(decimal, general, round, format).forEach { it.assertNone(started) }
    }

    /** A random decimal: up to [maxDigits] digits (leading zeros allowed), a scale in [scales], either sign. */
    private fun SplittableRandom.nextDec(maxDigits: Int = 30, scales: IntRange = -20..40): Dec {
        val digits = buildString { repeat(nextInt(1, maxDigits + 1)) { append('0' + nextInt(10)) } }
        val zeros = if (nextInt(4) == 0) "0".repeat(nextInt(1, 8)) else ""
        return Dec.of(nextBoolean(), digits + zeros, nextInt(scales.first, scales.last + 1))
    }

    @Test
    fun decimalArithmeticMatchesBigDecimal() {
        val started = System.nanoTime()
        val t = Tally("Dec arithmetic")
        forEachChunk { _, r ->
            repeat(1_000_000 / 64) {
                val a = r.nextDec()
                val b = r.nextDec()
                val ba = big(a)
                val bb = big(b)
                val p = r.nextInt(0, 33)
                val n = r.nextInt(-25, 46)
                val k = when (r.nextInt(8)) {
                    0 -> Int.MIN_VALUE
                    1 -> Int.MAX_VALUE
                    else -> r.nextInt(-100_000, 100_000)
                }
                val (mine, java) = modes[r.nextInt(3)]
                t.same({ "$ba round $p $java" }, { text(ba.round(MathContext(p, java))) }, { text(a.round(p, mine)) })
                t.same({ "$ba setScale $n $java" }, { text(ba.setScale(n, java)) }, { text(a.setScale(n, mine)) })
                t.same({ "$ba strip" }, { text(ba.stripTrailingZeros()) }, { text(a.stripTrailingZeros()) })
                t.same({ "$ba movePointRight ${n / 3}" }, { text(ba.movePointRight(n / 3)) }, { text(a.movePointRight(n / 3)) })
                t.same({ "$ba plain" }, { ba.toPlainString() }, { a.toPlainString() })
                t.same({ "$ba integer" }, { ba.toBigInteger().toString() }, { a.integerText() })
                t.same({ "$ba intValue" }, { ba.toInt() }, { a.intValue() })
                t.same({ "$ba + $bb" }, { text(ba.add(bb)) }, { text(a + b) })
                t.same({ "$ba - $bb" }, { text(ba.subtract(bb)) }, { text(a - b) })
                t.same({ "$ba * $k" }, { text(ba.multiply(BigDecimal(k))) }, { text(a * k) })
                t.same({ "$ba / $bb at ${p % 11} $java" }, { text(ba.divide(bb, p % 11, java)) }, { text(a.divide(b, p % 11, mine)) })
                t.same({ "$ba toDouble" }, { ba.toDouble() }, { a.toDouble() })
            }
        }
        t.assertNone(started)
    }

    @Test
    fun theNearestDoubleIsBigDecimals() {
        val started = System.nanoTime()
        val t = Tally("Dec.toDouble")
        forEachChunk { _, r ->
            repeat(RANDOM_DOUBLES / 64) {
                // Any size a double reaches and some beyond: the value lies in [10^e10, 10^(e10 + 1)).
                val digits = r.nextInt(1, 41)
                val e10 = r.nextInt(-345, 316)
                val a = Dec.of(r.nextBoolean(), buildString { append('1' + r.nextInt(9)); repeat(digits - 1) { append('0' + r.nextInt(10)) } }, digits - 1 - e10)
                t.same({ "${big(a)}" }, { big(a).toDouble() }, { a.toDouble() })

                // Halfway between a double and the next one up, and a hair either side: where ties-to-even decides.
                val d = Math.abs(r.nextFiniteDouble())
                val half = BigDecimal(d).add(BigDecimal(Math.ulp(d)).divide(BigDecimal(2)))
                val hair = BigDecimal.ONE.movePointLeft(half.scale() + 5)
                for (x in listOf(half, half.add(hair), half.subtract(hair), half.negate())) {
                    val dec = Dec.of(x.signum() < 0, x.unscaledValue().abs().toString(), x.scale())
                    t.same({ "$x" }, { x.toDouble() }, { dec.toDouble() })
                }
            }
        }
        t.assertNone(started)
    }

    @Test
    fun theExactValueOfADoubleIsBigDecimals() {
        val started = System.nanoTime()
        val t = Tally("Dec.exact")
        TARGETED_DOUBLES.forEach { d -> t.same({ "$d" }, { text(BigDecimal(d)) }, { text(Dec.exact(d)) }) }
        forEachChunk { _, r ->
            repeat(RANDOM_DOUBLES / 64) {
                val d = r.nextFiniteDouble()
                t.same({ "$d" }, { text(BigDecimal(d)) }, { text(Dec.exact(d)) })
            }
        }
        for (d in listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            t.same({ "$d" }, { BigDecimal(d) }, { Dec.exact(d) })
        }
        t.assertNone(started)
    }
}
