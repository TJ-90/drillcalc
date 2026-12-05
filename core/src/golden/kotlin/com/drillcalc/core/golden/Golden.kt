package com.drillcalc.core.golden

import com.drillcalc.core.Breakpoint
import com.drillcalc.core.DoubleText
import com.drillcalc.core.ExcelTime
import com.drillcalc.core.NumberFormat
import com.drillcalc.core.NozzleGroup
import com.drillcalc.core.NumberInput
import com.drillcalc.core.Pump
import com.drillcalc.core.PumpAction
import com.drillcalc.core.Rounding
import com.drillcalc.core.ScrRow
import com.drillcalc.core.Tubular
import com.drillcalc.core.TubularType
import com.drillcalc.core.WallTime
import com.drillcalc.core.WellData
import com.drillcalc.core.Wells
import com.drillcalc.core.WellsJson
import com.drillcalc.core.resourceText
import com.drillcalc.core.sheet.Calc
import com.drillcalc.core.sheet.ExcelMatch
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
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonUnquotedLiteral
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

/** What a case gave on one platform: [shown], what a person or a file sees; [bits], where a group has them, a double's raw bits. */
class Answer(val shown: String, val bits: String = "")

/** A difference from the JVM's answer, named by [label]: [fails] breaks the bar, otherwise it is only reported. */
class Difference(val label: String, val fails: Boolean)

/** How a group holds this platform's answer to the JVM's: null when they agree. */
fun interface Rule {
    fun compare(jvm: Answer, here: Answer): Difference?
}

/** The shown answer exactly; under the same shown answer, bits that differ are reported as [bitsLabel]. */
fun exact(bitsLabel: String = "bits") = Rule { jvm, here ->
    when {
        jvm.shown != here.shown -> Difference("mismatch", fails = true)
        jvm.bits != here.bits -> Difference(bitsLabel, fails = false)
        else -> null
    }
}

/** Reported, never failed: a platform difference the app neither shows nor stores. */
val reportOnly = Rule { jvm, here -> if (jvm.shown != here.shown || jvm.bits != here.bits) Difference("different", fails = false) else null }

/**
 * A formula cell: text, booleans, errors and blanks exactly; a number within the tolerance WorkbookParityTest holds
 * the engine to (ExcelMatch), with a difference in its 15-digit text or its raw bits reported.
 */
@OptIn(ExperimentalSerializationApi::class)
val cellRule = Rule { jvm, here ->
    val numbers = jvm.shown.startsWith("number ") && here.shown.startsWith("number ")
    when {
        !numbers -> if (jvm.shown != here.shown) Difference("mismatch", fails = true) else null
        ExcelMatch.mismatch(JsonUnquotedLiteral(DoubleText.of(fromHex(jvm.bits))), CellValue.Num(fromHex(here.bits))) != null ->
            Difference("beyond tolerance", fails = true)
        jvm.shown != here.shown -> Difference("15-digit", fails = false)
        jvm.bits != here.bits -> Difference("raw-bit", fails = false)
        else -> null
    }
}

/**
 * A family of cases, kept in golden/<name>.tsv: each line holds a case's inputs and then the JVM's answer. [rule]
 * says which differences fail; [by] names the input differences are tallied by.
 */
