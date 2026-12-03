package com.drillcalc.core

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import com.drillcalc.core.sheet.SheetInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
