package com.drillcalc.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Oilfield constants used by the workbook. */
object K {
    /** in² → bbl/ft  (capacity = D² / 1029.4). */
    const val CAP = 1029.4
    /** psi per ft per ppg. */
    const val GRAD = 0.052
    /** Fresh-water density used by the sheet for SG conversion, ppg. */
    const val WATER_PPG = 8.33
    /** Steel SG used by the sheet's buoyancy factor. */
    const val STEEL_SG = 7.85
    /** US gallons per oilfield barrel (exact). */
    const val GAL_PER_BBL = 42.0
    /** Cubic metres per barrel as the workbook has it (F12: bbl × 159.59 ÷ 1000). */
    const val M3_PER_BBL = 159.59 / 1000
    /** Gallons per barrel as the workbook's SPM→GPM factor has it (U32: 159.59 ÷ 3.78 ≈ 42.22). */
    const val GPM_GAL_PER_BBL = 159.59 / 3.78
    /** Cubic inches per US gallon (exact). */
    const val IN3_PER_GAL = 231.0
    /** Nozzle area: d(32nds)² / 1303.8 = in². */
    const val NOZZLE = 1303.8
    /** Bit pressure-drop constant. */
    const val BIT_DP = 10858.0
}

// ------------------------------------------------------------------ results

data class WellResults(
    val holeCapacity: Double,          // D2
    val casingCapacity: Double,        // D16
    val mudSg: Double,                 // F3
    val presentBhp: Double,            // R4
    val lotSg: Double,                 // F15
    val lotMudSg: Double,              // F19
)

data class PumpResult(val bblPerStroke: Double?, val galPerStroke: Double?)  // R15:T16

data class KillRateResults(
    val killKrp: Double?,              // D39
    val killScrSpm: Double?,
    val customKrp: Double?,            // H34
    val pumpInUseBblPerStroke: Double?,// R18
)

data class StringRow(
    val tubular: Tubular,
    val index: Int,
    val length: Double,                // D44 (auto) / D45..
    val autoLength: Boolean,
    val topMd: Double,                 // Liner KILL SHEET B26..
    val bottomMd: Double,              // Liner KILL SHEET C26..
    val cumulativeLength: Double,      // H44..
    val airWeight: Double,             // klbs
    val internalVolume: Double,        // bbl
    val annulusVolume: Double,         // bbl (Liner KILL SHEET M49..)
    val avOpenHole: Double?,           // I44..  ft/min
    val avCasing: Double?,             // J44..  ft/min
    val internalId: Double?,           // derived from capacity
)

data class StringResults(
    val rows: List<StringRow>,
    val totalLength: Double,
    val airWeight: Double,             // R39
    val buoyancyFactor: Double,        // R40
    val buoyedWeight: Double,          // R41
    val hookLoad: Double,              // R43
    val bhaLength: Double,             // B53
    val bhaAirWeight: Double,          // B54
    val bhaBuoyedWeight: Double,       // C54
    val jarIndex: Int?,
    val jarDepthFromBit: Double?,      // R45
    val belowJarAirWeight: Double?,    // B55
    val belowJarBuoyedWeight: Double?, // B64
    val aboveJarAirWeight: Double?,    // B62
    val aboveJarBuoyedWeight: Double?, // B63
    val fromFirstDcAirWeight: Double?, // B65 (first drill collar to bit)
    val maxWob80: Double,              // R46
    val maxWob: Double,                // R47
    val maxPull80: Double?,            // R48
    val stringVolume: Double,          // Liner KILL SHEET C60
    val bhaLongerThanHole: Boolean,
)

data class AnnulusZone(
    val name: String,
    val fromMd: Double,
    val toMd: Double,
    val outerId: Double,
    val active: Boolean,
    val description: String,
) {
    val length: Double get() = if (active) max(0.0, toMd - fromMd) else 0.0
}

data class AnnulusResults(
    val zones: List<AnnulusZone>,      // K80:P83
    val zoneVolumes: List<Double>,     // Liner KILL SHEET I56:L56
    val totalVolume: Double,           // Liner KILL SHEET M56
    val geometryOk: Boolean,           // Q29
    val configOk: Boolean,
    val configMessage: String,         // N85
)

