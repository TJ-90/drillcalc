package com.drillcalc.core.sheet

import com.drillcalc.core.DoubleText
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject

/**
 * The values a user has typed into sheet calculators, keyed by cell. Stored as one JSON object:
 * {"Kick Tolerance!C5": 15.5, "Pill Spot Calc!C12": "OUT", "FIT CALC!A23": null}  (null = cleared).
 */
object SheetInputs {

    @OptIn(ExperimentalSerializationApi::class)
    fun encode(inputs: Map<CellRef, CellValue>): String =
        JsonObject(
            inputs.entries.associate { (ref, v) ->
                "${ref.sheet}!${ref.addr}" to when (v) {
                    // As DoubleText writes it, as saved wells do; NaN and the infinities as before.
                    is CellValue.Num -> if (v.v.isFinite()) JsonUnquotedLiteral(DoubleText.of(v.v)) else JsonPrimitive(v.v)
                    is CellValue.Text -> JsonPrimitive(v.s)
                    is CellValue.Bool -> JsonPrimitive(v.b)
                    is CellValue.Err, CellValue.Blank -> JsonNull
                }
            },
        ).toString()

    fun decode(text: String): Map<CellRef, CellValue> = runCatching {
        Json.parseToJsonElement(text).jsonObject.entries.associate { (key, v) ->
            val ref = CellRef(key.substringBeforeLast('!'), key.substringAfterLast('!'))
            ref to when {
                v is JsonNull -> CellValue.Blank
                v is JsonPrimitive && v.isString -> CellValue.Text(v.content)
                v is JsonPrimitive && v.booleanOrNull != null -> CellValue.Bool(v.booleanOrNull!!)
                v is JsonPrimitive && v.doubleOrNull != null -> CellValue.Num(v.doubleOrNull!!)
                else -> CellValue.Blank
            }
        }
    }.getOrDefault(emptyMap())
}
