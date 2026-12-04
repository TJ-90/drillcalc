package com.drillcalc.core

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * The workbook has one kill sheet per kind of well; the app shows them as a single "Kill sheet" that
 * opens the one the well data calls for.
 */
enum class KillSheet(val id: String, val label: String) {
    VERTICAL("ver-kill-sheet", "Vertical"),
    DEVIATED("dev-kill-sheet", "Deviated"),
    LINER("liner-kill-sheet", "Liner");

    companion object {
        /** Id of the single home entry, used for favourites and recents. */
        const val ENTRY_ID = "kill-sheet"

        /**
         * The sheet for a well, by the same tests the workbook makes: the liner sheet when N70 is anything other
         * than "Casing to surface", else the vertical sheet when J11 is VERTICAL (Excel compares text without
         * regard to case), else the deviated sheet. A blank J11 is not VERTICAL, so it takes the deviated sheet.
         */
        fun pick(d: WellData): KillSheet = when {
            d.config != WellboreConfig.CASING_TO_SURFACE -> LINER
            d.wellType.equals(WellTypes.VERTICAL, ignoreCase = true) -> VERTICAL
            else -> DEVIATED
        }

        fun byId(id: String): KillSheet? = entries.firstOrNull { it.id == id }
    }
}

/** One of the sheets a [Family] stands for, with the short name its switch shows. */
data class Variant(val id: String, val label: String)

/**
 * Sheets that do the same job for different cases, shown on the home screen as one entry with a switch between
 * them. [suggest] names the variant the well data calls for, where the well data can tell; a family without it
 * opens on the variant last used. [icon] and [tint] are names from the tables a sheet spec uses.
 */
class Family(
    val id: String,
    val title: String,
    val blurb: String,
    val icon: String,
    val tint: String,
    val variants: List<Variant>,
    val suggest: ((WellData) -> String)? = null,
) {
    fun has(calculatorId: String): Boolean = variants.any { it.id == calculatorId }

    /** The variant to open: the one the well calls for, else the one [lastUsed], else the first. */
    fun opening(d: WellData, lastUsed: String?): String =
        suggest?.invoke(d) ?: lastUsed?.takeIf(::has) ?: variants.first().id
}

object Families {
    val KILL = Family(
        KillSheet.ENTRY_ID, "Kill sheet", "Kill mud, ICP, FCP and step-down", "calculate", "orange",
        KillSheet.entries.map { Variant(it.id, it.label) },
    ) { KillSheet.pick(it).id }

    val FASDRILL = Family(
        "fasdrill-squeeze", "Fasdrill squeeze", "Squeeze through a Fasdrill / EZSV, and its step-down", "hardware", "indigo",
        listOf(Variant("fasdrill", "Squeeze job"), Variant("step-down-fasdrill", "Step-down")),
    )

    val LINER_CEMENTING = Family(
        "liner-cementing", "Liner cementation", "Slurry, sacks and displacement for a liner job", "layers", "teal",
        listOf(Variant("liner-cementation", "Standard"), Variant("liner-cementation-gotnia", "Gotnia")),
    )

    val CASING_CEMENTING = Family(
        "casing-cementing", "Casing cementation", "Wiper plug or stab-in: slurry, sacks and displacement", "plumbing", "indigo",
        listOf(Variant("wiper-plug-cementation", "Wiper plug"), Variant("stab-in-fc-cmt", "Stab-in")),
    )

    val HYDRAULICING = Family(
        "hydraulicing-force", "Hydraulicing force", "Will the casing or liner float while cementing?", "compress", "indigo",
        listOf(Variant("csg-hydraulicing-force", "Casing"), Variant("liner-hydraulicing-force", "Liner")),
    )

    val all = listOf(KILL, FASDRILL, LINER_CEMENTING, CASING_CEMENTING, HYDRAULICING)

    fun byId(id: String): Family? = all.firstOrNull { it.id == id }

    /** The family a calculator belongs to, named by its own id or by one of its sheets. */
    fun of(calculatorId: String): Family? = all.firstOrNull { it.id == calculatorId || it.has(calculatorId) }
}

/** What the home screen remembers between launches: favourites and recents, as lists of entry ids. */
object HomeEntries {
    /** The sheets of a family are one entry; every other calculator is its own. */
    fun entryId(calculatorId: String): String = Families.of(calculatorId)?.id ?: calculatorId

    /** [ids] with the entry added at the end, or removed if already there. */
    fun toggled(ids: List<String>, entry: String): List<String> =
        if (entry in ids) ids - entry else ids + entry

    /** [ids] with the entry moved to the front (most recent first), keeping at most [limit]. */
    fun withRecent(ids: List<String>, entry: String, limit: Int): List<String> =
        (listOf(entry) + ids.filter { it != entry }).take(limit)

    fun encode(ids: List<String>): String = Json.encodeToString(ListSerializer(String.serializer()), ids)

    /**
     * Saved ids that [isKnown] still accepts; unreadable text gives an empty list. An id saved before its sheet
     * joined a family reads as the family's entry, so a star given to one sheet is not lost.
     */
    fun decode(text: String?, isKnown: (String) -> Boolean): List<String> {
        if (text == null) return emptyList()
        val saved = runCatching { Json.decodeFromString(ListSerializer(String.serializer()), text) }.getOrDefault(emptyList())
        return saved.map(::entryId).filter(isKnown).distinct()
    }

    /** The variant each family was last opened on, by family id; unreadable text gives none. */
    fun decodeVariants(text: String?): Map<String, String> {
        if (text == null) return emptyMap()
        val saved = runCatching { Json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), text) }.getOrDefault(emptyMap())
        return saved.filter { (family, variant) -> Families.byId(family)?.has(variant) == true }
    }

    fun encodeVariants(variants: Map<String, String>): String =
        Json.encodeToString(MapSerializer(String.serializer(), String.serializer()), variants)
}
