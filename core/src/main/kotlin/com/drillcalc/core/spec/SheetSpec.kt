package com.drillcalc.core.spec

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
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
    val sections: List<Section>,
    /** Guidance from the sheet (notes, rules of thumb), shown behind the info button. */
    val notes: List<String> = emptyList(),
)

@Serializable
data class Section(
    val title: String? = null,
    val footer: String? = null,
    val items: List<Item>,
)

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
) : Item

/** A calculated cell. dp = decimals shown (numbers only); strong = emphasised. */
@Serializable
@SerialName("out")
data class Output(
    val cell: String,
    val label: String,
    val unit: String? = null,
    val dp: Int = 2,
    val strong: Boolean = false,
    val hint: String? = null,
) : Item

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
