package com.drillcalc.core.golden

import com.drillcalc.core.ExcelTime
import com.drillcalc.core.NumberFormat
import com.drillcalc.core.NumberInput
import com.drillcalc.core.Rounding
import com.drillcalc.core.WallTime
import com.drillcalc.core.WellData
import com.drillcalc.core.Wells
import com.drillcalc.core.WellsJson
import com.drillcalc.core.resourceText
import com.drillcalc.core.sheet.Calc
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.SheetInputs
import com.drillcalc.core.sheet.WellDataCells
import com.drillcalc.core.sheet.Workbook
import com.drillcalc.core.sheet.formatNumber
import com.drillcalc.core.sheet.generalText
import com.drillcalc.core.sheet.parseNumber
import com.drillcalc.core.sheet.roundExcel
import com.drillcalc.core.spec.Report
import com.drillcalc.core.spec.ReportBlock
import com.drillcalc.core.spec.ReportRow
import com.drillcalc.core.spec.ReportSource
import com.drillcalc.core.spec.Reports
import com.drillcalc.core.spec.SheetSpecs
import com.drillcalc.core.spec.cells
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/** What a case gave. [shown] must be the same on both platforms; [bits] (a double's raw bits) may differ, and is counted. */
class Answer(val shown: String, val bits: String = "")

/**
 * A family of cases, kept in golden/<name>.tsv: each line holds a case's inputs and then the JVM's answer.
 * [bitsLabel] names what [Answer.bits] holds, for groups that have it. [by] names the input differences are tallied by.
 */
class Group(
    val name: String,
    val bitsLabel: String? = null,
    val by: Pair<String, (List<String>) -> String>? = null,
    private val answer: (List<String>) -> Answer,
) {
    /** The answer, or the kind of exception thrown: that must be the same too. */
    fun run(inputs: List<String>): Answer = try {
        answer(inputs)
    } catch (e: Exception) {
        Answer("threw ${e::class.simpleName}")
    }
}

/**
 * The iPhone must show exactly what Android shows. The JVM answers every case in [groups] and writes the answers to
 * build/golden (WriteGolden, in jvmTest); the iOS test replays them and compares (GoldenReplayTest, in iosTest).
 * Both run the code in this file, so a difference is the platform's, never the test's.
 */
object Golden {
    /** How many differences a group lists in full, for working out their causes away from the phone. */
    const val MAX_DIFFS = 50_000

    /** Where the golden files sit, as a resource path: beside the iOS test binary, under build/golden on the JVM. */
    const val DIR = "com/drillcalc/core/golden"

    val groups: List<Group> = listOf(
        Group("reports") { (set, spec) -> Answer(render(report(set, spec))) },
        Group("cells", "raw-bit", "sheet" to { it[1] }) { (set, sheet, addr) -> cell(InputSets.calc(set), sheet, addr) },
        Group("parseNumber") { (s) -> Answer(parseNumber(s)?.let(::hex) ?: "null") },
        Group("generalText") { (d) -> Answer(generalText(fromHex(d))) },
        Group("formatNumber") { (d, format) -> Answer(formatNumber(fromHex(d), format) ?: "null") },
        Group("roundExcel") { (d, digits, mode) -> Answer(hex(roundExcel(fromHex(d), digits.toInt(), Rounding.valueOf(mode)))) },
        Group("NumberFormat.fixed") { (d, decimals, grouping) -> Answer(NumberFormat.fixed(fromHex(d), decimals.toInt(), grouping.toBooleanStrict())) },
        Group("NumberFormat.significant") { (d, digits) -> Answer(NumberFormat.significant(fromHex(d), digits.toInt())) },
        Group("NumberInput.parse") { (text, integer, signed) -> Answer(NumberInput.parse(text, integer.toBooleanStrict(), signed.toBooleanStrict())) },
        Group("NumberInput.edit") { (previous, next, integer, signed) ->
            Answer(NumberInput.edit(previous, next, integer.toBooleanStrict(), signed.toBooleanStrict()))
        },
        Group("ExcelTime.serialToText") { (d) -> Answer(ExcelTime.serialToText(fromHex(d)) ?: "null") },
        Group("ExcelTime.textToSerial") { (s) -> Answer(ExcelTime.textToSerial(s)?.let(::hex) ?: "null") },
        Group("String.toDouble") { (s) -> Answer(hex(s.toDouble())) },
        Group("String.toDouble.resources") { (s) -> Answer(hex(s.toDouble())) },
        Group("String.toDouble.long") { (s) -> Answer(hex(s.toDouble())) },
        Group("Double.toString", "text") { (d) -> fromHex(d).toString().let { Answer(hex(it.toDouble()), it) } },
        Group("kotlin.math", by = "function and domain" to { "${it[0]} ${it[1]}" }) { inputs -> Answer(hex(math(inputs))) },
        Group("WellsJson", "saved-text") { bits -> roundTrip(bits.map(::fromHex)) },
    )

