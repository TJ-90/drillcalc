package com.drillcalc.app.ui.screens

import com.drillcalc.core.KillSheet
import com.drillcalc.core.WellboreConfig
import com.drillcalc.core.WellData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeSearchTest {
    private val well = WellData()

    @Test
    fun commonRigTermsFindTheirCalculators() {
        for ((query, id) in listOf(
            "DD" to "directional-wells",
            "kmw" to "control",
            "SIDPP" to "control",
            "e.c.d." to "mud",
            "TFA" to "bits-lcm",
            "  bottoms / UP " to "circ",
            "equivalent circulating density" to "mud",
            "total flow area" to "bits-lcm",
        )) {
            assertEquals(id, searchHits(query, well).first().opens, query)
        }
    }

    @Test
    fun fieldAndSectionMatchesShowWhyTheyWereFound() {
        val hit = searchHits("directional minimum RPM", well).single()
        assertEquals("directional-wells", hit.opens)
        assertEquals("Minimum RPM", hit.blurb)
        assertEquals("Bit nozzles", searchHits("bit nozzles", well).first { it.opens == "bits-lcm" }.blurb)
    }

    @Test
    fun directTitlesRankAboveMatchingFields() {
        assertEquals("mud", searchHits("mud properties", well).first().opens)
        assertTrue(searchHits(" / - ", well).isEmpty())
        assertTrue(searchHits("directional impossibleword", well).isEmpty())
    }

    @Test
    fun aFieldSharedByVariantsOpensTheLastUsedSheet() {
        val last = mapOf("casing-cementing" to "stab-in-fc-cmt")
        val hit = searchHits("total pumping time", well, last).single { it.module.id == "casing-cementing" }
        assertEquals("stab-in-fc-cmt", hit.opens)
        assertTrue(hit.blurb.contains("Total pumping time"))
    }

    @Test
    fun aPartialVariantTitleOverridesTheLastUsedSheet() {
        val family = "casing-cementing"
        fun find(query: String, last: String) =
            searchHits(query, well, mapOf(family to last)).single { it.module.id == family }.opens
        assertEquals("wiper-plug-cementation", find("wiper", "stab-in-fc-cmt"))
        assertEquals("stab-in-fc-cmt", find("stab", "wiper-plug-cementation"))
    }

    @Test
    fun sharedLabelsDoNotOverrideTheWellsKillSheet() {
        val wells = listOf(
            well to KillSheet.VERTICAL,
            well.copy(wellType = "HORIZONTAL") to KillSheet.DEVIATED,
            well.copy(config = WellboreConfig.LINER_IN_CASING) to KillSheet.LINER,
        )
        for ((data, expected) in wells) {
            for (query in listOf("kill mud weight", "kill pressures", "SIDPP", "SCR", "SCR pressure")) {
                val hit = searchHits(query, data).single { it.module.id == KillSheet.ENTRY_ID }
                val opening = if (hit.opens == KillSheet.ENTRY_ID) KillSheet.pick(data).id else hit.opens
                assertEquals(expected.id, opening, query)
            }
        }
    }

    @Test
    fun familyHitsStayTogetherAndPreferTheCurrentWellUnlessNamed() {
        val deviated = well.copy(wellType = "HORIZONTAL")
        fun kill(query: String) = searchHits(query, deviated).single { it.module.id == KillSheet.ENTRY_ID }
        assertEquals(KillSheet.ENTRY_ID, kill("kill mud").opens)
        assertEquals(KillSheet.DEVIATED.id, kill("SIDPP").opens)
        assertEquals(KillSheet.VERTICAL.id, kill("vertical SIDPP").opens)
        assertEquals(KillSheet.LINER.id, kill("liner SCR pressure").opens)
        assertTrue(searchHits("SCR pressure", well).any { it.opens == "control" })
        assertEquals("stab-in-fc-cmt", searchHits("stab in float collar", well).first().opens)
    }
}
