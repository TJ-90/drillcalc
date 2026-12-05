@file:OptIn(ExperimentalSerializationApi::class)

package com.drillcalc.core

import com.drillcalc.core.sheet.CellRef
import com.drillcalc.core.sheet.CellValue
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import java.util.SplittableRandom
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Saved wells write every double through DoubleText, so the text is what Android has always saved. */
class SavedNumbersTest {

    @Test
    fun everyDoubleInAWellIsWrittenByDoubleText() {
        val doubles = mutableListOf<String>()
        // Every element of every class a well saves, lists and nullable values included; a class is entered once per path.
        fun walk(d: SerialDescriptor, path: String, classes: Set<String>) {
            // A Float would go through the platform's own toString, which the iPhone gets wrong for doubles too.
            if (d.kind == PrimitiveKind.DOUBLE || d.kind == PrimitiveKind.FLOAT) doubles += "$path ${d.serialName}"
            if (d.kind == StructureKind.CLASS && d.serialName in classes) return
            for (i in 0 until d.elementsCount) walk(d.getElementDescriptor(i), "$path.${d.getElementName(i)}", classes + d.serialName)
        }
        walk(WellData.serializer().descriptor, "WellData", emptySet())
        val other = doubles.filter { !it.endsWith(" ${SavedDouble.descriptor.serialName}") && !it.endsWith(" ${SavedDouble.descriptor.serialName}?") }
        assertTrue(doubles.any { it.startsWith("WellData.scrRows.0.pressures.0 ") }, "a list of doubles was not reached: $doubles")
        assertTrue(doubles.size > 50, "found only ${doubles.size} doubles: $doubles")
        assertTrue(other.isEmpty(), "doubles written without DoubleText: $other")
    }

    @Test
    fun savedTextIsJavasAndReadsBackExactly() {
        val r = SplittableRandom(SEED)
        repeat(20_000) {
            val well = r.nextWell()
            val text = WellsJson.encode(Wells.single(well.data, well.inputs))
            val back = WellsJson.decode(text)!!.active
            assertEquals(well.data, back.data)
            assertEquals(well.inputs, back.inputs)
            // Android's text: every double as java.lang.Double.toString writes it, everything else as it stands.
            assertEquals(javaNumbers(Json.parseToJsonElement(text)).toString(), text)
        }
    }

    private fun javaNumbers(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { javaNumbers(it.value) })
        is JsonArray -> JsonArray(e.map(::javaNumbers))
        is JsonPrimitive -> if (!e.isString && ('.' in e.content || 'E' in e.content)) JsonUnquotedLiteral(java.lang.Double.toString(e.content.toDouble())) else e
    }
}

internal class RandomWell(val data: WellData, val inputs: Map<CellRef, CellValue>)

/** A well with a random value in every double it saves, and some typed sheet inputs. */
internal fun SplittableRandom.nextWell(): RandomWell {
    fun d(): Double = when (nextInt(3)) {
        0 -> nextFiniteDouble()
        1 -> nextLong().toDouble()
        else -> nextDouble(0.0, 20_000.0)
    }
    fun maybe(): Double? = if (nextBoolean()) d() else null
    val data = WellData(
        holeSize = d(), mudWeight = d(), holeMd = d(), holeTvd = d(), casingOd = d(), casingId = d(), shoeMd = d(), shoeTvd = d(),
        inclination = d(), breakpoints = List(4) { Breakpoint(maybe(), maybe()) },
        sidpp = d(), sicp = d(), pitGain = d(), lotEmw = d(), lotMudWeight = d(),
        linerTopMd = d(), linerTopTvd = d(), parentId = d(), parentTopMd = d(), parentTopTvd = d(), parentShoeMd = d(),
        parentShoeTvd = d(), outerId = d(), outerShoeMd = d(), outerShoeTvd = d(),
        pumps = List(3) { Pump(nextInt(1, 7), PumpAction.entries[nextInt(2)], d(), d(), d(), d()) },
        scrRows = List(3) { ScrRow(d(), List(3) { d() }) },
        desiredSpm = d(), drillingSpm = d(), requiredGpm = d(), yieldPoint = d(), lossRateBph = d(),
        fann600 = d(), fann300 = d(), fann6 = d(), fann3 = d(),
        string = List(nextInt(1, 8)) { Tubular(it + 1L, TubularType.entries[nextInt(TubularType.entries.size)], d(), d(), d(), d(), d()) },
        blockWeight = d(), bitFlowRate = d(), nozzles = List(nextInt(1, 4)) { NozzleGroup(nextInt(1, 10), d()) },
        nozzleSlots = if (nextBoolean()) null else List(12) { maybe() },
        pumpOpenArea = d(), pickUpWeight = d(), slackOffWeight = d(), jarFriction = d(), upLatch = d(), downLatch = d(), drag = d(),
        bsrLargeOd = d(), bsrLargeId = d(), bsrSmallOd = d(), bsrSmallId = d(), coriolisIn = d(), coriolisOut = d(),
        tvdSurveyMd = d(), tvdSurveyInc = d(), tvdSurveyTvd = d(), tvdTargetMd = d(),
        mdSurveyMd = d(), mdSurveyInc = d(), mdSurveyTvd = d(), mdTargetTvd = d(),
    )
    val inputs = buildMap<CellRef, CellValue> {
        repeat(nextInt(0, 6)) { put(CellRef("Kick Tolerance", "C${5 + it}"), CellValue.Num(d())) }
        put(CellRef("Hydraulics", "B4"), CellValue.Text("MP-${nextInt(1, 4)}"))
        put(CellRef("Hydraulics", "B5"), CellValue.Bool(nextBoolean()))
    }
    return RandomWell(data, inputs)
}
