package com.drillcalc.core.spec

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import kotlinx.serialization.json.Json

/**
 * How one workbook sheet is presented as a calculator. The numbers come from the workbook's own
 * formulas (see com.drillcalc.core.sheet); a spec only says which cells to show, where, and what
 * to call them. Specs live in resources/com/drillcalc/core/specs/<id>.json and are checked by
 * tools/sheetspec/validate.py.
 *
 * Cell addresses are A1 addresses on [sheet]; "Other Sheet!B7" addresses another sheet.
 */
@Serializable
data class SheetSpec(
    /** Sheet name exactly as in the workbook. */
    val sheet: String,
    /** Stable id, also the resource file name. */
    val id: String,
    val title: String,
    /** One line under the title on the home screen. */
    val blurb: String,
    /** Home-screen category, one of [Groups]. */
    val group: String,
    /** Icon name, one of the names in the app's icon table. */
    val icon: String = "calculate",
    /** Tint name: red, orange, yellow, green, mint, teal, cyan, blue, indigo, purple, pink, brown, gray. */
    val tint: String = "blue",
    /** The headline result shown large at the top. */
    val hero: Output? = null,
    /**
     * The results to read first, shown under the headline before any input: the cells of `out` items further down,
     * in the order to show them. Each row is the item's own, so it reads the same in both places.
     */
    val key: List<String> = emptyList(),
    val sections: List<Section>,
    /** Guidance from the sheet (notes, rules of thumb), shown behind the info button. */
    val notes: List<String> = emptyList(),
) {
    /**
     * True when the sheet has sections for particular cases and, with the sheet evaluated, none of them applies:
     * the cell that chooses is in error or reads as none of them. The screen says so instead of showing a gap.
     */
    fun noCaseApplies(values: Map<CellRef, CellValue>): Boolean =
        values.isNotEmpty() && sections.any { it.whenIs != null } && sections.none { it.whenIs != null && it.applies(this, values) }

    /**
     * The [key] results on screen for these values: each cell's row, taken from a section whose case applies. A cell
     * listed for a case that does not apply gives no row, so a sheet can list the same result once per case.
     */
    fun keyResults(values: Map<CellRef, CellValue>): List<Output> {
        val onScreen = sections.filter { !it.detail && it.applies(this, values) }.flatMap { it.items }.filterIsInstance<Output>().filter { !it.detail }
        return key.mapNotNull { cell -> onScreen.firstOrNull { it.cell == cell } }
    }

    companion object {
        const val KEY_TITLE = "Key results"
        const val NO_CASE = "No case applies to these inputs, so its results are not shown. Check the inputs."
    }
}

/**
 * [whenIs] = shown only while a workbook cell says this case applies (a sheet that works three cases side by side
 * shows the one the inputs select). [detail] = working: folded away behind its title until the user opens it.
 */
@Serializable
data class Section(
    val title: String? = null,
    val footer: String? = null,
    val items: List<Item>,
    @SerialName("when") val whenIs: Condition? = null,
    val detail: Boolean = false,
) {
    /** Whether the section is on screen for these values. Nothing is known before the sheet has been evaluated. */
    fun applies(spec: SheetSpec, values: Map<CellRef, CellValue>): Boolean = whenIs?.holds(values[spec.ref(whenIs.cell)]) ?: true
}

/** True while [cell] reads as one of [entries], each written as a [ToneRule] entry is. */
@Serializable
data class Condition(val cell: String, @SerialName("is") val entries: List<String>) {
    fun holds(value: CellValue?): Boolean = entries.any { Match.rank(it, value) != null }
}

@Serializable
sealed interface Item

/**
 * A cell the user types into: a constant in the workbook, or a formula with no references.
 * kind: number (default) | text | choice | datetime (an Excel date-time serial).
 */
@Serializable
@SerialName("in")
data class Input(
    val cell: String,
    val label: String,
    val unit: String? = null,
    val kind: String = "number",
    val choices: List<String> = emptyList(),
    /** Small text under the label. */
    val hint: String? = null,
    /** Working (a conversion factor nobody changes): folded behind "Show working". */
    val detail: Boolean = false,
    /**
     * The INPUT DATA cell that holds the same quantity for the whole well ("D9" for the casing shoe MD), in the same
     * unit. The screen offers the well's value; the input changes only when the user takes it. See [WellFill].
     */
    val well: String? = null,
) : Item

/**
 * A calculated cell. dp = decimals shown (numbers only); strong = emphasised; tone = coloured by what the workbook
 * says about it; detail = an intermediate step, folded behind "Show working".
 */
