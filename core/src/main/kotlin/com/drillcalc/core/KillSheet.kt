package com.drillcalc.core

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