class Group(
    val name: String,
    val rule: Rule = exact(),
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
        Group("cells", cellRule, "sheet" to { it[1] }) { (set, sheet, addr) -> cell(InputSets.calc(set), sheet, addr) },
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
        Group("DoubleText") { (d) -> Answer(DoubleText.of(fromHex(d))) },
        Group("WellsJson") { values -> savedWell(values.map(::fromHex)) },
        // Reported only: text longer than any the app reads, the platform's own Double.toString, and libm.
        Group("String.toDouble.long", reportOnly) { (s) -> Answer(hex(s.toDouble())) },
        Group("Double.toString", reportOnly) { (d) -> fromHex(d).toString().let { Answer(hex(it.toDouble()), it) } },
        Group("kotlin.math", reportOnly, "function and domain" to { "${it[0]} ${it[1]}" }) { inputs -> Answer(hex(math(inputs))) },
    )

    /** Replays every group from [read] (a golden file's text by name, null when it is missing). */
    fun replay(read: (String) -> String?): List<Replay> = groups.map { replay(it, read("${it.name}.tsv")) }

    private fun replay(group: Group, text: String?): Replay {
        val started = TimeSource.Monotonic.markNow()
        if (text == null) return Replay(group, 0, emptyMap(), listOf("${group.name}.tsv is missing: run :core:writeGolden"), emptyList(), 0.0, null, emptyList())
        var cases = 0
        val counts = LinkedHashMap<Difference, Int>()
        val labels = HashMap<String, Difference>()
        val failing = mutableListOf<String>()
        val reported = mutableListOf<String>()
        val tally = HashMap<String, LinkedHashMap<String, Int>>()
        val diffs = mutableListOf<String>()
        for (line in text.split('\n')) {
            if (line.isEmpty()) continue
            val fields = Tsv.decode(line)
            val inputs = fields.dropLast(2)
            val jvm = Answer(fields[fields.size - 2], fields[fields.size - 1])
            val here = group.run(inputs)
            cases++
            val key = group.by?.let { (_, of) -> tally.getOrPut(of(inputs)) { linkedMapOf("cases" to 0) } }
            key?.let { it["cases"] = it.getValue("cases") + 1 }
            val d = group.rule.compare(jvm, here) ?: continue
            val kind = labels.getOrPut(d.label) { d }
            counts[kind] = (counts[kind] ?: 0) + 1
            key?.let { it[d.label] = (it[d.label] ?: 0) + 1 }
            if (diffs.size < MAX_DIFFS) diffs += Tsv.encode(listOf(group.name, d.label) + inputs + listOf(jvm.shown, here.shown, jvm.bits, here.bits))
            val example = "${group.name} $inputs [${d.label}]\n" + diff(jvm.shown, here.shown) +
                (if (jvm.bits != here.bits) "\n  bits, JVM:  ${jvm.bits}\n  bits, here: ${here.bits}" else "")
            if (d.fails && failing.size < 10) failing += example
            if (!d.fails && reported.size < 10) reported += example
        }
        val byKey = group.by?.let { (what, _) ->
            tally.entries.filter { it.value.size > 1 }.sortedBy { it.key }.takeIf { it.isNotEmpty() }
                ?.joinToString("; ", "by $what: ") { (k, c) -> "$k " + c.filterKeys { it != "cases" }.entries.joinToString { "${it.value} ${it.key}" } + " of ${c["cases"]}" }
        }
        return Replay(group, cases, counts, failing, reported, started.elapsedNow().toDouble(DurationUnit.SECONDS), byKey, diffs)
    }

    /** The first line where [jvm] and [here] differ, with the line before it. */
    private fun diff(jvm: String, here: String): String {
        val a = jvm.split('\n')
        val b = here.split('\n')
        val at = (0 until maxOf(a.size, b.size)).firstOrNull { a.getOrNull(it) != b.getOrNull(it) } ?: return "  shown alike"
        val before = if (at > 0) "  line ${at}: ${a[at - 1]}\n" else ""
        return before + "  line ${at + 1}, JVM:  ${a.getOrNull(at) ?: "(none)"}\n  line ${at + 1}, here: ${b.getOrNull(at) ?: "(none)"}"
    }
}

/**
 * How one group's replay went. [counts] holds each kind of difference with how many cases had it; [failing] and
 * [reported] are the first examples of the differences that fail and of those only reported.
 */