@Serializable
@SerialName("out")
data class Output(
    val cell: String,
    val label: String,
    val unit: String? = null,
    val dp: Int = 2,
    val strong: Boolean = false,
    val hint: String? = null,
    val tone: ToneRule? = null,
    val detail: Boolean = false,
) : Item {
    /** The colour this result earns for the sheet's current [values], or null for none. */
    fun toneOf(spec: SheetSpec, values: Map<CellRef, CellValue>): Tone? = tone?.of(values[spec.ref(tone.cell ?: cell)])
}

/** What a result says about the job. The screen shows good in green, warn in amber and bad in red. */
enum class Tone { GOOD, WARN, BAD }

/**
 * Colours a result by a verdict the workbook already gives; the app never judges a number itself. Each list holds
 * what the judged cell reads as for that tone: the start of its text ("POOR" fits "POOR - INCREASE GPM", any case), a
 * comparison for a number (">0", "<=1.2"), or "*" for any other text. [cell] is the cell judged when it is not the
 * result's own (a flow ratio coloured by the status cell beside it). No fit, an empty cell or an error: no colour.
 */
@Serializable
data class ToneRule(
    val cell: String? = null,
    val good: List<String> = emptyList(),
    val warn: List<String> = emptyList(),
    val bad: List<String> = emptyList(),
) {
    /** The closest fit wins ("OK" beats "*"); between equal fits the worse tone does. */
    fun of(value: CellValue?): Tone? =
        listOf(Tone.BAD to bad, Tone.WARN to warn, Tone.GOOD to good)
            .flatMap { (tone, entries) -> entries.mapNotNull { e -> Match.rank(e, value)?.let { tone to it } } }
            .maxByOrNull { it.second }?.first
}

/** How a [ToneRule] or [Condition] entry is read against a cell. */
object Match {
    const val ANY = "*"
    private val COMPARE = Regex("""^(<=|>=|<>|<|>|=)\s*(-?\d+(?:\.\d+)?)$""")

    fun isComparison(entry: String): Boolean = COMPARE.matches(entry.trim())

    /** Null when [entry] does not fit [value]; otherwise how closely it does (a longer text fit is closer). */
    fun rank(entry: String, value: CellValue?): Int? {
        val e = entry.trim()
        val compare = COMPARE.matchEntire(e)
        return when (value) {
            is CellValue.Num -> compare?.let { m -> 1.takeIf { holds(value.v, m.groupValues[1], m.groupValues[2].toDouble()) } }
            is CellValue.Text -> {
                val text = value.s.trim()
                when {
                    text.isEmpty() || e.isEmpty() || compare != null -> null
                    e == ANY -> 0
                    text.startsWith(e, ignoreCase = true) -> e.length
                    else -> null
                }
            }
            else -> null
        }
    }

    private fun holds(v: Double, op: String, n: Double): Boolean = when (op) {
        "<" -> v < n
        "<=" -> v <= n
        ">" -> v > n
        ">=" -> v >= n
        "=" -> v == n
        else -> v != n
    }
}

/**
 * A cell that only repeats a cell of another sheet (="INPUT DATA"!D15). Shown with a link mark;
 * editable when the source is one of the shared well inputs. override = the sheet means this cell to be
 * typed over (a measured value in place of the nominal one): it follows the source until a value is typed.
 */
@Serializable
@SerialName("link")
data class Link(
    val cell: String,
    val label: String,
    val unit: String? = null,
    val dp: Int = 2,
    val override: Boolean = false,
    val detail: Boolean = false,
) : Item

/**
 * A message the workbook raises itself: [cell] holds text, empty (or a formula that gives "") while all is well and
 * the message when it is not. The screen shows it only then, as a warning row; see [Check.message].
 */
@Serializable
@SerialName("check")
data class Check(val cell: String, val level: CheckLevel = CheckLevel.WARN) : Item {
    /**
     * The text to show for the cell's current [value], or null when there is nothing to warn about. A stop whose
     * cell is in error says so: its silence would read as "all clear". A warning stays quiet on an error.
     */
    fun message(value: CellValue?): String? = when {
        value is CellValue.Err && level == CheckLevel.STOP -> "Could not check (${value.code})"
        else -> (value as? CellValue.Text)?.s?.trim()?.takeIf { it.isNotEmpty() }
    }
}