data class CirculationResults(
    val pumpBblPerStroke: Double?,     // R18
    val lagStrokes: Double?,           // R33
    val cycleStrokes: Double?,         // S33
    val stringStrokes: Double?,        // T33
    val lagVolume: Double,             // R34
    val cycleVolume: Double,           // S34
    val stringVolume: Double,          // T34
    val lagMinutes: Double?,           // R35
    val cycleMinutes: Double?,         // S35
    val stringMinutes: Double?,        // T35
    val galPerStroke: Double?,         // U32
    val currentGpm: Double?,           // R36
    val spmForRequiredGpm: Double?,    // U36
)

data class MudResults(
    val solidsFraction: Double,        // R21
    val optimumSolidsPct: Double,      // R22
    val approxPv: Double,              // T21
    val approxFv: Double,              // T22
    val apl: Double?,                  // R23
    val ecd: Double?,                  // R24
    val returnsFraction: Double?,      // R25
    val approxLsyp: Double,            // T25
    val fannPv: Double,                // V23
    val fannYp: Double,                // V24
    val fannLsyp: Double,              // V27
    val ypPvRatio: Double?,            // V28
    val ypPvLow: Double,
    val ypPvHigh: Double,
)

data class JarResults(
    val tfa: Double?,                  // Bits & LCM A7
    val bitPressureDrop: Double?,      // Bits & LCM B7 → V39
    val pumpOpenForce: Double?,        // V42
    val upJarHookLoad: Double?,        // V48
    val cockUpHookLoad: Double?,       // V49
    val downJarHookLoad: Double?,      // V50
    val cockDownHookLoad: Double?,     // V51
    val belowJarBuoyedWeight: Double?, // B64
)

data class BsrResult(val zLarge: Double?, val zSmall: Double?, val bsr: Double?)  // Q56, Q57, R55

data class BsrTransition(val upper: StringRow, val lower: StringRow, val bsr: Double)

data class SurveyResults(
    val tvdCos: Double,                // B77
    val tvdAdditionalMd: Double,       // B81
    val tvdAdditional: Double,         // B82
    val tvdProjected: Double,          // B83
    val mdCos: Double,                 // I77
    val mdAdditionalTvd: Double,       // I81
    val mdAdditional: Double?,         // I82
    val mdProjected: Double?,          // I83
)

data class WellControlResults(
    val hydrostatic: Double,           // R4 (present BHP)
    val formationPressure: Double,
    val kmw: Double?,                  // Ver KILL SHEET B61
    val kmwSg: Double?,                // C61
    val icp: Double?,                  // G61
    val fcp: Double?,                  // K61
    val maasp: Double,                 // C7
    val testPressure: Double,          // C6
    val pitGainM3: Double,             // F12
    val stepDownPer100: Double?,       // H65 (vertical well, linear)
    val stringStrokes: Double?,        // I32
)

data class Results(
    val well: WellResults,
    val pumps: List<PumpResult>,
    val killRate: KillRateResults,
    val string: StringResults,
    val annulus: AnnulusResults,
    val circulation: CirculationResults,
    val mud: MudResults,
    val jar: JarResults,
    val bsr: BsrResult,
    val bsrTransitions: List<BsrTransition>,
    val lossRateBph: Double,           // H62
    val survey: SurveyResults,
    val wellControl: WellControlResults,
)

// ------------------------------------------------------------------ engine

object DrillCalc {

    fun compute(d: WellData): Results {
        val well = well(d)
        val pumps = d.pumps.map { pump(it) }
        val killRate = killRate(d, pumps)
        val zones = zones(d)
        val string = string(d, zones)
        val annulus = annulus(d, zones, string)
        val circulation = circulation(d, killRate.pumpInUseBblPerStroke, annulus.totalVolume, string.stringVolume)
        val rowsWithAv = string.rows.map { r ->
            r.copy(
                avOpenHole = annularVelocity(circulation.currentGpm, d.holeSize, r),
                avCasing = annularVelocity(circulation.currentGpm, d.casingId, r),
            )
        }
        val stringFinal = string.copy(rows = rowsWithAv)
        return Results(
            well = well,
            pumps = pumps,
            killRate = killRate,
            string = stringFinal,
            annulus = annulus,
            circulation = circulation,
            mud = mud(d, circulation.currentGpm),
            jar = jar(d, string),
            bsr = bsr(d.bsrLargeOd, d.bsrLargeId, d.bsrSmallOd, d.bsrSmallId),
            bsrTransitions = bsrTransitions(stringFinal.rows),
            lossRateBph = lossRate(d.coriolisIn, d.coriolisOut),
            survey = survey(d),
            wellControl = wellControl(d, well, killRate, circulation),
        )
    }

