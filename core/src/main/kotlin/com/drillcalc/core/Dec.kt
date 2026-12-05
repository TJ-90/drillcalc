package com.drillcalc.core

import kotlin.math.ceil

/** What [Dec.round] and [Dec.setScale] do with the digits they drop, as java.math.RoundingMode of the same name. */
internal enum class Rounding { UP, HALF_UP, FLOOR }

/**
 * An exact decimal, [digits] × 10^-[scale] with a sign: the part of java.math.BigDecimal the engine uses, in
 * common Kotlin, so a phone of either kind rounds and writes numbers through the same code. Every operation
 * gives the digits and scale BigDecimal's gives; jvmTest holds the two side by side.
 */
internal class Dec private constructor(val negative: Boolean, val digits: String, val scale: Int) {

    val isZero: Boolean get() = digits == "0"

    /** BigDecimal.round(MathContext([precision], [mode])): at most [precision] digits; 0 leaves the number as is. */
    fun round(precision: Int, mode: Rounding): Dec {
        require(precision >= 0) { "Digits < 0" }
        var d = this
        while (precision > 0 && d.digits.length > precision) d = d.drop(d.digits.length - precision, mode)
        return d
    }

    fun setScale(newScale: Int, mode: Rounding): Dec = when {
        newScale == scale -> this
        isZero -> Dec(false, "0", newScale)
        newScale > scale -> Dec(negative, digits + "0".repeat(checkScale(newScale.toLong() - scale)), newScale)
        else -> drop(checkScale(scale.toLong() - newScale), mode)
    }

    fun stripTrailingZeros(): Dec {
        if (isZero) return ZERO
        val zeros = digits.length - digits.trimEnd('0').length
        return if (zeros == 0) this else Dec(negative, digits.dropLast(zeros), checkScale(scale.toLong() - zeros))
    }

    fun movePointRight(n: Int): Dec {
        if (n == 0) return this
        val moved = Dec(negative, digits, checkScale(scale.toLong() - n))
        return if (moved.scale < 0) moved.setScale(0, Rounding.UP) else moved
    }

    fun toPlainString(): String {
        val sign = if (negative) "-" else ""
        return when {
            scale == 0 -> sign + digits
            scale < 0 -> if (isZero) "0" else sign + digits + "0".repeat(-scale)
            digits.length > scale -> sign + digits.substring(0, digits.length - scale) + "." + digits.substring(digits.length - scale)
            else -> sign + "0." + "0".repeat(scale - digits.length) + digits
        }
    }

    /** BigDecimal.toBigInteger().toString(): the whole part, cut toward zero. */
    fun integerText(): String {
        val whole = wholeDigits()
        return if (negative && whole != "0") "-$whole" else whole
    }

    /** BigDecimal.intValue(): the whole part, cut toward zero, kept to its low 32 bits. */
    fun intValue(): Int {
        var low = 0L
        for (c in wholeDigits()) low = (low * 10 + (c - '0')) and 0xFFFFFFFFL
        return (if (negative) -low else low).toInt()
    }

    operator fun unaryMinus(): Dec = of(!negative, digits, scale)

    operator fun plus(other: Dec): Dec {
        val s = maxOf(scale, other.scale)
        val a = magnitudeAt(s)
        val b = other.magnitudeAt(s)
        if (negative == other.negative) return of(negative, Digits.add(a, b), s)
        val c = Digits.compare(a, b)
        return when {
            c == 0 -> Dec(false, "0", s)
            c > 0 -> of(negative, Digits.subtract(a, b), s)
            else -> of(other.negative, Digits.subtract(b, a), s)
        }
    }

    operator fun minus(other: Dec): Dec = this + -other

    /** BigDecimal.multiply(BigDecimal(n)). */
    operator fun times(n: Int): Dec =
        of(negative != (n < 0), Digits.times(digits, kotlin.math.abs(n.toLong())), scale)

    /** BigDecimal.divide([divisor], [newScale], [mode]). */
    fun divide(divisor: Dec, newScale: Int, mode: Rounding): Dec {
        if (divisor.isZero) throw ArithmeticException("Division by zero")
        if (isZero) return Dec(false, "0", newScale)
        val e = newScale.toLong() + divisor.scale - scale
        val num = if (e >= 0) digits + "0".repeat(e.toInt()) else digits
        val den = if (e < 0) divisor.digits + "0".repeat((-e).toInt()) else divisor.digits
        val (q, r) = Digits.divRem(num, den)
        val negativeResult = negative != divisor.negative
        val up = when (mode) {
            Rounding.UP -> r != "0"
            Rounding.FLOOR -> negativeResult && r != "0"
            Rounding.HALF_UP -> Digits.compare(Digits.times(r, 2), den) >= 0
        }
        return of(negativeResult, if (up) Digits.add(q, "1") else q, newScale)
    }

