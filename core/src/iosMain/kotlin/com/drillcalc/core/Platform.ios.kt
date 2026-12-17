package com.drillcalc.core

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSDate
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSString
import platform.Foundation.NSTimeZone
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.localTimeZone
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import kotlin.math.floor

@OptIn(ExperimentalForeignApi::class)
internal actual fun resourceText(path: String): String? {
    val root = NSBundle.mainBundle.resourcePath ?: return null
    return NSString.stringWithContentsOfFile("$root/$path", NSUTF8StringEncoding, null)
}

internal actual open class ControlFlowException actual constructor() : RuntimeException()

internal actual class Lock actual constructor() {
    private val lock = NSRecursiveLock()

    actual fun <T> withLock(block: () -> T): T {
        lock.lock()
        try {
            return block()
        } finally {
            lock.unlock()
        }
    }
}

actual fun wallTimeNow(): WallTime {
    val now = NSDate()
    val local = now.timeIntervalSince1970 + NSTimeZone.localTimeZone.secondsFromGMTForDate(now)
    val seconds = floor(local)
    val nanos = ((local - seconds) * 1e9).toLong().coerceIn(0, 999_999_999)
    return WallTime.ofLocalSeconds(seconds.toLong(), nanos)
}

actual fun epochMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
