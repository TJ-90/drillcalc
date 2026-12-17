package com.drillcalc.app.data

import com.drillcalc.core.PhoneWells
import com.drillcalc.core.Wells
import com.drillcalc.core.WellsJson
import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppViewModelTest {
    private class Store : KeyValueStore {
        val values = mutableMapOf<String, String>()
        var failRead = false

        override fun getString(key: String): String? {
            if (failRead && key == PhoneWells.KEY) error("unavailable")
            return values[key]
        }

        override fun putString(key: String, value: String) {
            values[key] = value
        }
    }

    @Test
    fun aFailedReadCannotEraseOtherScreensOnTheNextWrite() {
        val store = Store()
        val saved = WellsJson.encode(Wells.single().add("South"))
        store.values[PhoneWells.KEY] = saved
        store.failRead = true
        val vm = AppViewModel(store)
        assertTrue(vm.storageFailed)
        store.failRead = false
        vm.enterScreen("mud")
        vm.update { it.copy(mudWeight = 14.5) }
        vm.keepValues("mud")
        vm.flush()
        assertEquals(saved, store.values[PhoneWells.KEY])
    }

    @Test
    fun aDifferentCirculationRateNeedsNewPressuresOnlyInThatRow() {
        val vm = AppViewModel(Store())
        vm.enterScreen("krp")
        vm.setReading("D11", 0.0)
        vm.setReading("D12", 100.0)
        vm.setReading("D13", 1.0)
        vm.setReading("B21", 140.0)
        vm.setReading("B22", 260.0)
        vm.setReading("C22", 280.0)
        vm.setReading("D22", 290.0)
        assertTrue(vm.kickReady)
        vm.setCell(CellRef("INPUT DATA", "A22"), CellValue.Num(35.0))
        assertFalse(vm.kickReady)
        assertEquals(140.0, vm.reading("B21"))
        assertEquals(0.0, vm.reading("D11"))
        for (pump in "BCD") assertNull(vm.reading("${pump}22"))
        vm.setReading("D22", 300.0)
        assertTrue(vm.kickReady)
    }

    @Test
    fun zeroIsAnEntryAndReadingsFollowTheirWellOnlyUntilRestart() {
        val store = Store()
        val vm = AppViewModel(store)
        vm.enterScreen("control")
        vm.setReading("D11", 0.0)
        vm.setReading("D12", 12345.0)
        vm.setReading("D13", 0.0)
        assertFalse(vm.kickReady)
        vm.setCell(CellRef("INPUT DATA", vm.scrAddress), CellValue.Num(321.0))
        assertTrue(vm.kickReady)
        val id = vm.activeWellId
        vm.addWell("Copy", copyOpen = true)
        assertNull(vm.reading("D12"))
        vm.selectWell(id)
        assertTrue(vm.kickReady)
        assertEquals(0.0, vm.reading("D11"))
        vm.flush()
        assertFalse("sicp" in store.values.getValue(PhoneWells.KEY))
        val reopened = AppViewModel(store)
        assertFalse(reopened.kickReady)
        assertNull(reopened.reading("D11"))
        vm.resetScreen("ver-kill-sheet")
        assertFalse(vm.kickReady)
        assertNull(vm.reading("D12"))
    }
}
