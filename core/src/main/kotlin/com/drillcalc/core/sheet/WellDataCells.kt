package com.drillcalc.core.sheet

import com.drillcalc.core.Breakpoint
import com.drillcalc.core.Defaults
import com.drillcalc.core.MudType
import com.drillcalc.core.NozzleGroup
import com.drillcalc.core.Pump
import com.drillcalc.core.PumpAction
import com.drillcalc.core.ScrRow
import com.drillcalc.core.Tubular
import com.drillcalc.core.TubularType
import com.drillcalc.core.WellData
import com.drillcalc.core.WellboreConfig
import com.drillcalc.core.sheet.CellValue.Blank
import com.drillcalc.core.sheet.CellValue.Num
import com.drillcalc.core.sheet.CellValue.Text

/**
 * The shared well inputs as workbook cells. [WellData] is what the hand-built screens edit; the other
 * sheets read the same values through INPUT DATA (and the nozzles through Bits & LCM). Each entry maps
 * one input cell to its WellData field in both directions, so a sheet calculator can show a linked
 * value and write an edit back.
 */
object WellDataCells {

    const val INPUT = "INPUT DATA"
    const val BITS = "Bits & LCM"

    private class Shared(
        val ref: CellRef,
        val get: (WellData) -> CellValue,
        val set: (WellData, CellValue) -> WellData,
        /** False while the model has nowhere to keep this cell (a string-table row beyond the last component). */
        val available: (WellData) -> Boolean = { true },
    )