class Replay(
    val group: Group,
    val cases: Int,
    val counts: Map<Difference, Int>,
    val failing: List<String>,
    val reported: List<String>,
    val seconds: Double,
    /** Where the differences are, by the group's [Group.by]; null when none or when the group has no [Group.by]. */
    val byKey: String?,
    /** Every difference, up to [Golden.MAX_DIFFS], one tab-separated line: group, kind, inputs, shown and bits on the JVM and here. */
    val diffs: List<String>,
) {
    val failures: Int get() = counts.filterKeys { it.fails }.values.sum()

    /** A missing or empty file fails: the iPhone is only proven on cases it ran. */
    val passed: Boolean get() = cases > 0 && failures == 0

    val summary: String
        get() {
            val only = counts.filterKeys { !it.fails }.entries.joinToString { "${it.value} ${it.key.label}" }
            return "GOLDEN ${group.name}: $cases cases, $failures mismatches" + (if (only.isEmpty()) "" else "; reported, not failing: $only") +
                ", ${NumberFormat.fixed(seconds, 1, false)} s"
        }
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
 * A well holding [values], in order, in every double it saves (a value whose last bit is set leaves a nullable one
 * empty), plus five typed sheet inputs, saved as the app saves wells and read back. Shown: the saved text, one number
 * a line, and whether it reads back as the same well.
 */
private fun savedWell(values: List<Double>): Answer {
    val next = values.iterator()
    fun d() = next.next()
    fun maybe() = d().takeIf { it.toRawBits() and 1L == 0L }
    val data = WellData(
        holeSize = d(), mudWeight = d(), holeMd = d(), holeTvd = d(), casingOd = d(), casingId = d(), shoeMd = d(), shoeTvd = d(),
        inclination = d(), breakpoints = List(4) { Breakpoint(maybe(), maybe()) },
        sidpp = d(), sicp = d(), pitGain = d(), lotEmw = d(), lotMudWeight = d(),
        linerTopMd = d(), linerTopTvd = d(), parentId = d(), parentTopMd = d(), parentTopTvd = d(), parentShoeMd = d(),
        parentShoeTvd = d(), outerId = d(), outerShoeMd = d(), outerShoeTvd = d(),
        pumps = List(3) { Pump(5, PumpAction.SINGLE, d(), d(), d(), d()) },
        scrRows = List(3) { ScrRow(d(), List(3) { d() }) },
        desiredSpm = d(), drillingSpm = d(), requiredGpm = d(), yieldPoint = d(), lossRateBph = d(),
        fann600 = d(), fann300 = d(), fann6 = d(), fann3 = d(),
        string = List(7) { Tubular(it + 1L, TubularType.entries[it], d(), d(), d(), d(), d()) },
        blockWeight = d(), bitFlowRate = d(), nozzles = List(3) { NozzleGroup(it + 1, d()) }, nozzleSlots = List(12) { maybe() },
        pumpOpenArea = d(), pickUpWeight = d(), slackOffWeight = d(), jarFriction = d(), upLatch = d(), downLatch = d(), drag = d(),
        bsrLargeOd = d(), bsrLargeId = d(), bsrSmallOd = d(), bsrSmallId = d(), coriolisIn = d(), coriolisOut = d(),
        tvdSurveyMd = d(), tvdSurveyInc = d(), tvdSurveyTvd = d(), tvdTargetMd = d(),
        mdSurveyMd = d(), mdSurveyInc = d(), mdSurveyTvd = d(), mdTargetTvd = d(),
    )
    val typed = (5..9).associate { CellRef("Kick Tolerance", "C$it") to CellValue.Num(d()) }
    val saved = WellsJson.encode(Wells.single(data, typed))
    val back = WellsJson.decode(saved)?.active
    val same = back != null && back.data == data && back.inputs == typed
    return Answer(saved.replace(",", ",\n") + "\nreads back " + (if (same) "as the same well" else "different"))
}

/** How many doubles [savedWell] takes. */
const val SAVED_WELL_DOUBLES = 143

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