    /** Replays every group from [read] (a golden file's text by name, null when it is missing). */
    fun replay(read: (String) -> String?): List<Replay> = groups.map { replay(it, read("${it.name}.tsv")) }

    private fun replay(group: Group, text: String?): Replay {
        val started = TimeSource.Monotonic.markNow()
        if (text == null) return Replay(group, 0, 0, listOf("${group.name}.tsv is missing: run :core:writeGolden"), 0, emptyList(), 0.0, null, emptyList())
        var cases = 0
        var mismatches = 0
        val examples = mutableListOf<String>()
        var bitsOnly = 0
        val bitsExamples = mutableListOf<String>()
        val tally = HashMap<String, IntArray>()
        val diffs = mutableListOf<String>()
        for (line in text.split('\n')) {
            if (line.isEmpty()) continue
            val fields = Tsv.decode(line)
            val inputs = fields.dropLast(2)
            val (shown, bits) = fields.takeLast(2)
            val got = group.run(inputs)
            cases++
            val counts = group.by?.let { (_, key) -> tally.getOrPut(key(inputs)) { IntArray(3) } }
            counts?.let { it[0]++ }
            if ((got.shown != shown || got.bits != bits) && diffs.size < MAX_DIFFS) {
                diffs += Tsv.encode(listOf(group.name) + inputs + listOf(shown, got.shown, bits, got.bits))
            }
            if (got.shown != shown) {
                mismatches++
                counts?.let { it[1]++ }
                if (examples.size < 10) {
                    examples += "${group.name} $inputs\n" + diff(shown, got.shown) +
                        (if (bits.isNotEmpty() || got.bits.isNotEmpty()) "\n  bits, JVM:  $bits\n  bits, here: ${got.bits}" else "")
                }
            } else if (got.bits != bits) {
                bitsOnly++
                counts?.let { it[2]++ }
                if (bitsExamples.size < 10) bitsExamples += "${group.name} $inputs: JVM ${bits}, here ${got.bits}"
            }
        }
        val byKey = group.by?.let { (what, _) ->
            tally.entries.filter { it.value[1] + it.value[2] > 0 }.sortedBy { it.key }.takeIf { it.isNotEmpty() }
                ?.joinToString("; ", "by $what: ") { (k, c) -> "$k ${c[1]} of ${c[0]}" + (group.bitsLabel?.let { ", ${c[2]} $it" } ?: "") }
        }
        return Replay(group, cases, mismatches, examples, bitsOnly, bitsExamples, started.elapsedNow().toDouble(DurationUnit.SECONDS), byKey, diffs)
    }

