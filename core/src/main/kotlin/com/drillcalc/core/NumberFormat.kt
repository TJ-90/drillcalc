package com.drillcalc.core

import kotlin.math.floor

/** Numbers as the app writes them, the same on every phone. */
object NumberFormat {

    /**
     * [v] with [decimals] places, "," between thousands when [grouping]: what Java 17's
     * String.format(Locale.US, "%,.Nf" or "%.Nf", v) writes. Like it, this rounds half up on the decimal digits
     * that name the double (2.675 gives 2.68), not on its exact binary value (2.67499999…).
     */
    fun fixed(v: Double, decimals: Int, grouping: Boolean): String {
        require(decimals >= 0) { "decimals < 0: $decimals" }
        if (v.isNaN()) return "NaN"
        val sign = if (v.toRawBits() < 0) "-" else ""
        val a = kotlin.math.abs(v)
        if (a.isInfinite()) return sign + "Infinity"
        val text = fixedDigits(a, decimals)
        return sign + if (grouping) group(text) else text
    }

    /**
     * [v] to [digits] significant digits, halves rounded up, with no trailing zeros and no exponent: what
     * BigDecimal(v).round(MathContext(digits)).stripTrailingZeros().toPlainString() writes. Rounds the exact
     * binary value. [digits] 0 gives every digit.
     */
    fun significant(v: Double, digits: Int): String =
        Dec.exact(v).round(digits, Rounding.HALF_UP).stripTrailingZeros().toPlainString()

    /** java.util.Formatter's "%.Nf" body for a finite [a] >= 0. */
    private fun fixedDigits(a: Double, precision: Int): String {
        val fd = if (a == 0.0) FloatDigits(charArrayOf('0'), 1, 0) else FloatDigits.of(a)
        val digits = fd.digits
        val n = fd.count
        val exp = applyPrecision(fd.decExponent, digits, n, fd.decExponent + precision)
        val mantissa = StringBuilder()
        if (exp > 0) {
            if (n < exp) {
                mantissa.appendRange(digits, 0, n)
                repeat(exp - n) { mantissa.append('0') }
            } else {
                val t = minOf(n - exp, precision)
                mantissa.appendRange(digits, 0, exp)
                if (t > 0) mantissa.append('.').appendRange(digits, exp, exp + t)
            }
        } else {
            val zeros = maxOf(0, minOf(-exp, precision))
            val t = maxOf(0, minOf(n, precision + exp))
            if (zeros > 0 || t > 0) {
                mantissa.append("0.")
                repeat(zeros) { mantissa.append('0') }
                mantissa.appendRange(digits, 0, t)
            } else {
                mantissa.append('0')
            }
        }
        val dot = mantissa.indexOf('.')
        val have = if (dot < 0) 0 else mantissa.length - dot - 1
        if (have < precision) {
            if (dot < 0) mantissa.append('.')
            repeat(precision - have) { mantissa.append('0') }
        }
        return mantissa.toString()
    }

    /** Rounds [digits] half up to [prec] of them; returns the decimal exponent, one higher on a carry out. */
    private fun applyPrecision(decExp: Int, digits: CharArray, n: Int, prec: Int): Int {
        if (prec >= n || prec < 0) return decExp
        if (prec == 0) {
            return if (digits[0] >= '5') {
                digits[0] = '1'
                digits.fill('0', 1, n)
                decExp + 1
            } else {
                digits.fill('0', 0, n)
                decExp
            }
        }
        if (digits[prec] >= '5') {
            var i = prec - 1
            while (digits[i] == '9' && i > 0) i--
            if (digits[i] == '9') {
                digits[0] = '1'
                digits.fill('0', 1, n)
                return decExp + 1
            }
            digits[i] = digits[i] + 1
            digits.fill('0', i + 1, n)
        } else {
            digits.fill('0', prec, n)
        }
        return decExp
    }

    private fun group(text: String): String {
        val dot = text.indexOf('.').let { if (it < 0) text.length else it }
        val sb = StringBuilder(text.length + dot / 3)
        for (j in text.indices) {
            sb.append(text[j])
            if (j < dot - 1 && (dot - j) % 3 == 1) sb.append(',')
        }
        return sb.toString()
    }
}

/**
 * The decimal digits OpenJDK's FloatingDecimal gives a positive double: for java.util.Formatter, the shortest that
 * read back as the double in most cases, at least two in the general case, and more for some integers
 * (2.82879384806159E17 gives 282879384806159008); with [of]'s compatible, the digits Double.toString writes, which
 * may stop at one between 10^-3 and 10^7. The value is 0.d1d2… × 10^[decExponent].
 */
