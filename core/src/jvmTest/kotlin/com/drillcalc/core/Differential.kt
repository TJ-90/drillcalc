package com.drillcalc.core

import java.math.BigDecimal
import java.util.SplittableRandom
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong
import java.util.stream.IntStream
import kotlin.math.pow
import kotlin.test.assertEquals

/** Seed for every differential test: a failure is the same failure on the next run. */
internal const val SEED = 20261205L

/** How many random doubles each differential test draws. */
internal const val RANDOM_DOUBLES = 2_000_000

/**
 * Counts cases and the ones where the common code and the Java it replaced disagree, keeping the first few
 * of those as examples. Safe to use from the threads [forEachChunk] runs.
 */
internal class Tally(private val name: String) {
    private val cases = AtomicLong()
    private val mismatches = AtomicLong()
    private val valued = AtomicLong()
    private val examples = ConcurrentLinkedQueue<String>()

    fun <T> same(what: () -> String, expected: () -> T, actual: () -> T) {
        cases.incrementAndGet()
        val e = outcome(expected)
        val a = outcome(actual)
        if (e != null && !(e is String && e.startsWith("threw"))) valued.incrementAndGet()
        if (e != a) {
            mismatches.incrementAndGet()
            if (examples.size < 20) examples += "${what()}: Java $e, common $a"
        }
    }

    /** Fails with the examples unless nothing disagreed; prints the count either way. */
    fun assertNone(started: Long) {
        val seconds = (System.nanoTime() - started) / 1e9
        println("DIFFERENTIAL $name: ${cases.get()} cases (${valued.get()} with a value), ${mismatches.get()} mismatches, ${"%.1f".format(seconds)} s")
        assertEquals(0L, mismatches.get(), "$name disagrees with Java:\n" + examples.joinToString("\n"))
    }

    /** A value, or the kind of exception thrown; doubles compared by their bits, so -0.0 is not 0.0. */
    private fun outcome(f: () -> Any?): Any? = try {
        when (val v = f()) {
            is Double -> "double ${v.toRawBits()} ($v)"
            else -> v
        }
    } catch (e: Exception) {
        "threw ${e::class.simpleName}"
    }
}

/** Runs [body] on [chunks] fixed-seed random streams across the machine's cores. */
internal fun forEachChunk(chunks: Int = 64, body: (chunk: Int, random: SplittableRandom) -> Unit) {
    IntStream.range(0, chunks).parallel().forEach { body(it, SplittableRandom(SEED + it)) }
}

/**
 * A random finite double: half drawn from every bit pattern (every exponent, subnormals included, both signs),
 * a quarter decimal-looking (n / 10^k, where halves at a rounding position live), a quarter of moderate size.
 */
internal fun SplittableRandom.nextFiniteDouble(): Double = when (nextInt(4)) {
    0, 1 -> {
        var d: Double
        do d = Double.fromBits(nextLong()) while (!d.isFinite())
        d
    }
    2 -> nextLong(-10_000_000_000_000L, 10_000_000_000_000L) / 10.0.pow(nextInt(0, 13))
    else -> (nextDouble() - 0.5) * 10.0.pow(nextInt(-20, 21))
}

/** Doubles where rounding and printing go wrong first: ties, decimal boundaries, the ends of the range. */
internal val TARGETED_DOUBLES: List<Double> = buildList {
    addAll(
        listOf(
            0.0, 1.005, 2.675, 0.1 + 0.2, 0.3, 1.0 / 3, 2.0 / 3, 0.5, 1.5, 2.5, 0.125, 0.375, 1.0, 10.0, 100.0,
            Double.MAX_VALUE, Double.MIN_VALUE, 2 * Double.MIN_VALUE, 3 * Double.MIN_VALUE, java.lang.Double.MIN_NORMAL,
            Math.nextDown(java.lang.Double.MIN_NORMAL), 1e-320, 4.9e-324, 999999999999999.9, 99999999999999.95,
            0.49999999999999994, 4503599627370496.5, 4503599627370497.0, 2.82879384806159E17, 1.387364135037754E18,
            1.45800632428665E17, 1.0E23, 2.0E23, 9.007199254740991E15, 6.892e3, 8.681, 12.25, 0.15, 0.25, 0.35,
            1234.5, 1e15, 1e16, 1e17, 1e21, 1e22, 2.0.pow(63), 2.0.pow(64), 2.0.pow(53), 2.0.pow(-1074), 2.0.pow(-1022),
        ),
    )
    for (k in -3..3) add(2.0.pow(53) + k)
    for (e in -324..308) {
        val p = "1e$e".toDouble()
        add(p)
        add(Math.nextUp(p))
        add(Math.nextDown(p))
    }
    // n5 × 10^-(p+1): a half at decimal place p, for every place ROUND and the formats use.
    for (p in -7..17) for (m in listOf(0L, 1, 2, 4, 9, 12, 99, 123, 999, 4999, 12344, 99999, 314159, 999999999)) {
        add(BigDecimal.valueOf(m * 10 + 5, p + 1).toDouble())
    }
    addAll(map { -it })
}
