package com.drillcalc.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreBehaviourTest {

    @Test
    fun triplexAndDuplexMatchTextbookConstants() {
        // Triplex, 100 % efficiency: 0.000243 × D² × L  (bbl/stk)
        val triplex = DrillCalc.pump(Pump(3, PumpAction.SINGLE, 6.0, 0.0, 12.0, 1.0)).bblPerStroke!!
        assertEquals(0.000243 * 36 * 12, triplex, 0.000243 * 36 * 12 * 1e-3)  // constants are rounded to 3 s.f.
        // Duplex double-acting, 100 %: 0.000162 × L × (2D² − d²)
        val duplex = DrillCalc.pump(Pump(2, PumpAction.DOUBLE, 6.0, 2.0, 16.0, 1.0)).bblPerStroke!!
        assertEquals(0.000162 * 16 * (2 * 36 - 4), duplex, 0.000162 * 16 * (2 * 36 - 4) * 1e-3)
    }

    @Test
    fun invalidPumpGivesNoDisplacement() {
        assertNull(DrillCalc.pump(Pump(0, PumpAction.SINGLE, 6.0, 0.0, 12.0, 0.97)).bblPerStroke)
        assertNull(DrillCalc.pump(Pump(3, PumpAction.SINGLE, 0.0, 0.0, 12.0, 0.97)).bblPerStroke)
    }

    @Test
    fun noJarMeansNoJarLoads() {
        val d = WellData(string = Defaults.string.map { if (it.type == TubularType.JAR) it.copy(type = TubularType.DC) else it })
        val r = DrillCalc.compute(d)
        assertNull(r.string.jarIndex)
        assertNull(r.jar.upJarHookLoad)
        assertNull(r.jar.downJarHookLoad)
        // Without a jar the max WOB is based on the whole BHA (B54)
        assertEquals(r.string.bhaAirWeight * r.string.buoyancyFactor * 0.8, r.string.maxWob80, 1e-9)
    }

    @Test
    fun noNozzlesMeansNoBitPressureDrop() {
        val r = DrillCalc.compute(WellData(nozzles = emptyList()))
        assertNull(r.jar.tfa)
        assertNull(r.jar.bitPressureDrop)
        assertNull(r.jar.upJarHookLoad)
    }

    @Test
    fun circulationWithoutDisplacementIsUndefined() {
        val r = DrillCalc.compute(WellData(pumps = listOf(Pump(), Pump(), Pump(pistons = 0))))
        assertNull(r.circulation.lagStrokes)
        assertNull(r.circulation.currentGpm)
    }

    @Test
    fun oversizedPipeFailsGeometryCheck() {
        val d = WellData(string = Defaults.string.mapIndexed { i, t -> if (i == 6) t.copy(od = 17.0) else t })
        assertFalse(DrillCalc.compute(d).annulus.geometryOk)
    }

    @Test
    fun linerConfigurationChecks() {
        val bad = WellData(config = WellboreConfig.LINER_IN_CASING)
        assertFalse(DrillCalc.compute(bad).annulus.configOk)
        val good = bad.copy(linerTopMd = 5000.0, linerTopTvd = 5000.0, parentId = 18.0)
        assertTrue(DrillCalc.compute(good).annulus.configOk)
    }

    @Test
    fun bsrTransitionsFollowTheString() {
        val r = DrillCalc.compute(WellData())
        // OD changes in the default string: 5½ HWDP→6⅝ HWDP, 6⅝ HWDP→8¼ DC, 8¼ DC→10 DC
        assertEquals(3, r.bsrTransitions.size)
        r.bsrTransitions.forEach { assertTrue(it.bsr > 1.0) }
    }

    @Test
    fun catalogLoadsFromWorkbookExport() {
        assertEquals(883, PipeCatalog.entries.size)
        assertTrue(PipeCatalog.casing.isNotEmpty())
        val c = PipeCatalog.casing.first { it.od == 9.625 && it.ppf == 47.0 }
        assertEquals(8.681, c.id, 1e-9)
        assertTrue(PipeCatalog.drillString.any { it.type == "DP" && it.od == 5.0 && it.ppf == 19.5 })
    }

    @Test
    fun jsonRoundTripAndForwardCompatibility() {
        val d = WellData(mudWeight = 13.1, config = WellboreConfig.LINER_IN_LINER, nozzles = listOf(NozzleGroup(3, 12.0)))
        assertEquals(d, WellDataJson.decode(WellDataJson.encode(d)))
        // Older / partial saves fall back to defaults for anything missing
        assertEquals(WellData(holeSize = 8.5), WellDataJson.decode("""{"holeSize":8.5,"someFutureField":1}"""))
        assertNull(WellDataJson.decode("not json"))
    }
}