/**
 * An input chosen from a table instead of typed: [cell] receives the entry of the table row the user picks, from the
 * [value] range. Each [by] entry is a column of that table, one picker per entry, narrowing in order (flange size,
 * then the pressure ratings that size comes in). Ranges are as long as [value] and may name another sheet
 * ("Sheet1!A2:A66"); see [PickTable] for how a choice becomes a row.
 */
@Serializable
@SerialName("pick")
data class Pick(
    val cell: String,
    /** What is being chosen, for the report and screen readers. */
    val label: String,
    val value: String,
    val by: List<PickBy>,
) : Item {
    init {
        require(by.isNotEmpty()) { "pick $cell needs at least one \"by\" column" }
    }
}

@Serializable
data class PickBy(val label: String, val range: String, val unit: String? = null)

/** How serious a [Check] is: "warn" is amber, "stop" red. */
@Serializable
enum class CheckLevel {
    @SerialName("warn") WARN,
    @SerialName("stop") STOP,
}

/**
 * A block of rows. Each cell is an input when the workbook holds a constant (or nothing) there and a
 * result when it holds a formula. layout: grid (columns side by side) | cards (one card per row, for
 * wide rows). grow = show rows only up to the last one with data, plus one empty row to add the next.
 * readOnly = a reference table: constants are shown as plain text, not as inputs.
 * trim = hide trailing rows whose cells are all empty (a schedule whose formulas run out before the last row).
 */
@Serializable
@SerialName("table")
data class Table(
    val columns: List<Column>,
    val firstRow: Int,
    val lastRow: Int,
    val layout: String = "grid",
    val grow: Boolean = false,
    /** For cards: the column whose value titles each card. */
    val titleColumn: String? = null,
    val readOnly: Boolean = false,
    val trim: Boolean = false,
) : Item

@Serializable
data class Column(
    /** Column letter. */
    val col: String,
    val head: String,
    val unit: String? = null,
    val dp: Int = 2,
    /** number | text | choice | datetime — how inputs in this column are edited; label = constants shown as plain text. */
    val kind: String = "number",
    val choices: List<String> = emptyList(),
)

@Serializable
@SerialName("note")
data class Note(val text: String) : Item

/** A line chart of result ranges, e.g. x = "B15:B45", series = [{range: "C15:C45", label: "Expected"}]. */
@Serializable
@SerialName("chart")
data class Chart(
    val x: String,
    val series: List<Series>,
    val xLabel: String? = null,
    val yLabel: String? = null,
) : Item

@Serializable
data class Series(val range: String, val label: String)

/**
 * A drawing of a cement plug set through open-ended pipe: the hole around the plug, the casing [shoe], the cement
 * standing at [topPipeIn] while the pipe is in and settling to [top] once it is pulled. Each is a cell holding a
 * depth; see [PlugScene] for what is drawn.
 */
@Serializable
@SerialName("plug")
data class Plug(val shoe: String, val bottom: String, val top: String, val topPipeIn: String) : Item {
    fun scene(spec: SheetSpec, values: Map<CellRef, CellValue>): PlugScene? {
        fun depth(cell: String) = (values[spec.ref(cell)] as? CellValue.Num)?.v
        return PlugScene.of(depth(shoe), depth(bottom), depth(top), depth(topPipeIn))
    }
}

/** The sheet's own figure, by name: see [Figure]. It sits where the sheet's author put it, above the values it explains. */
@Serializable
@SerialName("figure")
data class FigureRef(val name: String) : Item {
    fun figure(): Figure? = Figures.byName(name)
}

/**
 * A drawing of the hole with what stands in it: fluids as bands at the depths the sheet gives. [bottom] is the
 * deepest point drawn, [shoe] where the casing already in the hole ends (open hole below it), [string] the pipe,
 * casing or liner run in the hole. Every address is a cell holding a depth, all measured the same way (all MD or
 * all TVD); see [BoreScene] for what is drawn.
 */
