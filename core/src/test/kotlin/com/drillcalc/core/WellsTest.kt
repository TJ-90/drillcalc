package com.drillcalc.core

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.SheetInputs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class WellsTest {

    private val typed = CellRef("Kick Tolerance", "C5")
    private val shared = CellRef("INPUT DATA", "D3")
    private val edited = WellData(mudWeight = 13.4, holeMd = 9000.0)

    @Test
    fun addStartsFromTheWorkbookAndBecomesActive() {
        val one = Wells.single(edited, mapOf(typed to CellValue.Num(15.0)))
        val two = one.add("North")
        assertEquals(listOf("Well 1", "North"), two.list.map { it.name })
        assertEquals("North", two.active.name)
        assertEquals(WellData(), two.active.data)
        assertEquals(emptyMap<CellRef, CellValue>(), two.active.inputs)
        assertEquals(edited, two.list.first().data)
    }

    @Test
    fun addCanCopyAnotherWell() {
        val one = Wells.single(edited, mapOf(typed to CellValue.Num(15.0)))
        val two = one.add("Copy", copyOf = "w1")
        assertEquals(edited, two.active.data)
        assertEquals(mapOf(typed to CellValue.Num(15.0)), two.active.inputs)
        // A copy is a separate well: editing it leaves the original alone.
        val changed = two.withActive(WellData(), emptyMap())
        assertEquals(edited, changed.list.first().data)
    }

    @Test
    fun addNamesABlankNameAndKeepsIdsUnique() {
        var wells = Wells.single()
        wells = wells.add("  ")
        assertEquals("Well 2", wells.active.name)
        wells = wells.delete("w1").add("")
        assertEquals(listOf("w2", "w3"), wells.list.map { it.id })
        assertEquals("Well 2", wells.list.first().name)
        assertEquals("Well 3", wells.active.name)
    }

    @Test
    fun addLongNameIsCut() {
        val name = Wells.single().add("x".repeat(100)).active.name
        assertEquals(Wells.MAX_NAME, name.length)
    }

    @Test
    fun renameIgnoresABlankName() {
        val wells = Wells.single().add("B")
        assertEquals("Renamed", wells.rename("w1", "  Renamed ").list.first().name)
        assertSame(wells, wells.rename("w1", "   "))
        assertEquals(wells, wells.rename("missing", "x"))
    }

    @Test
    fun selectSwapsTheActiveWellAndIgnoresUnknownIds() {
        val wells = Wells.single().add("B")
        assertEquals("w1", wells.select("w1").activeId)
        assertSame(wells, wells.select("nope"))
    }

    @Test
    fun withActiveWritesOnlyTheActiveWell() {
        val wells = Wells.single().add("B").select("w1").withActive(edited, mapOf(typed to CellValue.Text("OUT")))
        assertEquals(edited, wells.list[0].data)
        assertEquals(WellData(), wells.list[1].data)
        assertEquals(mapOf(typed to CellValue.Text("OUT")), wells.list[0].inputs)
    }

    @Test
    fun deleteNeverRemovesTheLastWell() {
        val one = Wells.single()
        assertSame(one, one.delete("w1"))
    }

    @Test
    fun deletingTheActiveWellOpensTheOneThatTookItsPlace() {
        val three = Wells.single().add("B").add("C")        // w1 w2 w3, w3 active
        val middle = three.select("w2").delete("w2")
        assertEquals(listOf("w1", "w3"), middle.list.map { it.id })
        assertEquals("w3", middle.activeId)
        val last = three.delete("w3")
        assertEquals("w2", last.activeId)
        val first = three.select("w1").delete("w1")
        assertEquals("w2", first.activeId)
    }

    @Test
    fun deletingAnotherWellKeepsTheActiveOne() {
        val three = Wells.single().add("B").add("C").select("w2")
        assertEquals("w2", three.delete("w3").activeId)
    }

    @Test
    fun roundTripKeepsEverything() {
        val wells = Wells.single(edited, mapOf(typed to CellValue.Num(15.5), CellRef("Pill Spot Calc", "C12") to CellValue.Text("OUT")))
            .add("North").withActive(WellData(sidpp = 111.0), mapOf(typed to CellValue.Blank)).add("South", copyOf = "w1").select("w2")
        assertEquals(wells, WellsJson.decode(WellsJson.encode(wells)))
    }

    @Test
    fun decodeToleratesBadData() {
        assertNull(WellsJson.decode("not json"))
        assertNull(WellsJson.decode("""{"wells": []}"""))
        assertNull(WellsJson.decode("""{"wells": [1, "x", {"id": "", "data": {}}]}"""))
        assertNull(WellsJson.decode("[]"))
    }

    @Test
    fun decodeSkipsOneBadWellAndKeepsTheRest() {
        val good = WellsJson.encode(Wells.single(edited))
        val text = good.replace("\"wells\":[", "\"wells\":[{\"id\":\"bad\",\"name\":\"Bad\",\"data\":{\"holeSize\":\"x\"}},")
        val wells = WellsJson.decode(text)!!
        assertEquals(listOf("w1"), wells.list.map { it.id })
        assertEquals(edited, wells.active.data)
    }

    @Test
    fun aNonPrimitiveActiveFallsBackToTheFirstWell() {
        val good = WellsJson.encode(Wells.single(edited))
        for (active in listOf("{}", "[1]", "null")) {
            val wells = WellsJson.decode(good.replace("\"active\":\"w1\"", "\"active\":$active"))!!
            assertEquals("w1", wells.activeId)
        }
    }

    @Test
    fun aSavedListIsFlaggedWhenSavingOverItWouldLoseAWell() {
        val good = WellsJson.encode(Wells.single(edited))
        val bad = "{\"id\":\"bad\",\"name\":\"Bad\",\"data\":{\"holeSize\":\"x\"}}"
        assertFalse(WellsJson.losesData(null))
        assertFalse(WellsJson.losesData(""))
        assertFalse(WellsJson.losesData(good))
        // One of two unreadable: the readable one is kept, and the flag says the other would be erased.
        val oneOfTwo = good.replace("\"wells\":[", "\"wells\":[$bad,")
        assertTrue(WellsJson.losesData(oneOfTwo))
        assertEquals(listOf("w1"), WellsJson.decode(oneOfTwo)!!.list.map { it.id })
        // All unreadable, or not even JSON.
        assertTrue(WellsJson.losesData("""{"wells":[$bad]}"""))
        assertNull(WellsJson.decode("""{"wells":[$bad]}"""))
        assertTrue(WellsJson.losesData("not json"))
    }

    @Test
    fun decodeRepairsTheNameTheActiveIdAndDuplicates() {
        val text = """{"active":"gone","wells":[
            {"id":"a","name":"","data":{}},
            {"id":"a","name":"Duplicate","data":{}},
            {"id":"b","data":{"mudWeight":10.0}}]}"""
        val wells = WellsJson.decode(text)!!
        assertEquals(listOf("a", "b"), wells.list.map { it.id })
        assertEquals(listOf("Well 1", "Well 3"), wells.list.map { it.name })
        assertEquals("a", wells.activeId)
        assertEquals(10.0, wells.list[1].data.mudWeight, 0.0)
    }

    @Test
    fun decodeDropsInputsThatAreNowSharedWellInputs() {
        val text = WellsJson.encode(Wells.single(inputs = mapOf(typed to CellValue.Num(1.0), shared to CellValue.Num(2.0))))
        assertEquals(mapOf(typed to CellValue.Num(1.0)), WellsJson.decode(text)!!.active.inputs)
    }

    // ---- Moving from the single well older versions saved ----

    @Test
    fun firstLaunchAfterUpdateKeepsTheSavedWellAsWell1() {
        val legacyData = WellDataJson.encode(edited)
        val legacySheets = SheetInputs.encode(mapOf(typed to CellValue.Num(15.5), shared to CellValue.Num(99.0)))
        val wells = WellsJson.load(wells = null, legacyData = legacyData, legacySheets = legacySheets)
        assertEquals(1, wells.list.size)
        assertEquals("Well 1", wells.active.name)
        assertEquals(edited, wells.active.data)
        // The shared cell is the well data's to own, as it was before; the typed one carries over.
        assertEquals(mapOf(typed to CellValue.Num(15.5)), wells.active.inputs)
    }

    @Test
    fun aFreshInstallOpensTheWorkbookValues() {
        val wells = WellsJson.load(null, null, null)
        assertEquals(WellData(), wells.active.data)
        assertEquals("Well 1", wells.active.name)
    }

    @Test
    fun unreadableLegacyDataOpensTheWorkbookValuesAsBefore() {
        val wells = WellsJson.load(null, "{broken", "{broken")
        assertEquals(WellData(), wells.active.data)
        assertEquals(emptyMap<CellRef, CellValue>(), wells.active.inputs)
    }

    @Test
    fun savedWellsWinOverTheOldKeys() {
        val saved = WellsJson.encode(Wells.single(edited).add("B"))
        val wells = WellsJson.load(saved, WellDataJson.encode(WellData(sidpp = 5.0)), null)
        assertEquals(2, wells.list.size)
        assertNotEquals(5.0, wells.list.first().data.sidpp, 0.0)
    }

    @Test
    fun unreadableSavedWellsFallBackToTheOldKeys() {
        val wells = WellsJson.load("garbage", WellDataJson.encode(edited), null)
        assertEquals(edited, wells.active.data)
    }

    /**
     * The exact text earlier versions saved for a well of awkward numbers (written by the encoder at 719736e). Saved
     * wells on Android must read the same, and the iPhone, which runs this test too, must write what Android writes.
     */
    @Test
    fun aWellIsSavedAsEarlierVersionsSavedIt() {
        val data = WellData(
            holeSize = 9.999999999999999E22, mudWeight = 1.0E-5, holeMd = 18446744073709551616.0, holeTvd = -0.0,
            casingId = 0.30000000000000004, shoeMd = 1.0E7, shoeTvd = 0.001, casingGrade = "N-80 \"Q\" é",
        )
        val inputs = mapOf(
            CellRef("Kick Tolerance", "D7") to CellValue.Num(-0.0),
            CellRef("Kick Tolerance", "D8") to CellValue.Num(1.0E7),
            CellRef("Kick Tolerance", "D9") to CellValue.Num(0.001),
            CellRef("Kick Tolerance", "D10") to CellValue.Num(18446744073709551616.0),
            CellRef("Kick Tolerance", "D11") to CellValue.Text("12.5"),
        )
        val text = WellsJson.encode(Wells.single(data, inputs))
        assertEquals(SAVED_BY_EARLIER_VERSIONS, text)
        val back = WellsJson.decode(text)!!.active
        assertEquals(data, back.data)
        assertEquals(inputs, back.inputs)
    }

    private companion object {
        const val SAVED_BY_EARLIER_VERSIONS = """{"active":"w1","wells":[{"id":"w1","name":"Well 1","data":{"holeSize":9.999999999999999E22,"mudWeight":1.0E-5,"holeMd":1.8446744073709552E19,"holeTvd":-0.0,"casingOd":18.625,"casingGrade":"N-80 \"Q\" é","casingId":0.30000000000000004,"shoeMd":1.0E7,"shoeTvd":0.001,"mudType":"OBM","inclination":0.0,"wellType":"VERTICAL","breakpoints":[{"md":null,"tvd":null},{"md":null,"tvd":null},{"md":null,"tvd":null},{"md":null,"tvd":null}],"sidpp":730.0,"sicp":2600.0,"pitGain":0.0,"lotEmw":16.5,"lotMudWeight":9.5,"config":"CASING_TO_SURFACE","linerTopMd":0.0,"linerTopTvd":0.0,"parentId":0.0,"parentTopMd":0.0,"parentTopTvd":0.0,"parentShoeMd":0.0,"parentShoeTvd":0.0,"outerId":0.0,"outerShoeMd":0.0,"outerShoeTvd":0.0,"pumps":[{"pistons":5,"action":"SINGLE","liner":5.5,"rod":0.0,"stroke":12.0,"efficiency":0.97},{"pistons":5,"action":"SINGLE","liner":5.5,"rod":0.0,"stroke":12.0,"efficiency":0.97},{"pistons":5,"action":"SINGLE","liner":5.5,"rod":0.0,"stroke":12.0,"efficiency":0.97}],"killPump":2,"scrRows":[{"spm":20.0,"pressures":[310.0,310.0,305.0]},{"spm":30.0,"pressures":[450.0,460.0,460.0]},{"spm":40.0,"pressures":[642.0,635.0,630.0]}],"killScr":1,"desiredSpm":50.0,"desiredPump":2,"desiredBaseScr":1,"drillingSpm":151.0,"requiredGpm":1100.0,"yieldPoint":11.0,"lossRateBph":0.0,"fann600":55.0,"fann300":34.0,"fann6":7.0,"fann3":6.0,"string":[{"id":1,"type":"DP","od":5.5,"ppf":24.7,"length":0.0,"capacity":0.0208,"tensile":703.0},{"id":2,"type":"HWDP","od":5.5,"ppf":91.75,"length":94.8,"capacity":0.0155,"tensile":1455.0},{"id":3,"type":"HWDP","od":6.625,"ppf":74.14,"length":96.36,"capacity":0.0197,"tensile":1671.0},{"id":4,"type":"DC","od":8.25,"ppf":154.96,"length":95.64999999999999,"capacity":0.00761,"tensile":0.0},{"id":5,"type":"JAR","od":8.25,"ppf":234.39,"length":18.04,"capacity":0.0076,"tensile":1816.0},{"id":6,"type":"DC","od":8.25,"ppf":154.96,"length":92.87,"capacity":0.0076,"tensile":1816.0},{"id":7,"type":"DC","od":10.0,"ppf":234.39,"length":343.02,"capacity":0.0088,"tensile":3143.0}],"blockWeight":70.0,"bitFlowRate":900.0,"nozzles":[{"count":9,"size32":16.0}],"nozzleSlots":null,"pumpOpenArea":30.7,"jarWithCirculation":true,"pickUpWeight":300.0,"slackOffWeight":300.0,"jarFriction":10.0,"upLatch":100.0,"downLatch":45.0,"drag":0.0,"bsrLargeOd":14.0,"bsrLargeId":3.5,"bsrSmallOd":5.5,"bsrSmallId":4.0,"coriolisIn":900.0,"coriolisOut":875.0,"tvdSurveyMd":11852.0,"tvdSurveyInc":21.08,"tvdSurveyTvd":11707.35,"tvdTargetMd":11894.0,"mdSurveyMd":11245.0,"mdSurveyInc":20.9,"mdSurveyTvd":11140.96,"mdTargetTvd":11230.0},"inputs":{"Kick Tolerance!D7":-0.0,"Kick Tolerance!D8":1.0E7,"Kick Tolerance!D9":0.001,"Kick Tolerance!D10":1.8446744073709552E19,"Kick Tolerance!D11":"12.5"}}]}"""
    }
}