    // ---- basic helpers ----

    fun capacity(id: Double): Double = id * id / K.CAP
    fun annularCapacity(outer: Double, inner: Double): Double = max(0.0, (outer * outer - inner * inner) / K.CAP)
    fun toSg(ppg: Double): Double = ppg / K.WATER_PPG
    fun hydrostatic(ppg: Double, tvd: Double): Double = ppg * tvd * K.GRAD
    fun buoyancyFactor(mudWeight: Double): Double = 1 - (mudWeight / K.WATER_PPG) / K.STEEL_SG

    private fun Double.finiteOrNull(): Double? = if (isFinite()) this else null
    private fun div(a: Double, b: Double): Double? = if (b == 0.0) null else (a / b).finiteOrNull()

    // ---- well ----

    fun well(d: WellData) = WellResults(
        holeCapacity = capacity(d.holeSize),
        casingCapacity = capacity(d.casingId),
        mudSg = toSg(d.mudWeight),
        presentBhp = hydrostatic(d.mudWeight, d.holeTvd),
        lotSg = toSg(d.lotEmw),
        lotMudSg = toSg(d.lotMudWeight),
    )

    // ---- pumps (R15) ----

    fun pump(p: Pump): PumpResult {
        if (p.pistons <= 0 || p.liner <= 0 || p.stroke <= 0 || p.efficiency <= 0) return PumpResult(null, null)
        val area = if (p.action == PumpAction.DOUBLE) 2 * p.liner * p.liner - p.rod * p.rod else p.liner * p.liner
        val bbl = (PI / 4) * p.pistons * p.stroke * area / (K.IN3_PER_GAL * K.GAL_PER_BBL) * p.efficiency
        return PumpResult(bbl, bbl * K.GAL_PER_BBL)
    }

    // ---- KRP (D39, H34) ----

    fun krpAtSpm(basePressure: Double, baseSpm: Double, spm: Double): Double? =
        if (baseSpm <= 0) null else basePressure * (spm / baseSpm) * (spm / baseSpm)

    private fun killRate(d: WellData, pumps: List<PumpResult>): KillRateResults {
        val killRow = d.scrRows.getOrNull(d.killScr)
        val killKrp = killRow?.pressures?.getOrNull(d.killPump)
        val baseRow = d.scrRows.getOrNull(d.desiredBaseScr)
        val basePressure = baseRow?.pressures?.getOrNull(d.desiredPump)
        val custom = if (baseRow != null && basePressure != null) krpAtSpm(basePressure, baseRow.spm, d.desiredSpm) else null
        return KillRateResults(
            killKrp = killKrp,
            killScrSpm = killRow?.spm,
            customKrp = custom,
            pumpInUseBblPerStroke = pumps.getOrNull(d.killPump)?.bblPerStroke,
        )
    }

    // ---- drill string (A43:K50, R38:R48, A53:B65) ----

    /** Effective lengths: the top component fills the hole to bit (D44). */
    fun effectiveLengths(d: WellData): List<Double> {
        if (d.string.isEmpty()) return emptyList()
        val others = d.string.drop(1).sumOf { it.length }
        return listOf(max(0.0, d.holeMd - others)) + d.string.drop(1).map { it.length }
    }