    private val shared: Map<CellRef, Shared> = buildList {
        fun num(addr: String, get: (WellData) -> Double, set: (WellData, Double) -> WellData, sheet: String = INPUT) =
            add(Shared(CellRef(sheet, addr), { Num(get(it)) }, { d, v -> if (v is Num) set(d, v.v) else d }))

        /** A number the workbook leaves empty when it is not entered. */
        fun optional(addr: String, get: (WellData) -> Double?, set: (WellData, Double?) -> WellData, sheet: String = INPUT) =
            add(Shared(CellRef(sheet, addr), { d -> get(d)?.let { Num(it) } ?: Blank }, { d, v -> set(d, (v as? Num)?.v) }))

        fun text(addr: String, get: (WellData) -> String, set: (WellData, String) -> WellData) =
            add(Shared(CellRef(INPUT, addr), { Text(get(it)) }, { d, v -> if (v is Text) set(d, v.s.trim()) else d }))

        // Well & hole
        num("D1", { it.holeSize }, { d, v -> d.copy(holeSize = v) })
        num("D3", { it.mudWeight }, { d, v -> d.copy(mudWeight = v) })
        num("D4", { it.holeMd }, { d, v -> d.copy(holeMd = v) })
        num("D5", { it.holeTvd }, { d, v -> d.copy(holeTvd = v) })
        num("D6", { it.casingOd }, { d, v -> d.copy(casingOd = v) })
        text("D7", { it.casingGrade }, { d, v -> d.copy(casingGrade = v) })
        num("D8", { it.casingId }, { d, v -> d.copy(casingId = v) })
        num("D9", { it.shoeMd }, { d, v -> d.copy(shoeMd = v) })
        num("D10", { it.shoeTvd }, { d, v -> d.copy(shoeTvd = v) })
        num("D11", { it.sidpp }, { d, v -> d.copy(sidpp = v) })
        num("D12", { it.sicp }, { d, v -> d.copy(sicp = v) })
        num("D13", { it.pitGain }, { d, v -> d.copy(pitGain = v) })
        num("D14", { it.lotEmw }, { d, v -> d.copy(lotEmw = v) })
        num("D15", { it.lotMudWeight }, { d, v -> d.copy(lotMudWeight = v) })
        num("D17", { it.inclination }, { d, v -> d.copy(inclination = v) })
        text("D18", { it.mudType.label }, { d, v -> d.copy(mudType = MudType.entries.firstOrNull { it.label.equals(v, true) } ?: d.mudType) })

        // Directional data
        text("J11", { it.wellType }, { d, v -> d.copy(wellType = v.uppercase()) })
        for (i in 0 until 4) {
            fun edit(d: WellData, f: (Breakpoint) -> Breakpoint) =
                d.copy(breakpoints = List(4) { k -> (d.breakpoints.getOrNull(k) ?: Breakpoint()).let { if (k == i) f(it) else it } })
            optional("J${13 + i}", { it.breakpoints.getOrNull(i)?.md }, { d, v -> edit(d) { it.copy(md = v) } })
            optional("K${13 + i}", { it.breakpoints.getOrNull(i)?.tvd }, { d, v -> edit(d) { it.copy(tvd = v) } })
        }

        // Wellbore / liner configuration
        text("N70", { it.config.label }, { d, v -> d.copy(config = WellboreConfig.entries.firstOrNull { it.label.equals(v, true) } ?: d.config) })
        num("N74", { it.linerTopMd }, { d, v -> d.copy(linerTopMd = v) })
        num("O74", { it.linerTopTvd }, { d, v -> d.copy(linerTopTvd = v) })
        optional("M75", { it.parentId.takeIf { v -> v != 0.0 } }, { d, v -> d.copy(parentId = v ?: 0.0) })
        num("N75", { it.parentTopMd }, { d, v -> d.copy(parentTopMd = v) })
        num("O75", { it.parentTopTvd }, { d, v -> d.copy(parentTopTvd = v) })
        optional("P75", { it.parentShoeMd.takeIf { v -> v != 0.0 } }, { d, v -> d.copy(parentShoeMd = v ?: 0.0) })
        optional("Q75", { it.parentShoeTvd.takeIf { v -> v != 0.0 } }, { d, v -> d.copy(parentShoeTvd = v ?: 0.0) })
        optional("M76", { it.outerId.takeIf { v -> v != 0.0 } }, { d, v -> d.copy(outerId = v ?: 0.0) })
        optional("P76", { it.outerShoeMd.takeIf { v -> v != 0.0 } }, { d, v -> d.copy(outerShoeMd = v ?: 0.0) })
        optional("Q76", { it.outerShoeTvd.takeIf { v -> v != 0.0 } }, { d, v -> d.copy(outerShoeTvd = v ?: 0.0) })

        // Mud pumps R9:T14
        "RST".forEachIndexed { i, col ->
            fun edit(d: WellData, f: (Pump) -> Pump) = d.copy(pumps = d.pumps.mapIndexed { k, p -> if (k == i) f(p) else p })
            fun pump(d: WellData) = d.pumps.getOrElse(i) { Pump() }
            num("${col}9", { pump(it).pistons.toDouble() }, { d, v -> edit(d) { it.copy(pistons = v.toInt()) } })
            text("${col}10", { if (pump(it).action == PumpAction.DOUBLE) "D" else "S" }, { d, v -> edit(d) { it.copy(action = if (v.equals("D", true)) PumpAction.DOUBLE else PumpAction.SINGLE) } })
            num("${col}11", { pump(it).liner }, { d, v -> edit(d) { it.copy(liner = v) } })
            num("${col}12", { pump(it).rod }, { d, v -> edit(d) { it.copy(rod = v) } })
            num("${col}13", { pump(it).stroke }, { d, v -> edit(d) { it.copy(stroke = v) } })
            num("${col}14", { pump(it).efficiency }, { d, v -> edit(d) { it.copy(efficiency = v) } })
        }

        // KRP chart A21:D23 and kill-rate selections
        for (r in 0 until 3) {
            fun edit(d: WellData, f: (ScrRow) -> ScrRow) = d.copy(scrRows = d.scrRows.mapIndexed { k, row -> if (k == r) f(row) else row })
            num("A${21 + r}", { it.scrRows.getOrNull(r)?.spm ?: 0.0 }, { d, v -> edit(d) { it.copy(spm = v) } })
            "BCD".forEachIndexed { p, col ->
                num("$col${21 + r}", { it.scrRows.getOrNull(r)?.pressures?.getOrNull(p) ?: 0.0 }, { d, v -> edit(d) { row -> row.copy(pressures = row.pressures.mapIndexed { k, x -> if (k == p) v else x }) } })
            }
        }
        fun pumpIndex(name: String, fallback: Int) = Defaults.pumpNames.indexOfFirst { it.equals(name, true) }.takeIf { it >= 0 } ?: fallback
        text("D37", { Defaults.pumpNames.getOrElse(it.killPump) { "MP-1" } }, { d, v -> d.copy(killPump = pumpIndex(v, d.killPump)) })
        num("D38", { it.scrRows.getOrNull(it.killScr)?.spm ?: 0.0 }, { d, v -> d.copy(killScr = d.scrRows.indexOfFirst { it.spm == v }.takeIf { it >= 0 } ?: d.killScr) })
        num("H32", { it.desiredSpm }, { d, v -> d.copy(desiredSpm = v) })
        text("H33", { Defaults.pumpNames.getOrElse(it.desiredPump) { "MP-1" } }, { d, v -> d.copy(desiredPump = pumpIndex(v, d.desiredPump)) })

        // Lag & cycle, mud
        num("Q32", { it.drillingSpm }, { d, v -> d.copy(drillingSpm = v) })
        num("U34", { it.requiredGpm }, { d, v -> d.copy(requiredGpm = v) })
        num("T23", { it.yieldPoint }, { d, v -> d.copy(yieldPoint = v) })
        num("T24", { it.lossRateBph }, { d, v -> d.copy(lossRateBph = v) })
        num("V21", { it.fann600 }, { d, v -> d.copy(fann600 = v) })
        num("V22", { it.fann300 }, { d, v -> d.copy(fann300 = v) })
        num("V25", { it.fann6 }, { d, v -> d.copy(fann6 = v) })
        num("V26", { it.fann3 }, { d, v -> d.copy(fann3 = v) })

        // Drill string rows 44-50: the list is laid out top-down; unused rows are empty.
        for (i in 0 until Defaults.MAX_STRING_COMPONENTS) {
            val row = 44 + i
            fun edit(d: WellData, f: (Tubular) -> Tubular) =
                if (i < d.string.size) d.copy(string = d.string.mapIndexed { k, t -> if (k == i) f(t) else t }) else d
            val present = { d: WellData -> i < d.string.size }
            fun row(addr: String, get: (Tubular) -> Double?, set: (Tubular, Double) -> Tubular) =
                add(Shared(CellRef(INPUT, addr), { d -> d.string.getOrNull(i)?.let(get)?.let { Num(it) } ?: Blank }, { d, v -> edit(d) { set(it, (v as? Num)?.v ?: 0.0) } }, present))
            add(Shared(CellRef(INPUT, "A$row"), { d -> d.string.getOrNull(i)?.let { Text(sheetName(it.type)) } ?: Blank }, { d, v ->
                val type = (v as? Text)?.let { t -> TubularType.entries.firstOrNull { sheetName(it).equals(t.s.trim(), true) } }
                if (type == null) d else edit(d) { it.copy(type = type) }
            }, present))
            row("B$row", { it.od }, { t, v -> t.copy(od = v) })
            row("C$row", { it.ppf }, { t, v -> t.copy(ppf = v) })
            if (i > 0) row("D$row", { it.length }, { t, v -> t.copy(length = v) })
            row("E$row", { it.capacity }, { t, v -> t.copy(capacity = v) })
            row("K$row", { t -> t.tensile.takeIf { it != 0.0 } }, { t, v -> t.copy(tensile = v) })
        }
        num("R42", { it.blockWeight }, { d, v -> d.copy(blockWeight = v) })
        add(Shared(CellRef(INPUT, "R44"), { d -> Text(if (d.string.any { it.type == TubularType.JAR }) "YES" else "NO") }, { d, _ -> d }))

        // Jar
        num("V40", { it.pumpOpenArea }, { d, v -> d.copy(pumpOpenArea = v) })
        text("V41", { if (it.jarWithCirculation) "YES" else "NO" }, { d, v -> d.copy(jarWithCirculation = v.equals("YES", true)) })
        num("V43", { it.pickUpWeight }, { d, v -> d.copy(pickUpWeight = v) })
        num("V44", { it.slackOffWeight }, { d, v -> d.copy(slackOffWeight = v) })
        num("V45", { it.jarFriction }, { d, v -> d.copy(jarFriction = v) })
        num("V46", { it.upLatch }, { d, v -> d.copy(upLatch = v) })
        num("V47", { it.downLatch }, { d, v -> d.copy(downLatch = v) })
        num("V52", { it.drag }, { d, v -> d.copy(drag = v) })

        // Bending stiffness, Coriolis, survey projection
        num("R51", { it.bsrLargeOd }, { d, v -> d.copy(bsrLargeOd = v) })
        num("R52", { it.bsrLargeId }, { d, v -> d.copy(bsrLargeId = v) })
        num("R53", { it.bsrSmallOd }, { d, v -> d.copy(bsrSmallOd = v) })
        num("R54", { it.bsrSmallId }, { d, v -> d.copy(bsrSmallId = v) })
        num("H54", { it.coriolisIn }, { d, v -> d.copy(coriolisIn = v) })
        num("H55", { it.coriolisOut }, { d, v -> d.copy(coriolisOut = v) })
        num("B74", { it.tvdSurveyMd }, { d, v -> d.copy(tvdSurveyMd = v) })
        num("B75", { it.tvdSurveyInc }, { d, v -> d.copy(tvdSurveyInc = v) })
        num("B76", { it.tvdSurveyTvd }, { d, v -> d.copy(tvdSurveyTvd = v) })
        num("B80", { it.tvdTargetMd }, { d, v -> d.copy(tvdTargetMd = v) })
        num("I74", { it.mdSurveyMd }, { d, v -> d.copy(mdSurveyMd = v) })
        num("I75", { it.mdSurveyInc }, { d, v -> d.copy(mdSurveyInc = v) })
        num("I76", { it.mdSurveyTvd }, { d, v -> d.copy(mdSurveyTvd = v) })
        num("I80", { it.mdTargetTvd }, { d, v -> d.copy(mdTargetTvd = v) })

        // Bits & LCM: twelve nozzle cells and the flow rate
        num("M2", { it.bitFlowRate }, { d, v -> d.copy(bitFlowRate = v) }, sheet = BITS)
        "ABCDEFGHIJKL".forEachIndexed { i, col ->
            optional("${col}2", { nozzleSlots(it)[i] }, { d, v ->
                // Positional: clearing one cell leaves the others where they are.
                val slots = nozzleSlots(d).toMutableList().also { it[i] = v }
                d.copy(nozzleSlots = slots, nozzles = groupNozzles(slots.filterNotNull()))
            }, sheet = BITS)
        }
    }.associateBy { it.ref }

