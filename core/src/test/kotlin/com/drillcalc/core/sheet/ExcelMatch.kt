package com.drillcalc.core.sheet

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.abs
import kotlin.math.max

/**
 * How a cell's value is held to a recorded spreadsheet value (Excel's saved value, or LibreOffice's recalculation):
 * null = empty ("" from a formula), {"e": code} = an error, strings exactly, numbers within 1e-9 relative.
 */
internal object ExcelMatch {

    fun describe(v: CellValue): String = when (v) {
        is CellValue.Num -> v.v.toString()
        is CellValue.Text -> "\"${v.s}\""
        is CellValue.Bool -> v.b.toString().uppercase()
        is CellValue.Err -> v.code
        CellValue.Blank -> "(blank)"
    }

    /** null = match, otherwise a description of the recorded value. */
    fun mismatch(expected: JsonElement, actual: CellValue): String? = when {
        expected is JsonNull ->
            if (actual == CellValue.Blank || actual == CellValue.Text("")) null else "(empty)"
        expected is JsonObject -> {
            val code = expected.getValue("e").jsonPrimitive.content
            if (actual == CellValue.Err(code)) null else code
        }
        expected is JsonPrimitive && expected.isString ->
            if (actual == CellValue.Text(expected.content)) null else "\"${expected.content}\""
        expected is JsonPrimitive && expected.booleanOrNull != null ->
            if (actual == CellValue.Bool(expected.booleanOrNull!!)) null else expected.content.uppercase()
        expected is JsonPrimitive -> {
            val e = expected.doubleOrNull
            val a = (actual as? CellValue.Num)?.v
            when {
                e == null -> "unreadable ${expected.content}"
                a == null -> e.toString()
                abs(a - e) <= max(1e-9, abs(e) * 1e-9) -> null
                else -> e.toString()
            }
        }
        else -> "unreadable $expected"
    }

    /** The value, or an error describing what was thrown, so one bad cell does not stop a report. */
    fun evaluate(calc: Calc, sheet: String, addr: String): CellValue = try {
        calc.value(sheet, addr)
    } catch (t: Throwable) {
        CellValue.Err("threw ${t.javaClass.simpleName}: ${t.message}")
    }
}
