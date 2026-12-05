package com.drillcalc.core

/**
 * A double as JDK 17's java.lang.Double.toString writes it ("6892.0", "1.0E-5", "1.8446744073709552E19"), the same
 * on every platform. Kotlin/Native's own Double.toString drops a digit some doubles above 2^53 need, so its text can
 * read back as the next double.
 */
internal object DoubleText {

    /** [d], which must be finite: each caller keeps its own way with NaN and the infinities. */
    fun of(d: Double): String {
        require(d.isFinite()) { "not a finite double: $d" }
        val sb = StringBuilder(26)
        if (d.toRawBits() < 0) sb.append('-')
        val a = kotlin.math.abs(d)
        if (a == 0.0) return sb.append("0.0").toString()
        val fd = FloatDigits.of(a, compatible = true)
        val digits = fd.digits
        val n = fd.count
        val e = fd.decExponent
        when {
            // FloatingDecimal's getChars: plain between 10^-3 and 10^7, E-form outside.
            e in 1..7 -> {
                val whole = minOf(n, e)
                sb.appendRange(digits, 0, whole)
                if (whole < e) {
                    repeat(e - whole) { sb.append('0') }
                    sb.append(".0")
                } else {
                    sb.append('.')
                    if (whole < n) sb.appendRange(digits, whole, n) else sb.append('0')
                }
            }
            e in -2..0 -> {
                sb.append("0.")
                repeat(-e) { sb.append('0') }
                sb.appendRange(digits, 0, n)
            }
            else -> {
                sb.append(digits[0]).append('.')
                if (n > 1) sb.appendRange(digits, 1, n) else sb.append('0')
                sb.append('E')
                if (e <= 0) sb.append('-').append(-e + 1) else sb.append(e - 1)
            }
        }
        return sb.toString()
    }
}