    /** The name the workbook's string table uses for a component type. */
    private fun sheetName(type: TubularType): String = type.label.uppercase()

    /** The twelve nozzle cells in order: as last edited on Bits & LCM, else the groups laid out left to right. */
    private fun nozzleSlots(d: WellData): List<Double?> {
        val slots = d.nozzleSlots ?: d.nozzles.flatMap { g -> List(g.count.coerceIn(0, 12)) { g.size32 } }
        return List(12) { slots.getOrNull(it) }
    }

    /** Consecutive equal sizes become one group, the form the Jarring screen edits. */
    private fun groupNozzles(sizes: List<Double>): List<NozzleGroup> = buildList {
        for (size in sizes) {
            val last = lastOrNull()
            if (last != null && last.size32 == size) set(lastIndex, last.copy(count = last.count + 1)) else add(NozzleGroup(1, size))
        }
    }

    fun isShared(ref: CellRef): Boolean = ref in shared

    /**
     * Cells that pick among fixed options (kill pump, kill SCR, jar present). A sheet that links to one shows it
     * read-only: a free-typed value such as an SCR that is not in the KRP chart has no place in [WellData], and
     * dropping it silently would leave the sheet showing results for a different rate than the one typed.
     */
    private val selections = setOf("D37", "D38", "H33", "R44").map { CellRef(INPUT, it) }.toSet()

    /** Whether a value linked from [ref] can be edited where it is shown, given the current well data. */
    fun isEditable(d: WellData, ref: CellRef): Boolean = ref !in selections && shared[ref]?.available?.invoke(d) == true

    /** Every shared input as a cell value, ready to pass to [Workbook.calc]. */
    fun toCells(d: WellData): Map<CellRef, CellValue> = shared.mapValues { it.value.get(d) }

    fun get(d: WellData, ref: CellRef): CellValue? = shared[ref]?.get?.invoke(d)

    /** [d] with one shared cell changed, or null when [ref] is not a shared input. */
    fun set(d: WellData, ref: CellRef, value: CellValue): WellData? {
        val cell = shared[ref] ?: return null
        return if (cell.get(d) == value) d else cell.set(d, value)
    }
}
