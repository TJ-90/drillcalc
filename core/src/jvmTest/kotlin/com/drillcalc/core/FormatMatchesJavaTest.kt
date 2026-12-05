package com.drillcalc.core

import com.drillcalc.core.oracle.OldExcelTime
import com.drillcalc.core.oracle.OldFormat
import com.drillcalc.core.oracle.OldNumberInput
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.SplittableRandom
import kotlin.test.Test
import kotlin.test.assertTrue

/** NumberFormat, NumberInput, ExcelTime and the clock against the Java the app and engine used until now. */
class FormatMatchesJavaTest {

    @Test
    fun fixedIsStringFormatAndSignificantIsBigDecimal() {
        val started = System.nanoTime()
        val fixed = Tally("NumberFormat.fixed")
        val significant = Tally("NumberFormat.significant")

        fun check(v: Double, decimals: Iterable<Int>, digits: Iterable<Int>) {
            for (n in decimals) for (grouping in listOf(false, true)) {
                fixed.same({ "$v %.${n}f grouping=$grouping" }, { OldFormat.fixed(v, n, grouping) }, { NumberFormat.fixed(v, n, grouping) })
            }
            for (n in digits) significant.same({ "$v to $n digits" }, { OldFormat.significant(v, n) }, { NumberFormat.significant(v, n) })
        }

        (TARGETED_DOUBLES + listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY))
            .forEach { check(it, 0..17, 0..20) }
        forEachChunk { _, r ->
            repeat(RANDOM_DOUBLES / 64) {
                val v = r.nextFiniteDouble()
                check(v, listOf(r.nextInt(0, 13)), listOf(10, r.nextInt(1, 21)))
            }
        }
        fixed.assertNone(started)
        significant.assertNone(started)
    }

    /** Digits as typed: ASCII mostly, sometimes another script's, with leading zeros. */
    private fun SplittableRandom.digits(max: Int): String = buildString {
        repeat(nextInt(1, max + 1)) {
            append(if (nextInt(20) == 0) '٠' + nextInt(10) else '0' + nextInt(10))
        }
    }

    private fun SplittableRandom.pick(vararg s: String) = s[nextInt(s.size)]

    private fun SplittableRandom.nextTypedText(): String = when (nextInt(3)) {
        0 -> buildString { repeat(nextInt(0, 17)) { append("0123456789./,- '٫−9"[nextInt(19)]) } }
        else -> pick("", "", "-", " -", "−", "about ") +
            (if (nextBoolean()) digits(12) + pick(" ", "-", "  ") else "") +
            digits(10) + "/" + (if (nextInt(12) == 0) "0".repeat(nextInt(1, 3)) else digits(10)) +
            pick("", "", "\"", " in", "/", ".5", ",3", "7", " m3")
    }

    @Test
    fun typedNumbersReadAsBefore() {
        val started = System.nanoTime()
        val parse = Tally("NumberInput.parse")
        val edit = Tally("NumberInput.edit")
        forEachChunk { _, r ->
            repeat(1_000_000 / 64) {
                val text = r.nextTypedText()
                val integer = r.nextBoolean()
                val signed = r.nextBoolean()
                parse.same({ "\"$text\" integer=$integer signed=$signed" }, { OldNumberInput.parse(text, integer, signed) }, { NumberInput.parse(text, integer, signed) })
                val previous = OldNumberInput.parse(r.nextTypedText(), integer, signed)
                val at = r.nextInt(previous.length + 1)
                val next = previous.substring(0, at) + text + previous.substring(at)
                edit.same({ "\"$previous\" -> \"$next\"" }, { OldNumberInput.edit(previous, next, integer, signed) }, { NumberInput.edit(previous, next, integer, signed) })
            }
        }
        parse.assertNone(started)
        edit.assertNone(started)
    }

    /** "yyyy-MM-dd HH:mm" texts: valid ones of every shape java.time accepts, and near misses. */
    private fun SplittableRandom.nextDateText(): String {
        val year = when (nextInt(6)) {
            0 -> nextInt(0, 10_000).toString().padStart(4, '0')
            1 -> "+" + nextLong(0, 2_000_000_000L).toString().padStart(nextInt(5, 12), '0')
            2 -> "-" + nextInt(0, 10_000).toString().padStart(4, '0')
            3 -> nextInt(0, 100_000).toString()
            else -> nextInt(1900, 2100).toString()
        }
        val month = nextInt(0, 14).toString().padStart(if (nextInt(15) == 0) 1 else 2, '0')
        val day = nextInt(0, 33).toString().padStart(if (nextInt(15) == 0) 1 else 2, '0')
        val hour = (if (nextInt(6) == 0) 24 else nextInt(0, 26)).toString().padStart(2, '0')
        val minute = (if (nextInt(4) == 0) 0 else nextInt(0, 62)).toString().padStart(2, '0')
        var s = "$year-$month-$day $hour:$minute"
        if (nextInt(8) == 0) {
            val at = nextInt(s.length + 1)
            s = when (nextInt(3)) {
                0 -> s.substring(0, at) + "0123456789-+: x"[nextInt(15)] + s.substring(at)
                1 -> if (at < s.length) s.removeRange(at, at + 1) else s
                else -> if (at < s.length) s.substring(0, at) + "0123456789-+: "[nextInt(14)] + s.substring(at + 1) else s
            }
        }
        return (if (nextInt(10) == 0) " \t" else "") + s + (if (nextInt(10) == 0) "\n " else "")
    }

    @Test
    fun dateTimesReadAndWriteAsJavaTimeDoes() {
        val started = System.nanoTime()
        val toText = Tally("ExcelTime.serialToText")
        val toSerial = Tally("ExcelTime.textToSerial")
        val serial = Tally("WallTime.excelSerial")
        val local = Tally("WallTime.ofLocalSeconds")
        val edges = listOf(
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE, -Double.MAX_VALUE, 0.0, -0.0,
            Double.MIN_VALUE, 0.5 / 86400, -0.5 / 86400, 1.5 / 86400, 59.5 / 86400, 1.0, 46357.204166666667,
        ) + listOf(-365_243_219_162L, 365_241_780_471L).flatMap { day ->
            val serialDay = (day + 25_569).toDouble()
            listOf(serialDay - 1, serialDay, serialDay + 0.99999, serialDay + 1, serialDay + 2)
        }
        edges.forEach { s -> toText.same({ "$s" }, { OldExcelTime.serialToText(s) }, { ExcelTime.serialToText(s) }) }
        val texts = listOf(
            "2026-12-05 09:30", " 2026-12-05 09:30 ", "2026-02-29 00:00", "2024-02-30 12:00", "2026-04-31 23:59",
            "2026-12-31 24:00", "2026-12-31 24:01", "+999999999-12-31 24:00", "+999999999-12-31 23:59", "0001-01-01 00:00",
            "0000-01-01 00:00", "+10000-01-01 00:00", "10000-01-01 00:00", "+0000000000000002026-01-01 00:00",
            "+00000000000000002026-01-01 00:00", "2026-1-01 00:00", "2026-12-05T09:30", "", "  ",
        )
        texts.forEach { s -> toSerial.same({ "\"$s\"" }, { OldExcelTime.textToSerial(s) }, { ExcelTime.textToSerial(s) }) }

        forEachChunk { _, r ->
            repeat(1_000_000 / 64) {
                val s = when (r.nextInt(3)) {
                    0 -> r.nextDouble(-700_000.0, 3_000_000.0)
                    1 -> r.nextFiniteDouble()
                    else -> r.nextInt(-100_000, 200_000) + r.nextInt(86_400 * 2) / 172_800.0
                }
                toText.same({ "$s" }, { OldExcelTime.serialToText(s) }, { ExcelTime.serialToText(s) })
                val text = r.nextDateText()
                toSerial.same({ "\"$text\"" }, { OldExcelTime.textToSerial(text) }, { ExcelTime.textToSerial(text) })

                val seconds = r.nextLong(LocalDateTime.MIN.toEpochSecond(ZoneOffset.UTC), LocalDateTime.MAX.toEpochSecond(ZoneOffset.UTC))
                val nanos = r.nextInt(1_000_000_000)
                val t = LocalDateTime.ofEpochSecond(seconds, nanos, ZoneOffset.UTC)
                val w = WallTime.ofLocalSeconds(seconds, nanos.toLong())
                local.same({ "$seconds s $nanos ns" }, { listOf(t.year, t.monthValue, t.dayOfMonth, t.toLocalTime().toNanoOfDay()) }, { listOf(w.year, w.month, w.day, w.nanoOfDay) })
                serial.same({ "$t" }, { OldExcelTime.excelSerial(t) }, { w.excelSerial() })
            }
        }
        listOf(toText, toSerial, local, serial).forEach { it.assertNone(started) }
    }

    @Test
    fun nowIsWrittenAsJavaTimeWritesIt() {
        // Three readings, so a minute turning over between the two clocks cannot fail it.
        val readings = List(3) { OldExcelTime.format(LocalDateTime.now()) to ExcelTime.nowText() }
        assertTrue(readings.any { (java, common) -> java == common }, "$readings")
    }

    @Test
    fun javaOnlyCallsHaveBitIdenticalReplacements() {
        val started = System.nanoTime()
        val radians = Tally("toRadians")
        val digit = Tally("digitToIntOrNull")
        TARGETED_DOUBLES.forEach { x -> radians.same({ "$x" }, { Math.toRadians(x) }, { x * DEGREES_TO_RADIANS }) }
        forEachChunk { _, r ->
            repeat(RANDOM_DOUBLES / 64) {
                val x = r.nextFiniteDouble()
                radians.same({ "$x" }, { Math.toRadians(x) }, { x * DEGREES_TO_RADIANS })
            }
        }
        for (c in Char.MIN_VALUE..Char.MAX_VALUE) {
            digit.same({ "U+${c.code.toString(16)}" }, { Character.digit(c, 10).takeIf { it >= 0 } }, { c.digitToIntOrNull() })
        }
        radians.assertNone(started)
        digit.assertNone(started)
    }
}
