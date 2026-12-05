package com.drillcalc.core.golden

import com.drillcalc.core.resourceText
import kotlin.test.Test
import kotlin.test.fail

/**
 * The iPhone gives exactly what the JVM gave on the same commit: every case :core:writeGolden wrote beside this test
 * binary is answered again here and compared. A missing or empty golden file fails; it is never skipped.
 */
class GoldenReplayTest {

    @Test
    fun everyAnswerMatchesTheJvm() {
        val replays = Golden.replay { name -> resourceText("${Golden.DIR}/$name") }
        for (r in replays) {
            println(r.summary)
            r.byKey?.let { println("  $it") }
            if (r.bitsExamples.isNotEmpty()) println(r.bitsExamples.joinToString("\n") { "  $it" })
        }
        // Every difference, one line each, for working out causes from the CI log.
        replays.forEach { r -> r.diffs.forEach { println("GOLDEN-DIFF\t$it") } }
        val failed = replays.filter { !it.passed }
        if (failed.isNotEmpty()) {
            fail(
                "The iPhone differs from the JVM in ${failed.joinToString { it.group.name }}:\n" +
                    failed.joinToString("\n\n") { r -> r.summary + "\n" + r.examples.joinToString("\n") },
            )
        }
    }
}
