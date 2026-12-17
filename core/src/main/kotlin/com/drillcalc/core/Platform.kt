package com.drillcalc.core

/**
 * A bundled file as UTF-8 text, or null when there is none. [path] is relative to the resource root,
 * "com/drillcalc/core/workbook/index.json": the class path on the JVM, the app bundle on iPhone.
 */
internal expect fun resourceText(path: String): String?

/** An exception thrown to unwind, never to report: on the JVM it skips the stack trace, which costs more than the throw. */
internal expect open class ControlFlowException() : RuntimeException

/** Mutual exclusion that one thread may take again while holding it, as `synchronized` on the JVM. */
internal expect class Lock() {
    fun <T> withLock(block: () -> T): T
}

/** Elapsed ages must not jump when the device changes time zones. */
expect fun epochMillis(): Long
