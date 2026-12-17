package com.drillcalc.core

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.Workbook
import com.drillcalc.core.spec.Input
import com.drillcalc.core.spec.Link
import com.drillcalc.core.spec.SheetSpec
import com.drillcalc.core.spec.Pick
import com.drillcalc.core.spec.SheetSpecs
import com.drillcalc.core.spec.Table
import com.drillcalc.core.spec.pickTable
import com.drillcalc.core.spec.range
import com.drillcalc.core.spec.ref
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/** Only the presence of a reading is tracked separately. An entered zero is different from an empty box. */
object KickReadings {
    val shutIn = setOf("D11", "D12", "D13")
    val pressures = (21..23).flatMap { row -> "BCD".map { "$it$row" } }.toSet()
    val addresses = shutIn + pressures
    val influx = CellRef("Influx Analysis", "C6")

    private val shutInLinks = mapOf(
        "Ver KILL SHEET" to setOf("C57", "G57", "K57"),
        "Dev KILL SHEET" to setOf("B52", "F52", "J52"),
        "Liner KILL SHEET" to setOf("C69", "H69", "L69"),
    )

    fun inputSection(spec: SheetSpec): Int {
        val links = shutInLinks[spec.sheet] ?: return -1
        return spec.sections.indexOfFirst { section ->
            section.items.mapNotNull { (it as? Link)?.cell }.toSet() == links
        }
    }

    private val aliases = buildMap {
        fun chart(sheet: String, columns: String, start: Int) {
            for (column in columns) for (i in 0..2) put(CellRef(sheet, "$column${start + i}"), "$column${21 + i}")
        }
        chart("Ver KILL SHEET", "BC", 15)
        chart("Dev KILL SHEET", "BCD", 14)
    }

    fun chartAddress(ref: CellRef): String? = aliases[ref]

    private val sessionKeys = buildSet {
        addresses.forEach { add("INPUT DATA!$it") }
        add("INPUT DATA!D39")
        add("Influx Analysis!C6")
        aliases.keys.forEach { add("${it.sheet}!${it.addr}") }
        fun cells(sheet: String, names: String) = names.split(' ').forEach { add("$sheet!$it") }
        shutInLinks.forEach { (sheet, links) -> links.forEach { add("$sheet!$it") } }
        cells("Ver KILL SHEET", "G59")
        cells("Dev KILL SHEET", "B17 B53")
        cells("Liner KILL SHEET", "C11")
        cells("Volumetric Method", "C5 C6 C16")
        cells("Influx Analysis", "C5 C7")
    }.mapTo(mutableSetOf()) { it.uppercase() }

    internal fun volatile(key: String) = key.uppercase().replace("$", "") in sessionKeys

    fun withoutPressures(data: WellData) = data.copy(
        scrRows = data.scrRows.map { it.copy(pressures = listOf(0.0, 0.0, 0.0)) },
    )

    fun clear(data: WellData) = withoutPressures(data).copy(sidpp = 0.0, sicp = 0.0, pitGain = 0.0)

    fun clear(well: SavedWell): SavedWell = well.copy(
        data = clear(well.data),
        inputs = well.inputs.filterKeys { !volatile("${it.sheet}!${it.addr}") },
    )
}

data class PhoneWells(val wells: Wells, val checks: Map<String, Map<String, Long>> = emptyMap()) {
    fun encode(): String {
        val root = Json.parseToJsonElement(WellsJson.encode(wells)).jsonObject
        val checkedAt = JsonObject(checks.mapValues { (_, screens) ->
            JsonObject(screens.mapValues { JsonPrimitive(it.value) })
        })
        return scrub(JsonObject(root + ("checkedAt" to checkedAt))).toString()
    }