internal class FloatDigits(val digits: CharArray, val count: Int, val decExponent: Int) {

    companion object {
        private const val EXP_SHIFT = 52
        private const val FRACT_HOB = 1L shl EXP_SHIFT
        private const val SIGNIF_MASK = FRACT_HOB - 1

        private val SMALL_5_POW = IntArray(14).also { p -> p[0] = 1; for (i in 1 until 14) p[i] = p[i - 1] * 5 }
        private val LONG_5_POW = LongArray(27).also { p -> p[0] = 1; for (i in 1 until 27) p[i] = p[i - 1] * 5 }

        /** Bits needed for 5^i (0 for i = 0, as FloatingDecimal's table has it). */
        private val N_5_BITS = IntArray(27) { if (it == 0) 0 else 64 - LONG_5_POW[it].countLeadingZeroBits() }

        /** Whole decimal digits in 2^p, as FloatingDecimal's table has them. */
        private val INSIGNIFICANT_DIGITS = intArrayOf(
            0, 0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 3, 4, 4, 4, 5, 5, 5, 6, 6, 6, 6, 7, 7, 7, 8, 8, 8, 9, 9, 9, 9,
            10, 10, 10, 11, 11, 11, 12, 12, 12, 12, 13, 13, 13, 14, 14, 14, 15, 15, 15, 15, 16, 16, 16, 17, 17, 17,
            18, 18, 18, 19,
        )

        fun of(d: Double, compatible: Boolean = false): FloatDigits {
            val bits = d.toRawBits()
            var fractBits = bits and SIGNIF_MASK
            var binExp = ((bits ushr EXP_SHIFT) and 0x7FF).toInt()
            val nSignificantBits: Int
            if (binExp == 0) {
                val leadingZeros = fractBits.countLeadingZeroBits()
                val shift = leadingZeros - (63 - EXP_SHIFT)
                fractBits = fractBits shl shift
                binExp = 1 - shift
                nSignificantBits = 64 - leadingZeros
            } else {
                fractBits = fractBits or FRACT_HOB
                nSignificantBits = EXP_SHIFT + 1
            }
            return dtoa(binExp - 1023, fractBits, nSignificantBits, compatible)
        }

        private fun dtoa(binExp: Int, fractBitsIn: Long, nSignificantBits: Int, compatible: Boolean): FloatDigits {
            var fractBits = fractBitsIn
            val tailZeros = fractBits.countTrailingZeroBits()
            val nFractBits = EXP_SHIFT + 1 - tailZeros
            val nTinyBits = maxOf(0, nFractBits - binExp - 1)
            if (binExp in -21..62 && nTinyBits < LONG_5_POW.size && nFractBits + N_5_BITS[nTinyBits] < 64 && nTinyBits == 0) {
                val insignificant = if (binExp > nSignificantBits) insignificantDigits(binExp - nSignificantBits - 1) else 0
                val value = if (binExp >= EXP_SHIFT) fractBits shl (binExp - EXP_SHIFT) else fractBits ushr (EXP_SHIFT - binExp)
                return longDigits(value, insignificant)
            }

            var decExp = estimateDecExp(fractBits, binExp)
            val b5 = maxOf(0, -decExp)
            var b2 = b5 + nTinyBits + binExp
            val s5 = maxOf(0, decExp)
            var s2 = s5 + nTinyBits
            val m5 = b5
            var m2 = b2 - nSignificantBits
            fractBits = fractBits ushr tailZeros
            b2 -= nFractBits - 1
            val common2 = minOf(b2, s2)
            b2 -= common2
            s2 -= common2
            m2 -= common2
            if (nFractBits == 1) m2 -= 1
            if (m2 < 0) {
                b2 -= m2
                s2 -= m2
                m2 = 0
            }

            val digits = CharArray(20)
            var n = 0
            var low: Boolean
            var high: Boolean
            var lowDigitDifference: Long
            val bBits = nFractBits + b2 + (if (b5 < N_5_BITS.size) N_5_BITS[b5] else b5 * 3)
            val tenSBits = s2 + 1 + (if (s5 + 1 < N_5_BITS.size) N_5_BITS[s5 + 1] else (s5 + 1) * 3)
            if (bBits < 32 && tenSBits < 32) {
                var b = (fractBits.toInt() * SMALL_5_POW[b5]) shl b2
                val s = SMALL_5_POW[s5] shl s2
                var m = SMALL_5_POW[m5] shl m2
                val tens = s * 10
                var q = b / s
                b = 10 * (b % s)
                m *= 10
                low = b < m
                high = b + m > tens
                if (q == 0 && !high) decExp-- else digits[n++] = '0' + q
                // Java always writes a digit after the point, so E-form needs a second digit; Formatter always does.
                if (!compatible || decExp < -3 || decExp >= 8) {
                    low = false
                    high = false
                }
                while (!low && !high) {
                    q = b / s
                    b = 10 * (b % s)
                    m *= 10
                    if (m > 0) {
                        low = b < m
                        high = b + m > tens
                    } else {
                        low = true
                        high = true
                    }
                    digits[n++] = '0' + q
                }
                lowDigitDifference = ((b shl 1) - tens).toLong()
            } else if (bBits < 64 && tenSBits < 64) {
                var b = (fractBits * LONG_5_POW[b5]) shl b2
                val s = LONG_5_POW[s5] shl s2
                var m = LONG_5_POW[m5] shl m2
                val tens = s * 10L
                var q = (b / s).toInt()
                b = 10L * (b % s)
                m *= 10L
                low = b < m
                high = b + m > tens
                if (q == 0 && !high) decExp-- else digits[n++] = '0' + q
                if (!compatible || decExp < -3 || decExp >= 8) {
                    low = false
                    high = false
                }
                while (!low && !high) {
                    q = (b / s).toInt()
                    b = 10 * (b % s)
                    m *= 10
                    if (m > 0L) {
                        low = b < m
                        high = b + m > tens
                    } else {
                        low = true
                        high = true
                    }
                    digits[n++] = '0' + q
                }
                lowDigitDifference = (b shl 1) - tens
            } else {
                val s = Nat.of(1).mulPow5(s5).mulPow2(s2)
                val b = Nat.of(fractBits).mulPow5(b5).mulPow2(b2)
                var m = Nat.of(1).mulPow5(m5 + 1).mulPow2(m2 + 1)
                val tenS = s.copy().mulSmall(10)
                var q = quotientDigit(b, s)
                low = b < m
                high = b.copy().add(m) >= tenS
                if (q == 0 && !high) decExp-- else digits[n++] = '0' + q
                if (!compatible || decExp < -3 || decExp >= 8) {
                    low = false
                    high = false
                }
                while (!low && !high) {
                    q = quotientDigit(b, s)
                    m = m.mulSmall(10)
                    low = b < m
                    high = b.copy().add(m) >= tenS
                    digits[n++] = '0' + q
                }
                lowDigitDifference = if (high && low) b.copy().mulSmall(2).compareTo(tenS).toLong() else 0L
            }

            var decExponent = decExp + 1
            if (high) {
                val up = !low || lowDigitDifference > 0 || lowDigitDifference == 0L && (digits[n - 1].code and 1) != 0
                if (up) decExponent += roundUp(digits, n)
            }
            return FloatDigits(digits, n, decExponent)
        }

        /** floor(b / s), with b left as 10 × (b mod s). */
        private fun quotientDigit(b: Nat, s: Nat): Int {
            var q = 0
            while (b >= s) {
                b.subtract(s)
                q++
            }
            b.mulSmall(10)
            return q
        }

        /** Adds one to the last digit; returns 1 when that carries out of the first. */
        private fun roundUp(digits: CharArray, n: Int): Int {
            var i = n - 1
            if (digits[i] == '9') {
                while (digits[i] == '9' && i > 0) digits[i--] = '0'
                if (digits[i] == '9') {
                    digits[0] = '1'
                    return 1
                }
            }
            digits[i] = digits[i] + 1
            return 0
        }

        private fun longDigits(value: Long, insignificant: Int): FloatDigits {
            var v = value
            var decExponent = 0
            if (insignificant != 0) {
                val pow10 = LONG_5_POW[insignificant] shl insignificant
                val residue = v % pow10
                v /= pow10
                decExponent += insignificant
                if (residue >= (pow10 shr 1)) v++
            }
            val text = v.toString()
            val trimmed = text.trimEnd('0')
            decExponent += text.length - trimmed.length + trimmed.length
            return FloatDigits(trimmed.toCharArray(), trimmed.length, decExponent)
        }

        private fun insignificantDigits(p2: Int): Int =
            if (p2 > 1 && p2 < INSIGNIFICANT_DIGITS.size) INSIGNIFICANT_DIGITS[p2] else 0

        /** FloatingDecimal's estimate of floor(log10(d)), from the bits and a fitted line, never too low. */
        private fun estimateDecExp(fractBits: Long, binExp: Int): Int {
            val d2 = Double.fromBits(0x3FF0000000000000L or (fractBits and SIGNIF_MASK))
            val d = (d2 - 1.5) * 0.289529654 + 0.176091259 + binExp.toDouble() * 0.301029995663981
            return floor(d).toInt()
        }
    }
}
