package com.drillcalc.core.golden

import com.drillcalc.core.SEED
import com.drillcalc.core.TARGETED_DOUBLES
import com.drillcalc.core.nextFiniteDouble
import com.drillcalc.core.sheet.Workbook
import com.drillcalc.core.spec.SheetSpecs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.math.BigDecimal
import java.util.SplittableRandom
import kotlin.system.exitProcess

/** About how many cases each function group gets. */
private const val CASES = 20_000

/** The number formats the workbook's TEXT() calls use, every one of them. */
private val TEXT_FORMATS = listOf("+0%;-0%;0%", "0.0", "0", "0.###", "0.00", "#,##0", "0.000", "00", "+0.00;-0.00", "# ??/16")

/**
 * Writes the JVM's answer to every golden case into the folder named by the one argument, then replays the files it
 * wrote, as the iPhone will, and fails unless the JVM agrees with itself. Run by `:core:writeGolden`.
 */
fun main(args: Array<String>) {
    val dir = File(args.single())
    dir.deleteRecursively()
    dir.mkdirs()
    for ((i, group) in Golden.groups.withIndex()) {
        val cases = cases(group.name, SplittableRandom(SEED + i))
        var threw = 0
        File(dir, "${group.name}.tsv").bufferedWriter().use { out ->
            for (inputs in cases) {
                val a = group.run(inputs)
                if (a.shown.startsWith("threw ")) threw++
                out.write(Tsv.encode(inputs + a.shown + a.bits))
                out.write("\n")
            }
        }
        println("JVM wrote ${group.name}: ${cases.size} cases, $threw threw")
        // A group whose every case throws compares nothing but the exception's name.
        check(threw < cases.size) { "every ${group.name} case threw" }
    }
    val replays = Golden.replay { name -> File(dir, name).takeIf { it.exists() }?.readText() }
    replays.forEach { println("JVM " + it.summary) }
    val failed = replays.filter { it.cases == 0 || it.counts.isNotEmpty() }
    if (failed.isNotEmpty()) {
        System.err.println("The JVM does not read back its own golden files:\n" + failed.flatMap { it.failing + it.reported }.joinToString("\n"))
        exitProcess(1)
    }
}

private fun cases(group: String, r: SplittableRandom): List<List<String>> = when (group) {
    "reports" -> InputSets.names.flatMap { set -> SheetSpecs.all.map { listOf(set, it.id) } }
    "cells" -> {
        val wb = Workbook.bundled()
        InputSets.names.flatMap { set -> wb.sheetNames.flatMap { sheet -> wb.formulaCells(sheet).sorted().map { listOf(set, sheet, it) } } }
    }
    "parseNumber" -> List(CASES) { listOf(r.numberText()) }
    "generalText" -> doubles(r).map { listOf(hex(it)) }
    "formatNumber" -> doubles(r).mapIndexed { i, d -> listOf(hex(d), TEXT_FORMATS[i % TEXT_FORMATS.size]) }
    "roundExcel" -> doubles(r).map { listOf(hex(it), r.nextInt(-16, 17).toString(), r.pick("UP", "HALF_UP", "FLOOR")) }
    "NumberFormat.fixed" -> (doubles(r) + listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY))
        .map { listOf(hex(it), r.nextInt(0, 18).toString(), r.nextBoolean().toString()) }
    "NumberFormat.significant" -> doubles(r).map { listOf(hex(it), (if (r.nextBoolean()) 10 else r.nextInt(0, 21)).toString()) }
    "NumberInput.parse" -> List(CASES) { listOf(r.typedText(), r.nextBoolean().toString(), r.nextBoolean().toString()) } +
        // Every character between two digits, so a digit of any script reads as on the JVM ("1٣5" is 135).
        (Char.MIN_VALUE..Char.MAX_VALUE).filter { !it.isSurrogate() }.map { listOf("1${it}5", "false", "true") }
    "NumberInput.edit" -> List(CASES) {
        val integer = r.nextBoolean()
        val signed = r.nextBoolean()
        val previous = com.drillcalc.core.NumberInput.parse(r.typedText(), integer, signed)
        val at = r.nextInt(previous.length + 1)
        // Mostly one key, as typed; sometimes a paste.
        val key = if (r.nextInt(4) == 0) r.typedText() else r.typedText().take(1)
        listOf(previous, previous.substring(0, at) + key + previous.substring(at), integer.toString(), signed.toString())
    }
    "ExcelTime.serialToText" -> List(CASES) {
        when (r.nextInt(3)) {
            0 -> r.nextDouble(-700_000.0, 3_000_000.0)
            1 -> r.nextFiniteDouble()
            else -> r.nextInt(-100_000, 200_000) + r.nextInt(86_400 * 2) / 172_800.0
        }.let { listOf(hex(it)) }
    }
    "ExcelTime.textToSerial" -> List(CASES) { listOf(r.dateText()) }
    "String.toDouble" -> generateSequence { r.decimalText() }.filter { significantDigits(it) <= 17 }.take(CASES).map { listOf(it) }.toList()
    "String.toDouble.resources" -> resourceNumbers().map { listOf(it) }
    "String.toDouble.long" -> generateSequence { r.decimalText() }.filter { significantDigits(it) > 17 }.take(CASES).map { listOf(it) }.toList()
    "Double.toString" -> doubles(r).map { listOf(hex(it)) }
    "kotlin.math" -> listOf("pow", "sqrt", "sin", "cos", "tan", "ln", "log10").flatMap { f ->
        listOf("realistic", "full").flatMap { domain -> List(CASES) { r.mathCase(f, domain) } }
    }
    "DoubleText" -> (doubles(r) + powersOfTwo() + List(CASES) { r.wellDouble() }).map { listOf(hex(it)) }
    "WellsJson" -> List(SAVED_WELLS) { List(SAVED_WELL_DOUBLES) { hex(r.wellDouble()) } }
    else -> error("no cases for golden group $group")
}

