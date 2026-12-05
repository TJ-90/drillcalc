package com.drillcalc.core

import kotlin.math.pow
import kotlin.test.Test

/** DoubleText against the java.lang.Double.toString of the JDK the app was proven on (17). */
class DoubleTextMatchesJavaTest {

    @Test
    fun writesWhatJavaWrites() {
        val started = System.nanoTime()
        val text = Tally("DoubleText.of")
        fun check(v: Double) = text.same({ "$v (0x${v.toRawBits().toULong().toString(16)})" }, { java.lang.Double.toString(v) }, { DoubleText.of(v) })

        val edges = buildList {
            addAll(TARGETED_DOUBLES)
            for (e in -1074..1023) {
                val p = 2.0.pow(e)
                addAll(listOf(p, Math.nextUp(p), Math.nextDown(p)))
            }
            for (p in listOf(2.0.pow(53), 2.0.pow(63), 2.0.pow(64), 1e23, 1e17, 1e7, 1e-3)) for (k in -3..3) add(p + k * Math.ulp(p))
            addAll(listOf(0.0, -0.0, Double.MIN_VALUE, Double.MAX_VALUE, 9_007_199_254_740_993.0, 0.001, 0.0009999999999999998, 9_999_999.999999998))
        }
        (edges + edges.map { -it }).forEach(::check)
        forEachChunk { _, r ->
            repeat(RANDOM_DOUBLES / 64) {
                var bits: Double
                do bits = Double.fromBits(r.nextLong()) while (!bits.isFinite())
                check(bits)
                check(r.nextFiniteDouble())
                // Whole numbers past 2^53, where Kotlin/Native's own toString goes wrong.
                check(r.nextLong().toDouble())
            }
        }
        text.assertNone(started)
    }
}