    private fun string(d: WellData, zones: List<AnnulusZone>): StringResults {
        val lengths = effectiveLengths(d)
        val bf = buoyancyFactor(d.mudWeight)
        var cumulative = 0.0
        val rows = d.string.mapIndexed { i, t ->
            val len = lengths[i]
            cumulative += len
            val below = lengths.drop(i + 1).sum()
            val bottom = max(0.0, d.holeMd - below)
            val top = max(0.0, d.holeMd - below - len)
            val ann = zones.sumOf { z -> overlap(top, bottom, z) * annularCapacity(z.outerId, t.od) }
            StringRow(
                tubular = t,
                index = i,
                length = len,
                autoLength = i == 0,
                topMd = top,
                bottomMd = bottom,
                cumulativeLength = cumulative,
                airWeight = t.ppf * len / 1000,
                internalVolume = t.capacity * (bottom - top),
                annulusVolume = ann,
                avOpenHole = null,
                avCasing = null,
                internalId = if (t.capacity > 0) sqrt(t.capacity * K.CAP) else null,
            )
        }
        val air = rows.sumOf { it.airWeight }
        val bha = rows.filter { it.tubular.type.isBha }
        val bhaAir = bha.sumOf { it.airWeight }
        val jarIndex = rows.indexOfFirst { it.tubular.type == TubularType.JAR }.takeIf { it >= 0 }
        val belowJar = jarIndex?.let { j -> rows.drop(j + 1) }
        val aboveJar = jarIndex?.let { j -> rows.take(j + 1) }
        val belowJarAir = belowJar?.sumOf { it.airWeight }
        val maxWob80 = (belowJarAir ?: bhaAir) * bf * 0.8
        val topTensile = d.string.firstOrNull()?.tensile ?: 0.0
        return StringResults(
            rows = rows,
            totalLength = lengths.sum(),
            airWeight = air,
            buoyancyFactor = bf,
            buoyedWeight = air * bf,
            hookLoad = d.blockWeight + air * bf,
            bhaLength = bha.sumOf { it.length },
            bhaAirWeight = bhaAir,
            bhaBuoyedWeight = bhaAir * bf,
            jarIndex = jarIndex,
            jarDepthFromBit = belowJar?.sumOf { it.length },
            belowJarAirWeight = belowJarAir,
            belowJarBuoyedWeight = belowJarAir?.let { it * bf },
            aboveJarAirWeight = aboveJar?.sumOf { it.airWeight },
            aboveJarBuoyedWeight = aboveJar?.sumOf { it.airWeight }?.let { it * bf },
            fromFirstDcAirWeight = rows.indexOfFirst { it.tubular.type == TubularType.DC }
                .takeIf { it >= 0 }?.let { i -> rows.drop(i).sumOf { it.airWeight } },
            maxWob80 = maxWob80,
            maxWob = maxWob80 / 0.8,
            maxPull80 = if (topTensile > 0) 0.8 * topTensile + d.blockWeight else null,
            stringVolume = rows.sumOf { it.internalVolume },
            bhaLongerThanHole = d.string.size > 1 && d.string.drop(1).sumOf { it.length } > d.holeMd,
        )
    }

    /** I44 / J44: annular velocity (ft/min) of current flow around a component. */
    private fun annularVelocity(gpm: Double?, outer: Double, r: StringRow): Double? {
        if (gpm == null || r.length == 0.0) return null
        val cap = (outer * outer - r.tubular.od * r.tubular.od) / K.CAP
        if (cap <= 0) return null
        return (gpm / K.GAL_PER_BBL) / cap
    }

    // ---- annulus zones (K78:P83) and per-zone volumes (Liner KILL SHEET rows 40-56) ----

    private fun overlap(top: Double, bottom: Double, z: AnnulusZone): Double =
        if (!z.active) 0.0 else max(0.0, min(bottom, z.toMd) - max(top, z.fromMd))