    /** BigDecimal.doubleValue(): the nearest double, ties to even. */
    fun toDouble(): Double {
        if (isZero) return 0.0
        val sign = if (negative) -1.0 else 1.0
        val d = stripTrailingZeros()
        // The value lies in [10^e10, 10^(e10 + 1)).
        val e10 = d.digits.length.toLong() - 1 - d.scale
        if (e10 > 309) return sign * Double.POSITIVE_INFINITY
        if (e10 < -325) return sign * 0.0
        // q = floor(value × 2^k), with k chosen so that q has 58 to 62 bits: enough for 53 and a rounding bit.
        val k = 62 - ceil((e10 + 1) * LOG2_10).toInt()
        val n = Nat.ofDigits(if (d.scale < 0) d.digits + "0".repeat(-d.scale) else d.digits)
        if (k > 0) n.mulPow2(k)
        var inexact = d.scale > 0 && n.divPow10(d.scale)
        if (k < 0) inexact = n.divPow2(-k) || inexact
        val q = n.toLong()
        val bits = 64 - q.countLeadingZeroBits()
        val shift = maxOf(bits - 53, k - 1074)
        if (shift > bits) return sign * 0.0
        var mantissa = q ushr shift
        val rest = q and ((1L shl shift) - 1)
        val half = 1L shl (shift - 1)
        if (rest > half || rest == half && (inexact || mantissa and 1L == 1L)) mantissa++
        val raw = if (shift > bits - 53) {
            mantissa                                                  // subnormal; a carry makes it the least normal
        } else {
            var exponent = bits - 1 - k
            if (mantissa == 1L shl 53) {
                mantissa = mantissa ushr 1
                exponent++
            }
            if (exponent > 1023) return sign * Double.POSITIVE_INFINITY
            ((exponent + 1023).toLong() shl 52) or (mantissa and FRACTION_BITS)
        }
        return sign * Double.fromBits(raw)
    }

    /** The unscaled digits this number has at scale [s] >= [scale]. */
    private fun magnitudeAt(s: Int): String = if (isZero) "0" else digits + "0".repeat(s - scale)

    private fun wholeDigits(): String = when {
        scale <= 0 -> if (isZero) "0" else digits + "0".repeat(-scale)
        digits.length > scale -> digits.substring(0, digits.length - scale)
        else -> "0"
    }

    /** Drops the last [n] digits, rounding by [mode]. */
    private fun drop(n: Int, mode: Rounding): Dec {
        val keep = digits.length - n
        val kept = if (keep > 0) digits.substring(0, keep) else "0"
        val nonZeroDropped = (if (keep > 0) digits.substring(keep) else digits).any { it != '0' }
        val up = when (mode) {
            Rounding.UP -> nonZeroDropped
            Rounding.FLOOR -> negative && nonZeroDropped
            Rounding.HALF_UP -> keep >= 0 && digits[keep] >= '5'
        }
        return of(negative, if (up) Digits.add(kept, "1") else kept, checkScale(scale.toLong() - n))
    }

    override fun toString(): String = "${if (negative) "-" else ""}$digits×10^${-scale}"

