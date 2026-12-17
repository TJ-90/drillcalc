package com.drillcalc.core

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.SheetInputs
import com.drillcalc.core.sheet.Workbook
import com.drillcalc.core.spec.Link
import com.drillcalc.core.spec.SheetSpecs
import com.drillcalc.core.spec.linkTarget
import com.drillcalc.core.spec.ref
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhoneWellsTest {
    private val mud = CellRef("Mud Engg Calc", "B2")
    private val fit = CellRef("FIT CALC", "A23")
    private val chart = CellRef("Dev KILL SHEET", "B14")
    private val readings = WellData(
        sidpp = 91001.0, sicp = 91002.0, pitGain = 91003.0, mudWeight = 14.5,
        scrRows = List(3) { ScrRow(22.0 + it, listOf(91004.0, 91005.0, 91006.0)) },
    )
    private val edits = mapOf(
        mud to CellValue.Text("SG"), fit to CellValue.Num(42.0),
        chart to CellValue.Num(91007.0), KickReadings.influx to CellValue.Num(91008.0),
    )

    @Test
    fun redactsInactiveWellsBackupsAndBothLegacyKeysOnRead() {
        val old = WellsJson.encode(Wells.single(readings, edits).add("South"))
        val disk = mutableMapOf(
            PhoneWells.KEY to old, "wells_v1_unreadable" to old,
            "well_data_v1" to WellDataJson.encode(readings), "sheet_inputs_v1" to SheetInputs.encode(edits),
        )
        val restored = PhoneWells.read(disk::get, disk::set)
        for (raw in disk.values) assertFalse("9100" in raw)
        val north = restored.wells.list.first()
        assertEquals(14.5, north.data.mudWeight)
        assertEquals(23.0, north.data.scrRows[1].spm)
        assertEquals(listOf(0.0, 0.0, 0.0), north.data.scrRows[1].pressures)
        assertEquals(0.0, north.data.sidpp)
        assertEquals(mapOf(mud to edits.getValue(mud), fit to edits.getValue(fit)), north.inputs)
        assertEquals(0L, restored.checks.getValue("w1")["mud"])
        assertTrue(restored.checks.getValue("w2").isEmpty())
    }

    @Test
    fun checksRoundTripBesideEachWellsValuesWithoutLeakingSessionReadings() {
        val checks = mapOf("w1" to mapOf("mud" to 38L), "w2" to mapOf("mud" to 92L))
        val wells = Wells.single(readings, edits).add("South", "w1")
        val text = PhoneWells(wells, checks).encode()
        assertFalse("9100" in text)
        val disk = mutableMapOf(PhoneWells.KEY to text)
        val restored = PhoneWells.read(disk::get, disk::set)
        assertEquals(checks, restored.checks)
        assertEquals("w2", restored.wells.activeId)
        assertEquals(KickReadings.clear(wells.active), restored.wells.active)
        assertEquals(text, restored.encode())
    }

    @Test
    fun badChoiceRestoresTheDefaultWithoutDroppingOtherEntries() {
        val data = readings.copy(killPump = 99, desiredBaseScr = -1, wellType = "wrong")
        val pick = CellRef("Sheet1", "B69")
        val values = edits + (mud to CellValue.Text("not a unit")) + (pick to CellValue.Num(999999.0))
        val disk = mutableMapOf(PhoneWells.KEY to WellsJson.encode(Wells.single(data, values)))
        val restored = PhoneWells.read(disk::get, disk::set).wells.active
        assertEquals(WellData().killPump, restored.data.killPump)
        assertEquals(WellData().desiredBaseScr, restored.data.desiredBaseScr)
        assertEquals(WellTypes.VERTICAL, restored.data.wellType)
        assertEquals(mapOf(fit to edits.getValue(fit)), restored.inputs)
    }

    @Test
    fun failedOrPartialReadsNeverLookLikeAnEmptyInstallation() {
        val disk = mutableMapOf(PhoneWells.KEY to """{"wells":[{"id":"w1","data":{},"inputs":[]},{"id":"w2","data":{}}]}""")
        val original = disk.toMap()
        assertFails { PhoneWells.read(disk::get, disk::set) }
        assertEquals(original, disk)
        assertFails { PhoneWells.read({ error("read failed") }, disk::set) }
        assertEquals(original, disk)
    }

    @Test
    fun resetOnlyAffectsTheNamedScope() {
        val well = Wells.single(readings, edits).active
        val mudReset = ScreenInputs.reset(well, "mud")
        assertEquals(WellData().mudWeight, mudReset.data.mudWeight)
        assertEquals(readings.sidpp, mudReset.data.sidpp)
        assertEquals(edits, mudReset.inputs)
        val sheet = ScreenInputs.reset(well, "mud-engg-calc")
        assertEquals(edits - mud, sheet.inputs)
        assertEquals(readings, sheet.data)
        val kill = ScreenInputs.reset(well, "dev-kill-sheet")
        assertEquals(0.0, kill.data.sidpp)
        assertEquals(0.0, kill.data.scrRows[1].pressures[2])
        assertEquals(23.0, kill.data.scrRows[1].spm)
        assertEquals(edits - chart, kill.inputs)
    }

    @Test
    fun everyKillSheetHasOneGroupOfShutInLinksBeforeItsResults() {
        val workbook = Workbook.bundled()
        for (variant in KillSheet.entries) {
            val spec = requireNotNull(SheetSpecs.byId(variant.id))
            val index = KickReadings.inputSection(spec)
            assertTrue(index in 1 until spec.sections.lastIndex)
            val links = spec.sections[index].items.map { item ->
                linkTarget(workbook.formula(spec.ref((item as Link).cell)))
            }
            assertEquals(KickReadings.shutIn.map { CellRef("INPUT DATA", it) }, links)
        }
    }

    @Test
    fun editingNeverRenewsAWholeScreen() {
        val start = 1_000L
        val limit = start + 6 * 60 * 60 * 1000L
        val checks = ScreenChecks().edited("mud", start).edited("mud", limit)
        assertNull(checks.staleAt("mud", limit))
        assertEquals(start, checks.staleAt("mud", limit + 1))
        assertEquals(start, checks.staleAt("mud", start - 1))
        assertNull(checks.keep("mud", limit).staleAt("mud", limit + 1))
        assertNull(checks.reset("mud").staleAt("mud", limit + 1))
    }
}
