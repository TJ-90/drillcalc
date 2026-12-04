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
    fun theThreeSheetsAreOneEntry() {
        KillSheet.entries.forEach { assertEquals(KillSheet.ENTRY_ID, HomeEntries.entryId(it.id)) }
        assertEquals("mud", HomeEntries.entryId("mud"))
        assertEquals("fit-calc", HomeEntries.entryId("fit-calc"))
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

    @Test
    fun toggleAddsAtTheEndThenRemoves() {
        val one = HomeEntries.toggled(emptyList(), "mud")
        val two = HomeEntries.toggled(one, "jar")
        assertEquals(listOf("mud", "jar"), two)
        assertEquals(listOf("jar"), HomeEntries.toggled(two, "mud"))
    }

    @Test
    fun recentsKeepTheLatestFirstWithoutRepeats() {
        var recents = emptyList<String>()
        for (id in listOf("a", "b", "c", "a", "d", "e")) recents = HomeEntries.withRecent(recents, id, limit = 4)
        assertEquals(listOf("e", "d", "a", "c"), recents)
    }

    @Test
    fun savedIdsLoseWhatIsNoLongerKnown() {
        val text = HomeEntries.encode(listOf("mud", "gone", "jar", "mud"))
        assertEquals(listOf("mud", "jar"), HomeEntries.decode(text) { it != "gone" })
        assertEquals(emptyList<String>(), HomeEntries.decode(null) { true })
        assertEquals(emptyList<String>(), HomeEntries.decode("not json") { true })
        assertEquals(emptyList<String>(), HomeEntries.decode("{\"a\":1}") { true })
    }

    // ---- families

    @Test
    fun everyFamilyNamesBundledSheetsOfOneGroupAndNoSheetTwice() {
        val specs = com.drillcalc.core.spec.SheetSpecs.all.associateBy { it.id }
        val variants = Families.all.flatMap { f -> f.variants.map { it.id } }
        assertEquals(variants, variants.distinct())
        Families.all.forEach { f ->
            assertEquals(f.id, true, f.variants.size in 2..3)
            assertEquals(f.id, 1, f.variants.map { requireNotNull(specs[it.id]) { "${it.id} is not a bundled spec" }.group }.distinct().size)
            // An entry id must not be a sheet id: the two share one namespace in favourites and recents.
            assertNull(f.id, specs[f.id])
        }
        assertEquals(Families.all.map { it.id }, Families.all.map { it.id }.distinct())
    }

    @Test
    fun aFamilyIsFoundByItsOwnIdOrByASheet() {
        assertEquals(Families.KILL, Families.of("dev-kill-sheet"))
        assertEquals(Families.KILL, Families.of(KillSheet.ENTRY_ID))
        assertEquals(Families.HYDRAULICING, Families.of("liner-hydraulicing-force"))
        assertNull(Families.of("fit-calc"))
        assertNull(Families.byId("liner-hydraulicing-force"))
        assertEquals("hydraulicing-force", HomeEntries.entryId("csg-hydraulicing-force"))
    }

    @Test
    fun aFamilyOpensOnWhatTheWellCallsForElseOnTheVariantLastUsed() {
        val liner = well(WellTypes.VERTICAL, WellboreConfig.LINER_IN_CASING)
        // The kill sheet follows the well, whatever was open last.
        assertEquals("liner-kill-sheet", Families.KILL.opening(liner, lastUsed = "ver-kill-sheet"))
        assertEquals("ver-kill-sheet", Families.KILL.opening(WellData(), lastUsed = null))
        // The others have nothing in the well data to go by.
        assertEquals("wiper-plug-cementation", Families.CASING_CEMENTING.opening(liner, lastUsed = null))
        assertEquals("stab-in-fc-cmt", Families.CASING_CEMENTING.opening(liner, lastUsed = "stab-in-fc-cmt"))
        assertEquals("wiper-plug-cementation", Families.CASING_CEMENTING.opening(liner, lastUsed = "fit-calc"))
    }

    @Test
    fun aStarGivenToASheetBeforeItJoinedAFamilyIsKept() {
        val saved = HomeEntries.encode(listOf("csg-hydraulicing-force", "mud", "liner-hydraulicing-force", "stab-in-fc-cmt"))
        assertEquals(listOf("hydraulicing-force", "mud", "casing-cementing"), HomeEntries.decode(saved) { true })
    }

    @Test
    fun theVariantLastUsedIsSavedPerFamily() {
        val text = HomeEntries.encodeVariants(mapOf("casing-cementing" to "stab-in-fc-cmt", "liner-cementing" to "fit-calc", "gone" to "x"))
        assertEquals(mapOf("casing-cementing" to "stab-in-fc-cmt"), HomeEntries.decodeVariants(text))
        assertEquals(emptyMap<String, String>(), HomeEntries.decodeVariants(null))
        assertEquals(emptyMap<String, String>(), HomeEntries.decodeVariants("[1]"))
    }
}