    fun zones(d: WellData): List<AnnulusZone> {
        val cfg = d.config
        val openHole = AnnulusZone(
            name = "Open hole",
            fromMd = d.shoeMd,
            toMd = d.holeMd,
            outerId = d.holeSize,
            active = d.holeMd > d.shoeMd,
            description = "Current string shoe to hole TD",
        )
        val currentFrom = if (cfg == WellboreConfig.CASING_TO_SURFACE) 0.0 else d.linerTopMd
        val currentTo = min(d.shoeMd, d.holeMd)
        val current = AnnulusZone(
            name = if (cfg == WellboreConfig.CASING_TO_SURFACE) "Current casing" else "Current liner",
            fromMd = currentFrom,
            toMd = currentTo,
            outerId = d.casingId,
            active = currentTo > currentFrom && d.casingId > 0,
            description = "Inside current casing / innermost liner",
        )
        val parentFrom = if (cfg == WellboreConfig.LINER_IN_LINER) d.parentTopMd else 0.0
        val parentTo = if (cfg == WellboreConfig.CASING_TO_SURFACE) 0.0 else min(d.linerTopMd, d.holeMd)
        val parentId = if (cfg == WellboreConfig.CASING_TO_SURFACE) 0.0 else d.parentId
        val parent = AnnulusZone(
            name = when (cfg) {
                WellboreConfig.LINER_IN_CASING -> "Parent casing"
                WellboreConfig.LINER_IN_LINER -> "Parent liner"
                else -> "Parent (not used)"
            },
            fromMd = parentFrom,
            toMd = parentTo,
            outerId = parentId,
            active = cfg != WellboreConfig.CASING_TO_SURFACE && parentTo > parentFrom && parentId > 0,
            description = "Above current liner top",
        )
        val outerTo = if (cfg == WellboreConfig.LINER_IN_LINER) min(d.parentTopMd, d.holeMd) else 0.0
        val outerId = if (cfg == WellboreConfig.LINER_IN_LINER) d.outerId else 0.0
        val outer = AnnulusZone(
            name = if (cfg == WellboreConfig.LINER_IN_LINER) "Outer casing" else "Outer (not used)",
            fromMd = 0.0,
            toMd = outerTo,
            outerId = outerId,
            active = cfg == WellboreConfig.LINER_IN_LINER && outerTo > 0.0 && outerId > 0,
            description = "Above parent liner top",
        )
        return listOf(openHole, current, parent, outer)
    }

    private fun annulus(d: WellData, zones: List<AnnulusZone>, s: StringResults): AnnulusResults {
        val zoneVolumes = zones.map { z ->
            s.rows.sumOf { r -> overlap(r.topMd, r.bottomMd, z) * annularCapacity(z.outerId, r.tubular.od) }
        }
        val geometryOk = zones.none { z ->
            s.rows.any { r -> overlap(r.topMd, r.bottomMd, z) > 0 && annularCapacity(z.outerId, r.tubular.od) == 0.0 }
        }
        val (ok, msg) = configCheck(d)
        return AnnulusResults(zones, zoneVolumes, zoneVolumes.sum(), geometryOk, ok, msg)
    }

    /** N85. A value of 0 for an optional shoe depth means "blank". */
    fun configCheck(d: WellData): Pair<Boolean, String> = when (d.config) {
        WellboreConfig.CASING_TO_SURFACE -> true to "OK – current casing extends to surface"
        WellboreConfig.LINER_IN_CASING -> {
            val ok = d.linerTopMd > 0 && d.linerTopTvd > 0 && d.linerTopMd < d.shoeMd && d.linerTopTvd < d.shoeTvd &&
                d.parentId > 0 && (d.parentShoeMd == 0.0 || d.parentShoeMd > d.linerTopMd)
            if (ok) true to "OK" else false to "Check liner top, parent casing ID or parent shoe"
        }
        WellboreConfig.LINER_IN_LINER -> {
            val ok = d.parentTopMd > 0 && d.parentTopTvd > 0 && d.linerTopMd > d.parentTopMd &&
                d.linerTopTvd > d.parentTopTvd && d.linerTopMd < d.shoeMd && d.linerTopTvd < d.shoeTvd &&
                d.parentId > 0 && d.outerId > 0 &&
                (d.parentShoeMd == 0.0 || d.parentShoeMd > d.linerTopMd) &&
                (d.outerShoeMd == 0.0 || d.outerShoeMd > d.parentTopMd)
            if (ok) true to "OK" else false to "Check nested liner tops, IDs or parent shoes"
        }
    }

    // ---- lag / cycle (Q30:U36) ----

