package com.drillcalc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KillSheetTest {

    private fun well(type: String, config: WellboreConfig) = WellData(wellType = type, config = config)

    /** Every well type with every configuration. The liner sheet reads N70 and the vertical sheet reads neither. */
    @Test
    fun pickFollowsConfigurationThenWellType() {
        val table = mapOf(
            WellboreConfig.CASING_TO_SURFACE to mapOf(
                WellTypes.VERTICAL to KillSheet.VERTICAL,
                "BUILD-HOLD" to KillSheet.DEVIATED,
                "HORIZONTAL" to KillSheet.DEVIATED,
                "S-SHAPED" to KillSheet.DEVIATED,
                "BUILD-HOLD-BUILD" to KillSheet.DEVIATED,
            ),
            WellboreConfig.LINER_IN_CASING to WellTypes.all.associateWith { KillSheet.LINER },
            WellboreConfig.LINER_IN_LINER to WellTypes.all.associateWith { KillSheet.LINER },
        )
        assertEquals(WellboreConfig.entries.toSet(), table.keys)
        table.forEach { (config, expected) ->
            assertEquals(WellTypes.all.toSet(), expected.keys)
            expected.forEach { (type, sheet) -> assertEquals("$type, $config", sheet, KillSheet.pick(well(type, config))) }
        }
    }

    @Test
    fun theWorkbooksDefaultWellOpensTheVerticalSheet() {
        assertEquals(KillSheet.VERTICAL, KillSheet.pick(WellData()))
    }

    /** Excel's = ignores case, and the sheet editor upper-cases what it writes, but a saved value may not be. */
    @Test
    fun wellTypeIsComparedWithoutRegardToCase() {
        assertEquals(KillSheet.VERTICAL, KillSheet.pick(well("vertical", WellboreConfig.CASING_TO_SURFACE)))
        assertEquals(KillSheet.DEVIATED, KillSheet.pick(well("build-hold", WellboreConfig.CASING_TO_SURFACE)))
    }

    /** The workbook's IF(J11="VERTICAL",...) sends anything else down the deviated branch. */
    @Test
    fun aBlankWellTypeIsNotVertical() {
        assertEquals(KillSheet.DEVIATED, KillSheet.pick(well("", WellboreConfig.CASING_TO_SURFACE)))
    }

    @Test
    fun sheetsAreLookedUpById() {
        assertEquals(KillSheet.LINER, KillSheet.byId("liner-kill-sheet"))
        assertNull(KillSheet.byId(KillSheet.ENTRY_ID))
    }

    @Test
    fun theBundledSpecsHaveTheIdsTheEnumNames() {
        val bundled = com.drillcalc.core.spec.SheetSpecs.all.map { it.id }.toSet()
        KillSheet.entries.forEach { assertEquals(it.id, true, it.id in bundled) }
    }
}
