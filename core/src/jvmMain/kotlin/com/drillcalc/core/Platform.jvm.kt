package com.drillcalc.core

import java.time.LocalDateTime

internal actual fun resourceText(path: String): String? =
    Lock::class.java.getResourceAsStream("/$path")?.bufferedReader()?.use { it.readText() }

internal actual open class ControlFlowException actual constructor() : RuntimeException(null, null, false, false)

internal actual class Lock actual constructor() {
    actual fun <T> withLock(block: () -> T): T = synchronized(this) { block() }
}

actual fun wallTimeNow(): WallTime {
    val t = LocalDateTime.now()
    return WallTime(t.year, t.monthValue, t.dayOfMonth, t.toLocalTime().toNanoOfDay())
}

actual fun epochMillis(): Long = System.currentTimeMillis()