    private fun circulation(d: WellData, disp: Double?, annulusVol: Double, stringVol: Double): CirculationResults {
        val lag = disp?.let { div(annulusVol, it) }
        val cycle = disp?.let { div(annulusVol + stringVol, it) }
        val str = if (lag != null && cycle != null) cycle - lag else null
        val gal = disp?.let { it * K.GPM_GAL_PER_BBL }
        return CirculationResults(
            pumpBblPerStroke = disp,
            lagStrokes = lag,
            cycleStrokes = cycle,
            stringStrokes = str,
            lagVolume = annulusVol,
            cycleVolume = annulusVol + stringVol,
            stringVolume = stringVol,
            lagMinutes = lag?.let { div(it, d.drillingSpm) },
            cycleMinutes = cycle?.let { div(it, d.drillingSpm) },
            stringMinutes = str?.let { div(it, d.drillingSpm) },
            galPerStroke = gal,
            currentGpm = gal?.let { it * d.drillingSpm },
            spmForRequiredGpm = gal?.let { div(d.requiredGpm, it) },
        )
    }

    // ---- mud parameters (Q20:V28) ----

    fun approxPv(mw: Double, type: MudType): Double = when {
        type == MudType.OBM -> mw * 2.5
        mw < 14 -> 2 * mw
        mw < 17 -> 4.33 * mw
        mw < 18.4 -> 8.57 * mw
        else -> 16.67 * mw
    }

    private fun mud(d: WellData, gpm: Double?): MudResults {
        val dpOd = d.string.firstOrNull()?.od ?: 0.0
        val clearance = d.holeSize - dpOd
        val pv = d.fann600 - d.fann300
        val yp = d.fann300 - pv
        val lossGpm = d.lossRateBph / 60 * K.GAL_PER_BBL
        return MudResults(
            solidsFraction = 2 * d.mudWeight / 100,
            optimumSolidsPct = (d.mudWeight - 6) * 3.2,
            approxPv = approxPv(d.mudWeight, d.mudType),
            approxFv = 4 * d.mudWeight,
            apl = if (clearance > 0) d.holeMd * d.yieldPoint / (225 * clearance) else null,
            ecd = if (clearance > 0) d.yieldPoint * 0.1 / clearance + d.mudWeight else null,
            returnsFraction = gpm?.let { g -> div(g - lossGpm, g) },
            approxLsyp = d.holeSize,
            fannPv = pv,
            fannYp = yp,
            fannLsyp = d.fann3 * 2 - d.fann6,
            ypPvRatio = div(yp, pv),
            ypPvLow = if (d.mudType == MudType.OBM) 0.8 else 1.0,
            ypPvHigh = if (d.mudType == MudType.OBM) 1.2 else 1.5,
        )
    }

    // ---- bit pressure drop (Bits & LCM) and jar (U38:V52) ----

    fun tfa(nozzles: List<NozzleGroup>): Double = nozzles.sumOf { it.count * it.size32 * it.size32 / K.NOZZLE }

    fun bitPressureDrop(gpm: Double, mudWeight: Double, tfa: Double): Double? =
        if (tfa <= 0) null else gpm * gpm * mudWeight / (K.BIT_DP * tfa * tfa)

    private fun jar(d: WellData, s: StringResults): JarResults {
        val tfa = tfa(d.nozzles).takeIf { it > 0 }
        val dp = tfa?.let { bitPressureDrop(d.bitFlowRate, d.mudWeight, it) }
        val pof = if (d.jarWithCirculation) dp?.let { d.pumpOpenArea * it / 1000 } else 0.0
        val below = s.belowJarBuoyedWeight
        val pofOr0 = pof ?: 0.0
        fun ifJar(f: (Double) -> Double): Double? = if (below == null || pof == null) null else f(below)
        return JarResults(
            tfa = tfa,
            bitPressureDrop = dp,
            pumpOpenForce = pof,
            upJarHookLoad = ifJar { d.pickUpWeight - it - pofOr0 + d.upLatch + d.jarFriction + d.drag },
            cockUpHookLoad = if (below == null) null else d.pickUpWeight - below + d.jarFriction,
            downJarHookLoad = ifJar { d.slackOffWeight - it - d.downLatch - pofOr0 - d.jarFriction - d.drag },
            cockDownHookLoad = ifJar { d.slackOffWeight - it - d.jarFriction - pofOr0 },
            belowJarBuoyedWeight = below,
        )
    }

