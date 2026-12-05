// Every double the saved classes below hold is written by SavedDouble.
@file:UseSerializers(SavedDouble::class)

package com.drillcalc.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonUnquotedLiteral

/*
 * Input model. One WellData instance is the equivalent of every green input cell on the
 * INPUT DATA sheet of ALL_IN_1_KILL_SHEET.xlsx. Defaults are the values saved in the workbook,
 * so a fresh install reproduces the sheet's numbers. Cell references are noted for traceability.
 */

enum class MudType(val label: String) { OBM("OBM"), WBM("WBM") }

enum class PumpAction(val label: String) { SINGLE("Single"), DOUBLE("Double") }

enum class WellboreConfig(val label: String) {
    CASING_TO_SURFACE("Casing to surface"),
    LINER_IN_CASING("Liner inside casing"),
    LINER_IN_LINER("Liner inside liner"),
}

enum class TubularType(val label: String, val isBha: Boolean) {
    DP("DP", false),
    HWDP("HWDP", true),
    DC("DC", true),
    JAR("Jar", true),
    ACCELERATOR("Accelerator", true),
    MWD("MWD / LWD", true),
    MOTOR("Motor / RSS", true),
    STABILIZER("Stabilizer", true),
    SUB("Sub / XO", true),
    OTHER("Other", true),
}

/** One line of the DRILL STRING DETAILS table (rows 44-50). Listed top (surface) to bottom (bit). */
@Serializable
data class Tubular(
    val id: Long,
    val type: TubularType,
    /** Outside diameter, in (col B). */
    val od: Double,
    /** Nominal weight, lb/ft (col C). */
    val ppf: Double,
    /** Length, ft (col D). Ignored for the top component, which fills the hole to bit (D44). */
    val length: Double,
    /** Internal capacity, bbl/ft (col E). */
    val capacity: Double,
    /** Connection tensile strength, klbs (col K). 0 = not entered. */
    val tensile: Double = 0.0,
)

/** Mud pump discharge details (Q8:T16). */
@Serializable
data class Pump(
    val pistons: Int = 5,
    val action: PumpAction = PumpAction.SINGLE,
    /** Liner / bore diameter D, in. */
    val liner: Double = 5.5,
    /** Piston-rod diameter d, in (double-acting only). */
    val rod: Double = 0.0,
    /** Stroke length L, in. */
    val stroke: Double = 12.0,
    /** Volumetric efficiency as a fraction (0.97 = 97 %). */
    val efficiency: Double = 0.97,
)

/** One row of the KRP / SCR chart (A21:D23): slow pump rate and pressure for MP-1, MP-2, MP-3. */
@Serializable
data class ScrRow(val spm: Double, val pressures: List<Double>)

/** n nozzles of the same size (in 32nds of an inch). */
@Serializable
data class NozzleGroup(val count: Int, val size32: Double)

/** A directional break-point (J13:K16). Null = not entered. */
@Serializable
data class Breakpoint(val md: Double? = null, val tvd: Double? = null)

object WellTypes {
    const val VERTICAL = "VERTICAL"
    val all = listOf(VERTICAL, "BUILD-HOLD", "HORIZONTAL", "S-SHAPED", "BUILD-HOLD-BUILD")
}