@Serializable
@SerialName("bore")
data class Bore(
    val bottom: String,
    val shoe: BoreMark? = null,
    val string: BoreString? = null,
    val fluids: List<BoreFluid>,
    val marks: List<BoreMark> = emptyList(),
    val unit: String = "ft",
    /**
     * Draw from the casing shoe down, however far above the fluids it is. Without it the drawing closes in on the
     * fluids, which makes a short column (an influx of a hundred feet) look as tall as the hole.
     */
    val fromShoe: Boolean = false,
) : Item {
    /** Every cell the drawing reads. */
    fun cells(): List<String> = listOfNotNull(bottom, shoe?.depth, string?.bottom, string?.top) +
        fluids.flatMap { listOfNotNull(it.bottom, it.top, it.length) } + marks.map { it.depth }

    fun scene(spec: SheetSpec, values: Map<CellRef, CellValue>): BoreScene? {
        fun depth(cell: String?) = cell?.let { (values[spec.ref(it)] as? CellValue.Num)?.v }
        return BoreScene.of(
            bottom = depth(bottom),
            shoe = shoe?.let { s -> depth(s.depth)?.let { BoreScene.Mark(s.label, it) } },
            string = string?.let { s ->
                val base = depth(s.bottom)
                val top = if (s.top == null) 0.0 else depth(s.top)
                if (base == null || top == null) null else BoreScene.Pipe(s.label, top, base)
            },
            fluids = fluids.mapNotNull { f ->
                val base = depth(f.bottom) ?: return@mapNotNull null
                // A height the sheet gives is drawn up from the fluid's base; the height itself is what is named.
                val length = if (f.length != null) depth(f.length) ?: return@mapNotNull null else null
                val top = if (length != null) base - length else depth(f.top) ?: return@mapNotNull null
                BoreScene.Fluid(f.label, f.kind, f.where, top, base, length, f.callout)
            },
            marks = marks.mapNotNull { m -> depth(m.depth)?.let { BoreScene.Mark(m.label, it) } },
            unit = unit,
            fromShoe = fromShoe,
        )
    }
}

/** A depth the drawing names: a float collar, a liner top. */
@Serializable
data class BoreMark(val label: String, val depth: String)

/** What is run in the hole. [top] is where it starts when that is not surface (a liner). */
@Serializable
data class BoreString(val label: String, val bottom: String, val top: String? = null)

/**
 * One fluid: from [bottom] up to [top], or up by [length] where the sheet gives a height and not a depth. [where]
 * says which part of the hole it fills. callout = name its top (or its length) beside the drawing.
 */
@Serializable
data class BoreFluid(
    val label: String,
    val kind: FluidKind,
    val bottom: String,
    val top: String? = null,
    val length: String? = null,
    val where: FluidWhere = FluidWhere.ANNULUS,
    val callout: Boolean = true,
) {
    init {
        require((top == null) != (length == null)) { "bore fluid \"$label\" needs \"top\" or \"length\", not both" }
    }
}

@Serializable
enum class FluidKind {
    @SerialName("lead") LEAD,
    @SerialName("tail") TAIL,
    @SerialName("cement") CEMENT,
    @SerialName("spacer") SPACER,
    @SerialName("pill") PILL,
    @SerialName("influx") INFLUX,
}

/** The part of the hole a fluid fills: around the string, inside it, or the whole hole where no string reaches. */
@Serializable
enum class FluidWhere {
    @SerialName("annulus") ANNULUS,
    @SerialName("string") STRING,
    @SerialName("hole") HOLE,
}

/** An item that is working rather than something to act on. */
val Item.isDetail: Boolean
    get() = when (this) {
        is Input -> detail
        is Output -> detail
        is Link -> detail
        else -> false
    }

object Groups {
    const val WELL_CONTROL = "Well control"
    const val HYDRAULICS = "Hydraulics & hole cleaning"
    const val MUD = "Mud & losses"
    const val CEMENTING = "Cementing"
    const val CASING = "Casing & liner"
    const val STUCK_PIPE = "Stuck pipe & fishing"
    const val TOOLS = "Tools & reference"
    val all = listOf(WELL_CONTROL, HYDRAULICS, MUD, CEMENTING, CASING, STUCK_PIPE, TOOLS)
}

object SheetSpecs {
    private val json = Json { ignoreUnknownKeys = false; classDiscriminator = "type" }

    fun parse(text: String): SheetSpec = json.decodeFromString(SheetSpec.serializer(), text)

    /** Every bundled spec, in the order of specs/index.json. */
    val all: List<SheetSpec> by lazy {
        val index = SheetSpecs::class.java.getResourceAsStream("/com/drillcalc/core/specs/index.json")
            ?: return@lazy emptyList()
        val ids = Json.decodeFromString<List<String>>(index.bufferedReader().use { it.readText() })
        ids.map { id ->
            val stream = requireNotNull(SheetSpecs::class.java.getResourceAsStream("/com/drillcalc/core/specs/$id.json")) { "missing spec $id" }
            parse(stream.bufferedReader().use { it.readText() })
        }
    }

    fun byId(id: String): SheetSpec? = all.firstOrNull { it.id == id }
}