    companion object {
        const val KEY = "wells_v1"
        private const val BACKUP = "wells_v1_unreadable"
        private const val LEGACY_DATA = "well_data_v1"
        private const val LEGACY_SHEETS = "sheet_inputs_v1"

        fun empty() = PhoneWells(Wells.single(KickReadings.clear(WellData())))

        /** Every replacement is a redaction of that key's own text, never a partial decode of the wells. */
        fun read(get: (String) -> String?, put: (String, String) -> Unit): PhoneWells {
            fun clean(key: String): JsonObject? {
                val raw = get(key) ?: return null
                val source = Json.parseToJsonElement(raw).jsonObject
                val safe = scrub(source)
                if (source != safe) put(key, safe.toString())
                return safe
            }
            val backup = runCatching { clean(BACKUP) }
            val legacyData = runCatching { clean(LEGACY_DATA) }
            val legacyInputs = runCatching { clean(LEGACY_SHEETS) }
            val saved = clean(KEY)
            val data = if (saved == null) legacyData.getOrThrow() else null
            val inputs = if (saved == null) legacyInputs.getOrThrow() else null
            if (saved != null) {
                if (WellsJson.losesData(saved.toString())) {
                    if (backup.getOrNull() == null && backup.isSuccess) put(BACKUP, saved.toString())
                    error("Some saved wells could not be read")
                }
                for (entry in saved.getValue("wells").jsonArray) {
                    entry.jsonObject["inputs"]?.let { checkInputs(it.jsonObject) }
                }
            } else {
                if (data != null) requireNotNull(WellDataJson.decode(data.toString()))
                if (inputs != null) checkInputs(inputs)
                if (data == null && inputs == null) return empty()
            }
            val wells = WellsJson.load(saved?.toString(), data?.toString(), inputs?.toString())
            val restored = wells.copy(list = wells.list.map { validate(KickReadings.clear(it)) })
            val checks = saved?.get("checkedAt")?.jsonObject?.mapValues { (_, times) ->
                times.jsonObject.mapValues { it.value.jsonPrimitive.long }
            } ?: restored.list.associate { it.id to ScreenInputs.undated(it) }
            return PhoneWells(restored, checks)
        }

        private fun checkInputs(inputs: JsonObject) {
            require(inputs.all { (key, value) -> '!' in key && value is JsonPrimitive })
        }

        private val privateFields = setOf("sidpp", "sicp", "pitGain")

        private fun scrub(source: JsonObject): JsonObject {
            fun clean(value: JsonElement): JsonElement = when (value) {
                is JsonArray -> JsonArray(value.map(::clean))
                is JsonObject -> JsonObject(
                    value.filterKeys { it !in privateFields && ('!' !in it || !KickReadings.volatile(it)) }
                        .mapValues { (key, item) -> if (key == "pressures") JsonArray(emptyList()) else clean(item) },
                )
                else -> value
            }
            return clean(source).jsonObject
        }

        private fun validate(well: SavedWell): SavedWell {
            val d = well.data
            val defaults = WellData()
            require(d.pumps.size == 3 && d.scrRows.size == 3)
            val data = d.copy(
                wellType = d.wellType.takeIf { it in WellTypes.all } ?: defaults.wellType,
                killPump = d.killPump.takeIf { it in d.pumps.indices } ?: defaults.killPump,
                killScr = d.killScr.takeIf { it in d.scrRows.indices } ?: defaults.killScr,
                desiredPump = d.desiredPump.takeIf { it in d.pumps.indices } ?: defaults.desiredPump,
                desiredBaseScr = d.desiredBaseScr.takeIf { it in d.scrRows.indices } ?: defaults.desiredBaseScr,
            )
            if (well.inputs.isEmpty()) return well.copy(data = data)
            val typed = well.inputs.toMutableMap()
            fun checkChoice(ref: CellRef, choices: List<String>) {
                val saved = typed[ref] ?: return
                val legal = choices.any { choice ->
                    when (saved) {
                        is CellValue.Num -> choice.toDoubleOrNull() == saved.v
                        is CellValue.Text -> choice == saved.s
                        else -> false
                    }
                }
                if (!legal) typed.remove(ref)
            }
            for (spec in SheetSpecs.all) for (section in spec.sections) for (item in section.items) {
                when (item) {
                    is Input -> if (item.kind == "choice") checkChoice(spec.ref(item.cell), item.choices)
                    is Table -> for (col in item.columns) if (col.kind == "choice") {
                        for (row in item.firstRow..item.lastRow) checkChoice(spec.ref("${col.col}$row"), col.choices)
                    }
                    is Pick -> {
                        val ref = spec.ref(item.cell)
                        val saved = typed[ref] ?: continue
                        val calc = Workbook.bundled().calc()
                        val cells = spec.range(item.value) + item.by.flatMap { spec.range(it.range) }
                        val table = spec.pickTable(item, cells.associateWith { calc.value(it) })
                        if (table.choicesOf(table.rowOf(saved)).any { it == null }) typed.remove(ref)
                    }
                    else -> Unit
                }
            }
            return well.copy(data = data, inputs = typed)
        }
    }
}