    companion object {
        val ZERO = Dec(false, "0", 0)
        val ONE = Dec(false, "1", 0)

        private const val FRACTION_BITS = (1L shl 52) - 1
        private const val LOG2_10 = 3.321928094887362

        /** The number [magnitude] × 10^-[scale], negated when [negative]; leading zeros are dropped. */
        fun of(negative: Boolean, magnitude: String, scale: Int): Dec {
            val m = magnitude.trimStart('0').ifEmpty { "0" }
            return Dec(negative && m != "0", m, scale)
        }

        /** BigDecimal's own check: a scale outside the Int range is an overflow, not a silent wrap. */
        private fun checkScale(s: Long): Int {
            if (s > Int.MAX_VALUE || s < Int.MIN_VALUE) throw ArithmeticException(if (s > 0) "Underflow" else "Overflow")
            return s.toInt()
        }

        /** A whole number written in ASCII digits ("007" is 7). */
        fun ofDigits(text: String): Dec {
            require(text.isNotEmpty() && text.all { it in '0'..'9' }) { "not digits: $text" }
            return of(false, text, 0)
        }

        /** BigDecimal(d): the exact value of [d]. */
        fun exact(d: Double): Dec {
            if (d.isNaN() || d.isInfinite()) throw NumberFormatException("Infinite or NaN")
            val bits = d.toRawBits()
            var exponent = ((bits shr 52) and 0x7FF).toInt()
            var significand = if (exponent == 0) (bits and FRACTION_BITS) shl 1 else (bits and FRACTION_BITS) or (1L shl 52)
            if (significand == 0L) return ZERO
            exponent -= 1075
            val zeros = significand.countTrailingZeroBits()
            significand = significand shr zeros
            exponent += zeros
            val negative = bits < 0
            return when {
                exponent < 0 -> of(negative, Nat.of(significand).mulPow5(-exponent).toDigits(), -exponent)
                exponent > 0 -> of(negative, Nat.of(significand).mulPow2(exponent).toDigits(), 0)
                else -> of(negative, significand.toString(), 0)
            }
        }
    }
}

/** Arithmetic on whole numbers written as decimal digit strings without leading zeros. */
private object Digits {
    fun compare(a: String, b: String): Int = if (a.length != b.length) a.length.compareTo(b.length) else a.compareTo(b)

    fun add(a: String, b: String): String {
        val sb = StringBuilder(maxOf(a.length, b.length) + 1)
        var i = a.length - 1
        var j = b.length - 1
        var carry = 0
        while (i >= 0 || j >= 0 || carry > 0) {
            val s = (if (i >= 0) a[i--] - '0' else 0) + (if (j >= 0) b[j--] - '0' else 0) + carry
            sb.append('0' + s % 10)
            carry = s / 10
        }
        return strip(sb.reverse())
    }

    /** a - b, for a >= b. */
    fun subtract(a: String, b: String): String {
        val sb = StringBuilder(a.length)
        var i = a.length - 1
        var j = b.length - 1
        var borrow = 0
        while (i >= 0) {
            var s = (a[i--] - '0') - (if (j >= 0) b[j--] - '0' else 0) - borrow
            borrow = if (s < 0) 1 else 0
            if (s < 0) s += 10
            sb.append('0' + s)
        }
        return strip(sb.reverse())
    }

    fun times(a: String, k: Long): String {
        if (k == 0L) return "0"
        val sb = StringBuilder(a.length + 20)
        var carry = 0L
        for (i in a.indices.reversed()) {
            val p = (a[i] - '0') * k + carry
            sb.append('0' + (p % 10).toInt())
            carry = p / 10
        }
        while (carry > 0) {
            sb.append('0' + (carry % 10).toInt())
            carry /= 10
        }
        return strip(sb.reverse())
    }

    /** Quotient and remainder of a / b, b > 0, by long division. */
    fun divRem(a: String, b: String): Pair<String, String> {
        if (compare(a, b) < 0) return "0" to a
        val q = StringBuilder(a.length)
        var r = "0"
        for (c in a) {
            r = strip(StringBuilder(r).append(c))
            var digit = 0
            while (compare(r, b) >= 0) {
                r = subtract(r, b)
                digit++
            }
            q.append('0' + digit)
        }
        return strip(q) to r
    }

    private fun strip(sb: CharSequence): String {
        var i = 0
        while (i < sb.length - 1 && sb[i] == '0') i++
        return sb.substring(i)
    }
}

/**
 * A natural number in base 10^9, least significant limb first, changed in place: the exact binary-to-decimal
 * arithmetic behind [Dec.exact], [Dec.toDouble] and [NumberFormat].
 */
internal class Nat private constructor(private var limbs: IntArray, private var size: Int) {

    val isZero: Boolean get() = size == 0

    fun copy(): Nat = Nat(limbs.copyOf(size + 2), size)

    fun mulSmall(k: Int): Nat {
        var carry = 0L
        for (i in 0 until size) {
            val p = limbs[i].toLong() * k + carry
            limbs[i] = (p % BASE).toInt()
            carry = p / BASE
        }
        while (carry > 0) {
            ensure(size + 1)
            limbs[size++] = (carry % BASE).toInt()
            carry /= BASE
        }
        if (k == 0) size = 0
        return this
    }

    fun mulPow5(n: Int): Nat {
        var left = n
        while (left >= 13) {
            mulSmall(1_220_703_125)
            left -= 13
        }
        return if (left > 0) mulSmall(POW5[left]) else this
    }