    /** The first line where [jvm] and [here] differ, with the line before it. */
    private fun diff(jvm: String, here: String): String {
        val a = jvm.split('\n')
        val b = here.split('\n')
        val at = (0 until maxOf(a.size, b.size)).first { a.getOrNull(it) != b.getOrNull(it) }
        val before = if (at > 0) "  line ${at}: ${a[at - 1]}\n" else ""
        return before + "  line ${at + 1}, JVM:  ${a.getOrNull(at) ?: "(none)"}\n  line ${at + 1}, here: ${b.getOrNull(at) ?: "(none)"}"
    }
}

/**
 * How one group's replay went. [examples] are the first mismatches, each with the JVM's answer and this platform's;
 * [bitsOnly] counts the cases whose shown answer matched but whose bits did not, [bitsExamples] the first of them.
 */
class Replay(
    val group: Group,
    val cases: Int,
    val mismatches: Int,
    val examples: List<String>,
    val bitsOnly: Int,
    val bitsExamples: List<String>,
    val seconds: Double,
    /** Where the differences are, by the group's [Group.by]: mismatches of cases, then bit differences; null when none. */
    val byKey: String?,
    /** Every difference, up to [MAX_DIFFS], one tab-separated line: group, inputs, shown and bits on the JVM and here. */
    val diffs: List<String>,
) {
    /** A missing or empty file fails: the iPhone is only proven on cases it ran. */
    val passed: Boolean get() = cases > 0 && mismatches == 0

    val summary: String
        get() = "GOLDEN ${group.name}: $cases cases, $mismatches mismatches" +
            (group.bitsLabel?.let { ", $bitsOnly $it differences" } ?: "") + ", ${NumberFormat.fixed(seconds, 1, false)} s"
}

/** One case per line, fields split by tabs; a tab, a line break or a backslash inside a field is escaped. */
object Tsv {
    fun encode(fields: List<String>): String = fields.joinToString("\t") { f ->
        buildString {
            for (c in f) when (c) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
    }

    fun decode(line: String): List<String> = line.split('\t').map { f ->
        buildString {
            var i = 0
            while (i < f.length) {
                val c = f[i++]
                if (c != '\\') {
                    append(c)
                    continue
                }
                append(
                    when (val e = f[i++]) {
                        't' -> '\t'
                        'n' -> '\n'
                        'r' -> '\r'
                        else -> e
                    },
                )
            }
        }
    }
}

/** A double as its raw bits in hex, so a file holds it exactly. */
fun hex(d: Double): String = "0x" + d.toRawBits().toULong().toString(16).padStart(16, '0')

fun fromHex(hex: String): Double = Double.fromBits(hex.removePrefix("0x").toULong(16).toLong())

/**
 * The inputs cases are evaluated with: the workbook's own ("defaults") and each scenario tools/workbook/scenarios.py
 * wrote. Each is evaluated as the app evaluates a sheet: the well's cells, then what was typed over them.
 */
object InputSets {
    private const val SCENARIOS = "com/drillcalc/core/workbook-scenarios"

    /** What NOW() reads, so a sheet that shows the time reads the same on both platforms. */
    private val clock = { WallTime(2026, 12, 5, 9L * 3_600_000_000_000) }

    val names: List<String> by lazy {
        listOf("defaults") + Json.parseToJsonElement(resource("$SCENARIOS/index.json")).jsonArray.map { it.jsonPrimitive.content }
    }

    private val typed = HashMap<String, Map<CellRef, CellValue>>()
    private val calcs = HashMap<String, Calc>()

    fun typed(name: String): Map<CellRef, CellValue> = typed.getOrPut(name) {
        if (name == "defaults") emptyMap()
        else SheetInputs.decode(Json.parseToJsonElement(resource("$SCENARIOS/$name.json")).jsonObject.getValue("inputs").toString())
    }

    fun calc(name: String): Calc = calcs.getOrPut(name) { Workbook.bundled().calc(WellDataCells.toCells(WellData()) + typed(name), clock) }