@Serializable
data class WellData(
    // ---- Well & hole (D1:D18) ----
    val holeSize: Double = 16.0,
    val mudWeight: Double = 12.7,
    val holeMd: Double = 6892.0,
    val holeTvd: Double = 6892.0,
    val casingOd: Double = 18.625,
    val casingGrade: String = "R-95",
    val casingId: Double = 17.239,
    val shoeMd: Double = 5778.0,
    val shoeTvd: Double = 5778.0,
    val mudType: MudType = MudType.OBM,
    /** Inclination, degrees (D17). */
    val inclination: Double = 0.0,

    // ---- Directional data (I10:K16) — drives the deviated kill sheet ----
    val wellType: String = WellTypes.VERTICAL,
    /** KOP, EOB and the two further break-points from the survey; blank until entered. */
    val breakpoints: List<Breakpoint> = List(4) { Breakpoint() },

    // ---- Well-control inputs (D11:D15) ----
    val sidpp: Double = 730.0,
    val sicp: Double = 2600.0,
    val pitGain: Double = 0.0,
    val lotEmw: Double = 16.5,
    val lotMudWeight: Double = 9.5,

    // ---- Wellbore / liner configuration (K69:Q83) ----
    val config: WellboreConfig = WellboreConfig.CASING_TO_SURFACE,
    val linerTopMd: Double = 0.0,
    val linerTopTvd: Double = 0.0,
    val parentId: Double = 0.0,
    val parentTopMd: Double = 0.0,
    val parentTopTvd: Double = 0.0,
    val parentShoeMd: Double = 0.0,
    val parentShoeTvd: Double = 0.0,
    val outerId: Double = 0.0,
    val outerShoeMd: Double = 0.0,
    val outerShoeTvd: Double = 0.0,

    // ---- Mud pumps (R9:T14) & kill-rate selections (A20:H39) ----
    val pumps: List<Pump> = listOf(Pump(), Pump(), Pump()),
    /** Mud pump used for killing / circulation calcs: 0 = MP-1 … 2 = MP-3 (D37). */
    val killPump: Int = 2,
    val scrRows: List<ScrRow> = listOf(
        ScrRow(20.0, listOf(310.0, 310.0, 305.0)),
        ScrRow(30.0, listOf(450.0, 460.0, 460.0)),
        ScrRow(40.0, listOf(642.0, 635.0, 630.0)),
    ),
    /** Index into [scrRows] of the SCR used for killing (D38). */
    val killScr: Int = 1,
    /** Desired kill SPM (H32). */
    val desiredSpm: Double = 50.0,
    /** Pump for the desired-SPM KRP (H33). */
    val desiredPump: Int = 2,
    /** SCR row used as the base for the desired-SPM KRP (the sheet uses the 30 spm row). */
    val desiredBaseScr: Int = 1,

    // ---- Lag, cycle strokes & time (Q30:U36) ----
    val drillingSpm: Double = 151.0,
    val requiredGpm: Double = 1100.0,

    // ---- Mud parameters (Q20:V28) ----
    val yieldPoint: Double = 11.0,
    val lossRateBph: Double = 0.0,
    val fann600: Double = 55.0,
    val fann300: Double = 34.0,
    val fann6: Double = 7.0,
    val fann3: Double = 6.0,

    // ---- Drill string & weights (A43:K50, R42) ----
    val string: List<Tubular> = Defaults.string,
    val blockWeight: Double = 70.0,

    // ---- Jar calculation (U38:V52) + bit pressure drop (Bits & LCM!A1:B7) ----
    val bitFlowRate: Double = 900.0,
    val nozzles: List<NozzleGroup> = listOf(NozzleGroup(9, 16.0)),
    /**
     * The twelve nozzle cells of Bits & LCM (A2:L2) by position, blanks kept, once one of them has been edited
     * there. Null = the cells follow [nozzles] in order. [nozzles] always holds the same nozzles as groups.
     */
    val nozzleSlots: List<Double?>? = null,
    val pumpOpenArea: Double = 30.7,
    val jarWithCirculation: Boolean = true,
    val pickUpWeight: Double = 300.0,
    val slackOffWeight: Double = 300.0,
    val jarFriction: Double = 10.0,
    val upLatch: Double = 100.0,
    val downLatch: Double = 45.0,
    val drag: Double = 0.0,

    // ---- Bending stiffness ratio (Q50:R55) ----
    val bsrLargeOd: Double = 14.0,
    val bsrLargeId: Double = 3.5,
    val bsrSmallOd: Double = 5.5,
    val bsrSmallId: Double = 4.0,

    // ---- Coriolis loss rate (E53:H62) ----
    val coriolisIn: Double = 900.0,
    val coriolisOut: Double = 875.0,

    // ---- TVD / MD projection (A69:I83) ----
    val tvdSurveyMd: Double = 11852.0,
    val tvdSurveyInc: Double = 21.08,
    val tvdSurveyTvd: Double = 11707.35,
    val tvdTargetMd: Double = 11894.0,
    val mdSurveyMd: Double = 11245.0,
    val mdSurveyInc: Double = 20.9,
    val mdSurveyTvd: Double = 11140.96,
    val mdTargetTvd: Double = 11230.0,
)

object Defaults {
    /** The drill string saved in the workbook (A44:K50). */
    val string: List<Tubular> = listOf(
        Tubular(1, TubularType.DP, 5.5, 24.7, 0.0, 0.0208, 703.0),
        Tubular(2, TubularType.HWDP, 5.5, 91.75, 94.8, 0.0155, 1455.0),
        Tubular(3, TubularType.HWDP, 6.625, 74.14, 96.36, 0.0197, 1671.0),
        Tubular(4, TubularType.DC, 8.25, 154.96, 93.1 + 2.55, 0.00761, 0.0),
        Tubular(5, TubularType.JAR, 8.25, 234.39, 18.04, 0.0076, 1816.0),
        Tubular(6, TubularType.DC, 8.25, 154.96, 92.87, 0.0076, 1816.0),
        Tubular(7, TubularType.DC, 10.0, 234.39, 343.02, 0.0088, 3143.0),
    )

    val pumpNames = listOf("MP-1", "MP-2", "MP-3")

    /** The workbook's drill-string table has seven rows (44-50). */
    const val MAX_STRING_COMPONENTS = 7
}

/**
 * How saved data writes a double: as [DoubleText], so a well saved on an iPhone reads back as the same numbers and
 * reads as Android has always written it. NaN and the infinities go to the format as before (JSON refuses them).
 */
@OptIn(ExperimentalSerializationApi::class)
internal object SavedDouble : KSerializer<Double> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("com.drillcalc.core.SavedDouble", PrimitiveKind.DOUBLE)

    override fun serialize(encoder: Encoder, value: Double) {
        if (encoder is JsonEncoder && value.isFinite()) encoder.encodeJsonElement(JsonUnquotedLiteral(DoubleText.of(value)))
        else encoder.encodeDouble(value)
    }

    override fun deserialize(decoder: Decoder): Double = decoder.decodeDouble()
}

/** Persistence format for [WellData]. Unknown keys are ignored and missing keys take their defaults. */
object WellDataJson {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun encode(d: WellData): String = json.encodeToString(WellData.serializer(), d)

    fun decode(s: String): WellData? = runCatching { json.decodeFromString(WellData.serializer(), s) }.getOrNull()
}