    fun mulPow2(n: Int): Nat {
        var left = n
        while (left >= 30) {
            mulSmall(1 shl 30)
            left -= 30
        }
        return if (left > 0) mulSmall(1 shl left) else this
    }

    /** Divides by [k] in place; returns the remainder. */
    fun divSmall(k: Int): Int {
        var rem = 0L
        for (i in size - 1 downTo 0) {
            val cur = rem * BASE + limbs[i]
            limbs[i] = (cur / k).toInt()
            rem = cur % k
        }
        trim()
        return rem.toInt()
    }

    /** Divides by 10^[n], dropping the remainder; true when it was not zero. */
    fun divPow10(n: Int): Boolean {
        val whole = n / 9
        var inexact = false
        if (whole >= size) {
            inexact = !isZero
            size = 0
            return inexact
        }
        for (i in 0 until whole) if (limbs[i] != 0) inexact = true
        limbs.copyInto(limbs, 0, whole, size)
        size -= whole
        val part = n % 9
        if (part > 0 && divSmall(POW10[part]) != 0) inexact = true
        return inexact
    }

    /** Divides by 2^[n], dropping the remainder; true when it was not zero. */
    fun divPow2(n: Int): Boolean {
        var left = n
        var inexact = false
        while (left >= 30) {
            if (divSmall(1 shl 30) != 0) inexact = true
            left -= 30
        }
        if (left > 0 && divSmall(1 shl left) != 0) inexact = true
        return inexact
    }

    fun add(other: Nat): Nat {
        ensure(maxOf(size, other.size) + 1)
        var carry = 0
        var i = 0
        while (i < other.size || carry != 0 && i < size) {
            val s = (if (i < size) limbs[i] else 0) + (if (i < other.size) other.limbs[i] else 0) + carry
            limbs[i] = if (s >= BASE) s - BASE else s
            carry = if (s >= BASE) 1 else 0
            i++
        }
        if (i > size) size = i
        if (carry != 0) limbs[size++] = carry
        return this
    }

    /** this - [other], for this >= other. */
    fun subtract(other: Nat): Nat {
        var borrow = 0
        var i = 0
        while (i < other.size || borrow != 0) {
            var s = limbs[i] - (if (i < other.size) other.limbs[i] else 0) - borrow
            borrow = if (s < 0) 1 else 0
            if (s < 0) s += BASE
            limbs[i] = s
            i++
        }
        trim()
        return this
    }

    operator fun compareTo(other: Nat): Int {
        if (size != other.size) return size.compareTo(other.size)
        for (i in size - 1 downTo 0) if (limbs[i] != other.limbs[i]) return limbs[i].compareTo(other.limbs[i])
        return 0
    }

    fun toDigits(): String {
        if (size == 0) return "0"
        val sb = StringBuilder(size * 9)
        sb.append(limbs[size - 1])
        for (i in size - 2 downTo 0) sb.append(limbs[i].toString().padStart(9, '0'))
        return sb.toString()
    }

    /** The value, which must be below 2^63. */
    fun toLong(): Long {
        var v = 0L
        for (i in size - 1 downTo 0) v = v * BASE + limbs[i]
        return v
    }

    private fun ensure(capacity: Int) {
        if (limbs.size < capacity) limbs = limbs.copyOf(maxOf(capacity, limbs.size * 2))
    }

    private fun trim() {
        while (size > 0 && limbs[size - 1] == 0) size--
    }

    companion object {
        private const val BASE = 1_000_000_000
        private val POW5 = IntArray(13).also { p -> p[0] = 1; for (i in 1 until 13) p[i] = p[i - 1] * 5 }
        private val POW10 = IntArray(9).also { p -> p[0] = 1; for (i in 1 until 9) p[i] = p[i - 1] * 10 }

        fun of(v: Long): Nat {
            require(v >= 0)
            val limbs = IntArray(4)
            var size = 0
            var x = v
            while (x > 0) {
                limbs[size++] = (x % BASE).toInt()
                x /= BASE
            }
            return Nat(limbs, size)
        }

        fun ofDigits(text: String): Nat {
            val n = (text.length + 8) / 9
            val limbs = IntArray(n + 2)
            var end = text.length
            for (i in 0 until n) {
                limbs[i] = text.substring(maxOf(0, end - 9), end).toInt()
                end -= 9
            }
            return Nat(limbs, n).also { it.trim() }
        }
    }
}
