package com.drillcalc.core

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.SheetInputs
import com.drillcalc.core.sheet.WellDataCells
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * One well the user keeps: the shared well inputs ([data]) and what has been typed into sheet calculators
 * ([inputs], the same cell map [SheetInputs] stores). Switching wells swaps both together.
 */
data class SavedWell(
    val id: String,
    val name: String,
    val data: WellData = WellData(),
    val inputs: Map<CellRef, CellValue> = emptyMap(),
)

/**
 * The saved wells and which one is open. There is always at least one well and [activeId] always names one,
 * so callers never handle an empty list. Every operation returns a new [Wells].
 */
data class Wells(val list: List<SavedWell>, val activeId: String) {
    init {
        require(list.isNotEmpty()) { "no wells" }
        require(list.any { it.id == activeId }) { "active well $activeId is not in the list" }
        require(list.map { it.id }.toSet().size == list.size) { "duplicate well ids" }
    }

    val active: SavedWell get() = list.first { it.id == activeId }

    /** [data] and [inputs] stored on the active well: the live state, written back before saving or switching. */
    fun withActive(data: WellData, inputs: Map<CellRef, CellValue>): Wells =
        copy(list = list.map { if (it.id == activeId) it.copy(data = data, inputs = inputs) else it })

    fun select(id: String): Wells = if (list.any { it.id == id }) copy(activeId = id) else this

    /**
     * A new well, which becomes the active one. It starts from the workbook's values, or as a copy of the well
     * [copyOf] names. A blank name becomes "Well N".
     */
    fun add(name: String, copyOf: String? = null): Wells {
        val id = nextId()
        val source = copyOf?.let { c -> list.firstOrNull { it.id == c } }
        val well = SavedWell(id, cleanName(name).ifEmpty { defaultName() }, source?.data ?: WellData(), source?.inputs.orEmpty())
        return Wells(list + well, id)
    }

    fun rename(id: String, name: String): Wells {
        val clean = cleanName(name)
        return if (clean.isEmpty()) this else copy(list = list.map { if (it.id == id) it.copy(name = clean) else it })
    }

    /** Removes a well. The last one is never removed. Deleting the active well opens the one that took its place. */
    fun delete(id: String): Wells {
        val index = list.indexOfFirst { it.id == id }
        if (index < 0 || list.size == 1) return this
        val rest = list.filterIndexed { i, _ -> i != index }
        val active = if (id == activeId) rest[index.coerceAtMost(rest.lastIndex)].id else activeId
        return Wells(rest, active)
    }

    /** The number after the highest "w<number>" id in use, so an id is never reused within one list. */
    private fun nextId(): String = "w" + ((list.mapNotNull { it.id.removePrefix("w").toIntOrNull() }.maxOrNull() ?: 0) + 1)

    private fun defaultName(): String {
        var n = list.size + 1
        while (list.any { it.name == "Well $n" }) n++
        return "Well $n"
    }

    companion object {
        const val MAX_NAME = 40

        fun cleanName(name: String): String = name.trim().take(MAX_NAME).trim()

        /** What a first launch holds: the workbook's own values in one well. */
        fun single(data: WellData = WellData(), inputs: Map<CellRef, CellValue> = emptyMap()): Wells =
            Wells(listOf(SavedWell("w1", "Well 1", data, inputs)), "w1")
    }
}

/** Reading and writing [Wells] as JSON, and the one-time move from the single well older versions saved. */
object WellsJson {
    private val json = Json

    fun encode(wells: Wells): String = JsonObject(
        mapOf(
            "active" to JsonPrimitive(wells.activeId),
            "wells" to JsonArray(
                wells.list.map { w ->
                    JsonObject(
                        mapOf(
                            "id" to JsonPrimitive(w.id),
                            "name" to JsonPrimitive(w.name),
                            "data" to json.parseToJsonElement(WellDataJson.encode(w.data)),
                            "inputs" to json.parseToJsonElement(SheetInputs.encode(w.inputs)),
                        ),
                    )
                },
            ),
        ),
    ).toString()

    /**
     * The wells in [text], or null when none can be read. A well that cannot be read is skipped and the others
     * are kept; a well with a missing or empty name is called "Well N" by its place in the list, and an active id
     * that no longer names a well falls back to the first.
     */
    fun decode(text: String): Wells? = parse(text).wells

    /**
     * Whether saving over [text] (what was stored under the wells key) would lose something: it holds text but
     * [decode] reads none of it, or leaves a well out. The caller keeps a copy before the first save.
     */
    fun losesData(text: String?): Boolean = !text.isNullOrBlank() && parse(text).let { it.wells == null || it.skipped }

    private class Parsed(val wells: Wells?, val skipped: Boolean)

    private fun parse(text: String): Parsed {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return Parsed(null, true)
        val seen = mutableSetOf<String>()
        val entries = (root["wells"] as? JsonArray).orEmpty()
        val wells = entries
            .mapIndexedNotNull { i, e -> runCatching { well(e, i + 1) }.getOrNull() }
            .filter { seen.add(it.id) }
        val skipped = wells.size < entries.size
        if (wells.isEmpty()) return Parsed(null, true)
        // A stored "active" of the wrong shape is no reason to lose the wells; it falls back to the first.
        val active = (root["active"] as? JsonPrimitive)?.contentOrNull
        return Parsed(Wells(wells, wells.firstOrNull { it.id == active }?.id ?: wells.first().id), skipped)
    }

    private fun well(e: JsonElement, position: Int): SavedWell? {
        val o = e.jsonObject
        val id = o["id"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val name = Wells.cleanName(o["name"]?.jsonPrimitive?.contentOrNull.orEmpty()).ifEmpty { "Well $position" }
        // A well whose data cannot be read is dropped rather than replaced by the workbook's values, which would
        // look like a reset the user never asked for.
        val data = WellDataJson.decode(o.getValue("data").toString()) ?: return null
        val inputs = o["inputs"]?.let { SheetInputs.decode(it.toString()) }.orEmpty()
        return SavedWell(id, name, data, inputs.filterKeys { !WellDataCells.isShared(it) })
    }

    /**
     * What to open with: the saved wells, else the single well older versions kept ([legacyData] and [legacySheets]
     * are those two saved texts) as "Well 1", else the workbook's values. Nothing is read twice and nothing is lost
     * to a bad entry: an unreadable legacy well opens as the workbook's values, as it always did.
     */
    fun load(wells: String?, legacyData: String?, legacySheets: String?): Wells {
        wells?.let { decode(it) }?.let { return it }
        val data = legacyData?.let { WellDataJson.decode(it) } ?: WellData()
        // A cell that has since become a shared well input is owned by the data; a stale copy here would mask it.
        val inputs = legacySheets?.let { SheetInputs.decode(it) }.orEmpty().filterKeys { !WellDataCells.isShared(it) }
        return Wells.single(data, inputs)
    }
}