/**
 * Every number literal in the engine's resources and test resources (workbook, specs, figures, string_data.csv,
 * workbook-expected, workbook-scenarios), as the text the engine or a test reads with String.toDouble.
 */
private fun resourceNumbers(): List<String> {
    val roots = listOf("/com/drillcalc/core/specs/index.json", "/com/drillcalc/core/workbook-scenarios/index.json")
        .map { File(requireNotNull(object {}.javaClass.getResource(it)) { "missing $it" }.toURI()).parentFile.parentFile }
    val out = LinkedHashSet<String>()
    fun collect(e: JsonElement) {
        when (e) {
            is JsonObject -> e.values.forEach(::collect)
            is JsonArray -> e.forEach(::collect)
            is JsonPrimitive -> if (!e.isString && e.content != "true" && e.content != "false" && e.content != "null") out += e.content
        }
    }
    val number = Regex("""[-+]?(\d+\.?\d*|\.\d+)([eE][-+]?\d+)?""")
    for (root in roots) root.walkTopDown().filter { it.isFile }.sortedBy { it.path }.forEach { f ->
        when (f.extension) {
            "json" -> collect(Json.parseToJsonElement(f.readText()))
            "csv" -> f.readLines().drop(1).flatMap { it.split(',') }.map { it.trim() }.filter { number.matches(it) }.forEach { out += it }
        }
    }
    return out.toList()
}

/** Digits from the first non-zero one to the last, so "0.000120" has two. */
private fun significantDigits(s: String): Int = s.substringBefore('e').substringBefore('E').filter { it in '0'..'9' }.trim('0').length

/**
 * A call of kotlin.math function [f]. "realistic": arguments a well puts to it (lengths and pressures up to 1e5,
 * angles in degrees turned into radians as RADIANS does, the exponents the workbook writes after ^, a power-law n).
 * "full": any finite double (its size for sqrt, ln and log10, which have no negative domain).
 */
private fun SplittableRandom.mathCase(f: String, domain: String): List<String> {
    val realistic = domain == "realistic"
    val x = when {
        f in setOf("sin", "cos", "tan") -> if (realistic) nextDouble(0.0, 360.0) * Math.PI / 180 else nextFiniteDouble()
        f in setOf("ln", "log10") -> if (realistic) Math.pow(10.0, nextDouble(-6.0, 8.0)) else kotlin.math.abs(nextFiniteDouble())
        realistic -> if (nextInt(4) == 0) nextDouble(0.0, 10.0) else nextDouble(0.0, 100_000.0)
        else -> kotlin.math.abs(nextFiniteDouble())
    }
    if (f != "pow") return listOf(f, domain, hex(x))
    val y = when {
        !realistic -> if (nextBoolean()) nextDouble(-10.0, 10.0) else nextFiniteDouble()
        nextInt(3) > 0 -> listOf(2.0, 2.0, 2.0, 3.0, 4.0, 0.5, 0.6, 0.75, 1.75, 1.8)[nextInt(10)]
        else -> nextDouble(0.1, 1.0)
    }
    return listOf(f, domain, hex(x), hex(y))
}

/** How many whole wells the WellsJson group saves, each with [SAVED_WELL_DOUBLES] doubles. */
private const val SAVED_WELLS = 1_000

/** A value for a saved well: any double, a whole number past 2^53 (where Kotlin/Native's toString goes wrong), or a usual size. */
private fun SplittableRandom.wellDouble(): Double = when (nextInt(3)) {
    0 -> nextFiniteDouble()
    1 -> nextLong().toDouble()
    else -> nextDouble(0.0, 20_000.0)
}

/** Every power of two and its two neighbours, both signs. */
private fun powersOfTwo(): List<Double> = (-1074..1023).flatMap { e ->
    val p = Math.pow(2.0, e.toDouble())
    listOf(p, Math.nextUp(p), Math.nextDown(p))
}.let { it + it.map { d -> -d } }