    private fun resource(path: String): String = requireNotNull(resourceText(path)) { "missing resource $path" }
}

/** The kotlin.math functions the engine calls (^, SQRT, SIN, COS, TAN, LOG10, LN and LOG), on [inputs]: name, domain, x, y. */
private fun math(inputs: List<String>): Double {
    val x = fromHex(inputs[2])
    return when (val f = inputs[0]) {
        "pow" -> x.pow(fromHex(inputs[3]))
        "sqrt" -> sqrt(x)
        "sin" -> sin(x)
        "cos" -> cos(x)
        "tan" -> tan(x)
        "log10" -> log10(x)
        "ln" -> ln(x)
        else -> error("no function $f")
    }
}

private fun cell(calc: Calc, sheet: String, addr: String): Answer = when (val v = calc.value(sheet, addr)) {
    is CellValue.Num -> Answer("number ${number(v.v)}", hex(v.v))
    is CellValue.Text -> Answer("text ${v.s}")
    is CellValue.Bool -> Answer("bool ${v.b}")
    is CellValue.Err -> Answer("error ${v.code}")
    CellValue.Blank -> Answer("blank")
}

/** A number as Excel writes it (15 significant digits): what a cell, a chart or a drawing shows of it. */
private fun number(d: Double): String = if (d.isFinite()) generalText(d) else d.toString()

/** The report of spec [id] with input set [set], every section's working open, as AppViewModel and SheetScreen build it. */
private fun report(set: String, id: String): Report {
    val spec = requireNotNull(SheetSpecs.byId(id)) { "no spec $id" }
    val calc = InputSets.calc(set)
    val wb = Workbook.bundled()
    val cells = spec.cells()
    val values = cells.associateWith { ref -> runCatching { calc.value(ref) }.getOrElse { CellValue.Err("#ERROR") } }
    val formulas = cells.associateWith { ref -> runCatching { wb.formula(ref) }.getOrNull() }
    val source = ReportSource(values, InputSets.typed(set), formulas, { WellDataCells.isEditable(WellData(), it) }, ::display, ::inputText)
    return Reports.build(spec, source, spec.title, "Well 1", "2026-12-05 09:00", expanded = spec.sections.indices.toSet())
}

/** Every field of a report, one block or row per line, in the order the screen shows them. */
private fun render(r: Report): String = buildString {
    fun line(vararg fields: Any?) = appendLine(fields.joinToString(" | "))
    fun row(kind: String, row: ReportRow) = line(kind, row.label, row.value, row.unit, if (row.input) "input" else "result", row.hint, row.tone)
    line("report", r.title, r.well, r.generated)
    r.hero?.let { row("hero", it) }
    r.warnings.forEach { line("warning", it.level, it.message) }
    for (section in r.sections) {
        line("section", section.title, section.footer)
        for (b in section.blocks) when (b) {
            is ReportBlock.Rows -> {
                line("rows", b.title)
                b.rows.forEach { row("row", it) }
            }
            is ReportBlock.Grid -> {
                line("grid", *b.headers.toTypedArray())
                b.rows.forEach { cells -> line("cells", *cells.map { (if (it.input) "input " else "") + it.text }.toTypedArray()) }
            }
            is ReportBlock.Chart -> {
                line("chart", b.xLabel, b.yLabel)
                b.series.forEach { s -> line("series", s.label, s.points.joinToString(" ") { (x, y) -> "${number(x)},${number(y)}" }) }
            }
            is ReportBlock.Text -> line("text", b.text)
            is ReportBlock.Drawing -> b.figure.let { f ->
                line("figure", number(f.width), number(f.height), f.keys)
                f.lines.forEach { line("line", it.z, number(it.x1), number(it.y1), number(it.x2), number(it.y2), it.color, it.dash, it.start, it.end) }
                f.boxes.forEach { line("box", it.z, number(it.x), number(it.y), number(it.w), number(it.h), it.fill, it.stroke, it.text) }
            }
        }
    }
    r.notes.forEach { line("note", it) }
}

/**
 * Saves a well holding [values] (four in its well data, two typed into sheets) the way the app saves wells, and
 * reads it back. Shown: the numbers read back. Bits: the text each was saved as.
 */
private fun roundTrip(values: List<Double>): Answer {
    val (a, b, c, d, e) = values
    val data = WellData(holeSize = a, mudWeight = b, holeMd = c, sidpp = d)
    val typed = mapOf(CellRef("Kick Tolerance", "C5") to CellValue.Num(e), CellRef("Hydraulics", "C4") to CellValue.Num(values[5]))
    val saved = WellsJson.encode(Wells.single(data, typed))
    val back = requireNotNull(WellsJson.decode(saved)).active
    val read = listOf(back.data.holeSize, back.data.mudWeight, back.data.holeMd, back.data.sidpp) +
        typed.keys.map { (back.inputs[it] as CellValue.Num).v }
    val well = Json.parseToJsonElement(saved).jsonObject.getValue("wells").jsonArray[0].jsonObject
    val dataJson = well.getValue("data").jsonObject
    val inputsJson = well.getValue("inputs").jsonObject
    val text = listOf("holeSize", "mudWeight", "holeMd", "sidpp").map { dataJson.getValue(it).jsonPrimitive.content } +
        typed.keys.map { inputsJson.getValue("${it.sheet}!${it.addr}").jsonPrimitive.content }
    return Answer(read.joinToString(" ") { hex(it) }, text.joinToString(" "))
}

// The screen's number formats, as the shared ui module writes them (ui/.../components/Format.kt and
// screens/SheetScreen.kt on the iPhone branch, app/.../Format.kt and SheetScreen.kt on Android).

private const val DASH = "—"

private fun fmt(v: Double, decimals: Int): String {
    if (!v.isFinite()) return DASH
    val clean = if (abs(v) < 0.5 * 10.0.pow(-decimals)) 0.0 else v
    return NumberFormat.fixed(clean, decimals, true)
}

private fun fmtInput(v: Double): String = when {
    !v.isFinite() -> ""
    v == 0.0 -> "0"
    else -> NumberFormat.significant(v, 10)
}

private fun fmtInputGrouped(v: Double): String {
    val raw = fmtInput(v)
    if (raw.isEmpty()) return raw
    val neg = raw.startsWith("-")
    val body = raw.removePrefix("-")
    val whole = body.substringBefore('.')
    val frac = body.substringAfter('.', "")
    val grouped = whole.reversed().chunked(3).joinToString(",").reversed()
    return (if (neg) "-" else "") + grouped + (if (frac.isEmpty()) "" else ".$frac")
}

private fun serialToText(serial: Double): String = ExcelTime.serialToText(serial) ?: DASH

private fun display(v: CellValue?, dp: Int, kind: String): String = when (v) {
    is CellValue.Num -> if (kind == "datetime") serialToText(v.v) else fmt(v.v, dp)
    is CellValue.Text -> v.s.ifBlank { DASH }
    is CellValue.Bool -> if (v.b) "Yes" else "No"
    is CellValue.Err -> v.code
    CellValue.Blank, null -> DASH
}

private fun choiceText(v: CellValue?): String = when (v) {
    is CellValue.Text -> v.s
    is CellValue.Num -> fmtInput(v.v)
    is CellValue.Bool -> if (v.b) "TRUE" else "FALSE"
    else -> ""
}

private fun inputText(v: CellValue?, kind: String): String = when (kind) {
    "number" -> (v as? CellValue.Num)?.let { fmtInputGrouped(it.v) } ?: ""
    "text" -> (v as? CellValue.Text)?.s ?: (v as? CellValue.Num)?.let { display(it, 4, "number") } ?: ""
    "datetime" -> (v as? CellValue.Num)?.let { serialToText(it.v) } ?: ""
    else -> choiceText(v)
}
