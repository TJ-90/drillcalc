package com.drillcalc.core

import com.drillcalc.core.spec.Pick
import com.drillcalc.core.spec.SheetSpecs
import com.drillcalc.core.spec.ref

/** A timestamp of zero marks inputs migrated from a version that kept no check dates. */
data class ScreenChecks(val times: Map<String, Long> = emptyMap()) {
    fun edited(id: String, now: Long) = if (id in times) this else keep(id, now)
    fun keep(id: String, now: Long) = ScreenChecks(times + (id to now))
    fun reset(id: String) = ScreenChecks(times - id)

    fun staleAt(id: String, now: Long): Long? = times[id]?.takeIf { it <= 0L || it > now || now - it > 6 * 60 * 60 * 1000L }
}

/** A calculator owns its local cells and the shared inputs named by its reset confirmation. */
object ScreenInputs {
    private val defaults = WellData()
    private val scopes = mapOf(
        "well" to "hole, casing, liners, trajectory and mud",
        "control" to "formation strength and kick readings",
        "string" to "drill string components",
        "pumps" to "all pump dimensions and settings",
        "krp" to "SCR rates, pressures and pump selections",
        "circ" to "drilling SPM and required flow",
        "mud" to "mud properties, losses and Fann readings",
        "weights" to "travelling block and top drive weight",
        "jar" to "jarring inputs, nozzle sizes and bit flow",
        "bsr" to "both pipe sizes",
        "loss" to "Coriolis flow readings",
        "survey" to "both survey projections",
    )

    fun description(id: String): String {
        val scope = scopes[id]
        return when {
            KillSheet.byId(id) != null -> "Clear this sheet's entries and all shared kick readings, including SCR pressures, for this well?"
            id == "control" -> "Clear SIDPP, SICP, pit gain and all SCR pressures, and reset formation strength? This affects every kill sheet for this well."
            scope != null -> "Reset $scope to the workbook examples for this well? Linked calculators will also change. Other wells stay unchanged."
            id == "bits-lcm" -> "Reset the local entries, nozzles and bit flow for this well? Jarring uses these values too."
            else -> "Clear this sheet's entries and restore its starting values? Shared well data and other sheets stay unchanged."
        }
    }

    fun clearedReadings(id: String): Set<String> = when {
        KillSheet.byId(id) != null || id == "control" -> KickReadings.addresses
        id == "krp" -> KickReadings.pressures
        else -> emptySet()
    }

    fun reset(well: SavedWell, id: String): SavedWell {
        val spec = SheetSpecs.byId(id)
        val inputs = if (spec == null) well.inputs else {
            val picks = spec.sections.flatMap { it.items }.filterIsInstance<Pick>().map { spec.ref(it.cell) }
            well.inputs.filterKeys { it.sheet != spec.sheet && it !in picks }
        }
        val d = well.data
        val v = defaults
        val data = when (id) {
            "well" -> d.copy(
                holeSize = v.holeSize, holeMd = v.holeMd, holeTvd = v.holeTvd, mudWeight = v.mudWeight, mudType = v.mudType,
                casingOd = v.casingOd, casingGrade = v.casingGrade, casingId = v.casingId, shoeMd = v.shoeMd, shoeTvd = v.shoeTvd,
                inclination = v.inclination, wellType = v.wellType, breakpoints = v.breakpoints, config = v.config,
                linerTopMd = v.linerTopMd, linerTopTvd = v.linerTopTvd, parentId = v.parentId, parentTopMd = v.parentTopMd,
                parentTopTvd = v.parentTopTvd, parentShoeMd = v.parentShoeMd, parentShoeTvd = v.parentShoeTvd,
                outerId = v.outerId, outerShoeMd = v.outerShoeMd, outerShoeTvd = v.outerShoeTvd,
            )
            "control" -> d.copy(lotEmw = v.lotEmw, lotMudWeight = v.lotMudWeight)
            "string" -> d.copy(string = v.string)
            "pumps" -> d.copy(pumps = v.pumps)
            "krp" -> d.copy(
                killPump = v.killPump, killScr = v.killScr, scrRows = v.scrRows,
                desiredSpm = v.desiredSpm, desiredPump = v.desiredPump, desiredBaseScr = v.desiredBaseScr,
            )
            "circ" -> d.copy(drillingSpm = v.drillingSpm, requiredGpm = v.requiredGpm)
            "mud" -> d.copy(
                mudWeight = v.mudWeight, mudType = v.mudType, yieldPoint = v.yieldPoint, lossRateBph = v.lossRateBph,
                fann600 = v.fann600, fann300 = v.fann300, fann6 = v.fann6, fann3 = v.fann3,
            )
            "weights" -> d.copy(blockWeight = v.blockWeight)
            "jar" -> d.copy(
                pumpOpenArea = v.pumpOpenArea, jarWithCirculation = v.jarWithCirculation, pickUpWeight = v.pickUpWeight,
                slackOffWeight = v.slackOffWeight, jarFriction = v.jarFriction, upLatch = v.upLatch, downLatch = v.downLatch,
                drag = v.drag, nozzles = v.nozzles, nozzleSlots = null, bitFlowRate = v.bitFlowRate,
            )
            "bsr" -> d.copy(bsrLargeOd = v.bsrLargeOd, bsrLargeId = v.bsrLargeId, bsrSmallOd = v.bsrSmallOd, bsrSmallId = v.bsrSmallId)
            "loss" -> d.copy(coriolisIn = v.coriolisIn, coriolisOut = v.coriolisOut)
            "survey" -> d.copy(
                tvdSurveyMd = v.tvdSurveyMd, tvdSurveyInc = v.tvdSurveyInc, tvdSurveyTvd = v.tvdSurveyTvd, tvdTargetMd = v.tvdTargetMd,
                mdSurveyMd = v.mdSurveyMd, mdSurveyInc = v.mdSurveyInc, mdSurveyTvd = v.mdSurveyTvd, mdTargetTvd = v.mdTargetTvd,
            )
            "bits-lcm" -> d.copy(nozzles = v.nozzles, nozzleSlots = null, bitFlowRate = v.bitFlowRate)
            else -> d
        }
        val reset = well.copy(data = data, inputs = inputs)
        return when (clearedReadings(id)) {
            KickReadings.addresses -> reset.copy(data = KickReadings.clear(data))
            KickReadings.pressures -> reset.copy(data = KickReadings.withoutPressures(data))
            else -> reset
        }
    }

    internal fun undated(well: SavedWell): Map<String, Long> =
        (scopes.keys + SheetSpecs.all.map { it.id }).filter { reset(well, it) != well }.associateWith { 0L }
}
