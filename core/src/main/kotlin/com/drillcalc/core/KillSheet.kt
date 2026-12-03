package com.drillcalc.core

import kotlinx.serialization.builtins.ListSerializer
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

/** What the home screen remembers between launches: favourites and recents, as lists of entry ids. */
object HomeEntries {
    /** The three kill sheets are one entry; every other calculator is its own. */
    fun entryId(calculatorId: String): String =
        if (KillSheet.byId(calculatorId) != null) KillSheet.ENTRY_ID else calculatorId

    /** [ids] with the entry added at the end, or removed if already there. */
    fun toggled(ids: List<String>, entry: String): List<String> =
        if (entry in ids) ids - entry else ids + entry

    /** [ids] with the entry moved to the front (most recent first), keeping at most [limit]. */
    fun withRecent(ids: List<String>, entry: String, limit: Int): List<String> =
        (listOf(entry) + ids.filter { it != entry }).take(limit)

    fun encode(ids: List<String>): String = Json.encodeToString(ListSerializer(String.serializer()), ids)

    /** Saved ids that [isKnown] still accepts; unreadable text gives an empty list. */
    fun decode(text: String?, isKnown: (String) -> Boolean): List<String> {
        if (text == null) return emptyList()
        val saved = runCatching { Json.decodeFromString(ListSerializer(String.serializer()), text) }.getOrDefault(emptyList())
        return saved.filter(isKnown).distinct()
    }
}