/** The doubles where rounding and printing go wrong first, then random ones, [CASES] in all. */
private fun doubles(r: SplittableRandom): List<Double> = TARGETED_DOUBLES + List(CASES - TARGETED_DOUBLES.size) { r.nextFiniteDouble() }

private fun SplittableRandom.pick(vararg s: String) = s[nextInt(s.size)]

/** Keys a number box sees: digits, the separators and minus signs of several keyboards, and the spaces that group digits. */
private const val TYPED_KEYS = "0123456789./,- '٫٬−－．，\u00A0\u202F9"


/** Digits as typed on a phone: ASCII mostly, sometimes another script's (Arabic-Indic, Persian, Devanagari, full width…). */
private fun SplittableRandom.digits(max: Int): String = buildString {
    val zeros = charArrayOf('0', '٠', '۰', '०', '০', '๐', '０', '၀')
    repeat(nextInt(1, max + 1)) { append(zeros[if (nextInt(8) == 0) nextInt(zeros.size) else 0] + nextInt(10)) }
}

/** Text typed or pasted into a number box: numbers with separators of several locales, fractions, units, noise. */
private fun SplittableRandom.typedText(): String = when (nextInt(4)) {
    0 -> buildString { repeat(nextInt(0, 17)) { append(TYPED_KEYS[nextInt(TYPED_KEYS.length)]) } }
    1 -> pick("", "", "-", " -", "−", "about ") +
        (if (nextBoolean()) digits(12) + pick(" ", "-", "  ") else "") +
        digits(10) + "/" + (if (nextInt(12) == 0) "0".repeat(nextInt(1, 3)) else digits(10)) +
        pick("", "", "\"", " in", "/", ".5", ",3", "7", " m3")
    else -> pick("", "", "-", "−", "－", " ") + digits(4) +
        (if (nextBoolean()) pick(",", ".", " ", "\u00A0", "\u202F", "'", "٬", "，") + digits(3) else "") +
        (if (nextBoolean()) pick(",", ".", "٫", "．") + digits(6) else "") + pick("", "", " m", " ppg", "%", ",", ".")
}

/** Text a formula may hand to VALUE or arithmetic: Excel's number forms and near misses. */
private fun SplittableRandom.numberText(): String = when (nextInt(4)) {
    0 -> buildString { repeat(nextInt(0, 17)) { append("0123456789,.eE+-% "[nextInt(18)]) } }
    else -> buildString {
        append(pick("", "", " ", "-", "+", " -"))
        when (nextInt(6)) {
            0 -> {
                append(nextInt(1, 1000))
                repeat(nextInt(1, 4)) { append(',').append(nextInt(1000).toString().padStart(if (nextInt(10) == 0) 2 else 3, '0')) }
            }
            1 -> {}
            else -> append(asciiDigits(nextInt(1, 25)))
        }
        if (nextBoolean()) append('.').append(asciiDigits(nextInt(0, 25)))
        if (nextInt(4) == 0) append(pick("e", "E")).append(pick("", "+", "-")).append(nextInt(0, 400))
        if (nextInt(4) == 0) repeat(nextInt(1, 3)) { append(pick("%", " %")) }
        append(pick("", "", " "))
    }
}

private fun SplittableRandom.asciiDigits(n: Int): String = buildString { repeat(n) { append('0' + nextInt(10)) } }

/**
 * Decimal text as the workbook, a saved well and parseNumber hand it to String.toDouble: short and long digit strings,
 * exponents, Java's own shortest form of a double, and the exact decimal halfway between two doubles (and a hair
 * either side of it), where a reader that rounds wrongly shows first.
 */
private fun SplittableRandom.decimalText(): String = when (nextInt(5)) {
    0 -> pick("", "-", "+") + asciiDigits(nextInt(1, 25)) + (if (nextBoolean()) "." + asciiDigits(nextInt(0, 25)) else "") +
        (if (nextBoolean()) pick("e", "E") + pick("", "+", "-") + nextInt(0, 330) else "")
    1 -> pick("", "-") + asciiDigits(nextInt(30, 120)).let { it.substring(0, 1) + "." + it.substring(1) } + "e" + nextInt(-330, 310)
    2 -> nextFiniteDouble().toString()
    else -> {
        val d = kotlin.math.abs(nextFiniteDouble())
        val half = BigDecimal(d).add(BigDecimal(Math.nextUp(d))).divide(BigDecimal(2))
        val nudge = BigDecimal.ONE.movePointLeft(half.scale() + 5)
        when (nextInt(3)) {
            0 -> half
            1 -> half.add(nudge)
            else -> half.subtract(nudge)
        }.let { if (nextBoolean()) it.toString() else it.toPlainString() }.let { if (it.length > 1200) d.toString() else it }
    }
}

/** "yyyy-MM-dd HH:mm" texts: valid ones of every shape java.time accepts, and near misses. */
private fun SplittableRandom.dateText(): String {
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

