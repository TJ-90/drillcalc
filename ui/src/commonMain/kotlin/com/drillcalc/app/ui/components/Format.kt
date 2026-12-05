package com.drillcalc.app.ui.components

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

const val DASH = "—"

/** Display formatting: fixed decimals, thousands separators, "—" for undefined. */
fun fmt(v: Double?, decimals: Int, grouping: Boolean = true): String {
    if (v == null || !v.isFinite()) return DASH
    val clean = if (abs(v) < 0.5 * 10.0.pow(-decimals)) 0.0 else v
    val pattern = if (grouping) "%,.${decimals}f" else "%.${decimals}f"
    return String.format(Locale.US, pattern, clean)
}

fun fmtPct(fraction: Double?, decimals: Int = 1): String = if (fraction == null || !fraction.isFinite()) DASH else fmt(fraction * 100, decimals) + "%"

/** Editing formatting: up to 10 significant digits, no trailing zeros, no grouping. */
fun fmtInput(v: Double): String {
    if (!v.isFinite()) return ""
    if (v == 0.0) return "0"
    return BigDecimal(v).round(MathContext(10)).stripTrailingZeros().toPlainString()
}

/** An input shown at rest: the exact number entered, with thousands separators (6892 -> "6,892"). */
fun fmtInputGrouped(v: Double): String {
    val raw = fmtInput(v)
    if (raw.isEmpty()) return raw
    val neg = raw.startsWith("-")
    val body = raw.removePrefix("-")
    val whole = body.substringBefore('.')
    val frac = body.substringAfter('.', "")
    val grouped = whole.reversed().chunked(3).joinToString(",").reversed()
    return (if (neg) "-" else "") + grouped + (if (frac.isEmpty()) "" else ".$frac")
}

/** Minutes as "1 h 19 min" / "6.3 min". */
fun fmtMinutes(min: Double?): String {
    if (min == null || !min.isFinite()) return DASH
    if (min < 10) return fmt(min, 1, false) + " min"
    val total = min.roundToLong()
    val h = total / 60
    val m = total % 60
    return if (h == 0L) "$m min" else "$h h ${m} min"
}

/** 18.625 → "18⅝", 5.5 → "5½", 8.25 → "8¼"; other values with up to 3 decimals. */
fun fmtInches(v: Double): String {
    val whole = v.toLong()
    val frac = v - whole
    val glyph = when {
        abs(frac) < 1e-9 -> ""
        abs(frac - 0.125) < 1e-9 -> "⅛"
        abs(frac - 0.25) < 1e-9 -> "¼"
        abs(frac - 0.375) < 1e-9 -> "⅜"
        abs(frac - 0.5) < 1e-9 -> "½"
        abs(frac - 0.625) < 1e-9 -> "⅝"
        abs(frac - 0.75) < 1e-9 -> "¾"
        abs(frac - 0.875) < 1e-9 -> "⅞"
        else -> null
    }
    return if (glyph != null) "$whole$glyph″" else fmtInput(v) + "″"
}