    // ---- bending stiffness ratio (Q50:R57) ----

    fun sectionModulusTerm(od: Double, id: Double): Double? = if (od <= 0) null else (od * od * od * od - id * id * id * id) / od

    fun bsr(largeOd: Double, largeId: Double, smallOd: Double, smallId: Double): BsrResult {
        val zl = sectionModulusTerm(largeOd, largeId)
        val zs = sectionModulusTerm(smallOd, smallId)
        val ratio = if (zl != null && zs != null && zs > 0) zl / zs else null
        return BsrResult(zl, zs, ratio)
    }

    /** BSR at each change of OD along the string, using IDs derived from the entered capacities. */
    private fun bsrTransitions(rows: List<StringRow>): List<BsrTransition> =
        rows.zipWithNext().mapNotNull { (upper, lower) ->
            if (upper.length <= 0 || lower.length <= 0 || upper.tubular.od == lower.tubular.od) return@mapNotNull null
            val idU = upper.internalId ?: return@mapNotNull null
            val idL = lower.internalId ?: return@mapNotNull null
            val big = if (lower.tubular.od > upper.tubular.od) lower.tubular.od to idL else upper.tubular.od to idU
            val small = if (lower.tubular.od > upper.tubular.od) upper.tubular.od to idU else lower.tubular.od to idL
            val r = bsr(big.first, big.second, small.first, small.second).bsr ?: return@mapNotNull null
            BsrTransition(upper, lower, r)
        }

    // ---- Coriolis loss (H62) ----

    fun lossRate(flowInGpm: Double, flowOutGpm: Double): Double = (flowInGpm - flowOutGpm) * 60 / K.GAL_PER_BBL

    // ---- TVD / MD projection (A69:I83) ----

    private fun survey(d: WellData): SurveyResults {
        val c1 = cos(d.tvdSurveyInc * DEGREES_TO_RADIANS)
        val addMd = d.tvdTargetMd - d.tvdSurveyMd
        val addTvd = addMd * c1
        val c2 = cos(d.mdSurveyInc * DEGREES_TO_RADIANS)
        val addTvd2 = d.mdTargetTvd - d.mdSurveyTvd
        val addMd2 = div(addTvd2, c2)
        return SurveyResults(
            tvdCos = c1,
            tvdAdditionalMd = addMd,
            tvdAdditional = addTvd,
            tvdProjected = d.tvdSurveyTvd + addTvd,
            mdCos = c2,
            mdAdditionalTvd = addTvd2,
            mdAdditional = addMd2,
            mdProjected = addMd2?.let { it + d.mdSurveyMd },
        )
    }

    // ---- well control (Ver KILL SHEET) ----

    private fun wellControl(d: WellData, w: WellResults, k: KillRateResults, c: CirculationResults): WellControlResults {
        val kmw = div(d.sidpp, K.GRAD * d.holeTvd)?.let { d.mudWeight + it }
        val krp = k.killKrp
        val icp = krp?.let { it + d.sidpp }
        val fcp = if (kmw != null && krp != null) div(kmw * krp, d.mudWeight) else null
        val stringStrokes = c.stringStrokes
        return WellControlResults(
            hydrostatic = w.presentBhp,
            formationPressure = w.presentBhp + d.sidpp,
            kmw = kmw,
            kmwSg = kmw?.let { toSg(it) },
            icp = icp,
            fcp = fcp,
            maasp = (d.lotEmw - d.mudWeight) * K.GRAD * d.shoeTvd,
            testPressure = (d.lotEmw - d.lotMudWeight) * K.GRAD * d.shoeTvd,
            pitGainM3 = d.pitGain * K.M3_PER_BBL,
            stepDownPer100 = if (icp != null && fcp != null && stringStrokes != null && stringStrokes > 0)
                (icp - fcp) * 100 / stringStrokes else null,
            stringStrokes = stringStrokes,
        )
    }
}

/** JDK 17's Math.toRadians factor: x * this is what Math.toRadians(x) returns, bit for bit. */
internal const val DEGREES_TO_RADIANS = 0.017453292519943295
