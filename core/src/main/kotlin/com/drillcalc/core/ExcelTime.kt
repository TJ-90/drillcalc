package com.drillcalc.core

/** A date and a time of day as the phone's clock shows them, in the proleptic Gregorian calendar. */
data class WallTime(val year: Int, val month: Int, val day: Int, val nanoOfDay: Long) {
    internal companion object {
        /** The wall time [seconds] after 1970-01-01 00:00 local time, plus [nanos]. */
        fun ofLocalSeconds(seconds: Long, nanos: Long): WallTime {
            val (y, m, d) = civilFromDays(seconds.floorDiv(SECONDS_PER_DAY))
            return WallTime(y.toInt(), m, d, seconds.mod(SECONDS_PER_DAY) * 1_000_000_000L + nanos)
        }
    }
}

/** The phone's clock, in its own time zone. */
expect fun wallTimeNow(): WallTime

/** Excel's date-time serial: days since 1899-12-30, the time of day as the fraction. */
internal fun WallTime.excelSerial(): Double =
    (daysFromCivil(year.toLong(), month, day) - EXCEL_EPOCH_DAY) + nanoOfDay / 86_400e9

/**
 * Excel date-time serials as the text a date-time box shows and takes, "yyyy-MM-dd HH:mm", to the second the
 * way java.time reads and writes that pattern: years before 1 AD written as years of their era, years past 9999
 * with a '+', a day past the month's end moved back to its last day, and 24:00 as the next midnight.
 */
object ExcelTime {

    /** [serial] as "yyyy-MM-dd HH:mm", rounded to the second; null when no date has that serial. */
    fun serialToText(serial: Double): String? {
        if (serial.isNaN()) return null
        val seconds = roundHalfUp(serial * 86400)
        val day = EXCEL_EPOCH_DAY + seconds.floorDiv(SECONDS_PER_DAY)
        if (day !in MIN_DAY..MAX_DAY) return null
        val (y, m, d) = civilFromDays(day)
        val secondOfDay = seconds.mod(SECONDS_PER_DAY)
        return text(y, m, d, (secondOfDay / 3600).toInt(), (secondOfDay / 60 % 60).toInt())
    }

    /** The serial of "yyyy-MM-dd HH:mm" (surrounding blanks ignored), or null when [text] is not one. */
    fun textToSerial(text: String): Double? {
        val t = text.trim()
        var at = 0

        fun digits(min: Int, max: Int): Long? {
            val start = at
            while (at < t.length && at - start < max && t[at] in '0'..'9') at++
            return if (at - start < min) null else t.substring(start, at).toLong()
        }

        fun literal(c: Char): Boolean = (at < t.length && t[at] == c).also { if (it) at++ }

        // Four digits, or '+' and more than four (leading zeros count): the sign is there exactly when the
        // digits are more than four. A year before 1 AD has no form here.
        val plus = literal('+')
        if (!plus && literal('-')) return null
        val start = at
        while (at < t.length && at - start < 19 && t[at] in '0'..'9') at++
        val width = at - start
        if (width < 4 || plus != (width > 4)) return null
        val year = t.substring(start, at).toLongOrNull() ?: return null
        if (!literal('-')) return null
        val month = digits(2, 2) ?: return null
        if (!literal('-')) return null
        val dayOfMonth = digits(2, 2) ?: return null
        if (!literal(' ')) return null
        val hour = digits(2, 2) ?: return null
        if (!literal(':')) return null
        val minute = digits(2, 2) ?: return null
        if (at != t.length) return null

        if (year !in 1..999_999_999 || month !in 1..12 || dayOfMonth !in 1..31 || minute !in 0..59) return null
        if (hour !in 0..23 && !(hour == 24L && minute == 0L)) return null
        val last = monthLength(year, month.toInt())
        var day = daysFromCivil(year, month.toInt(), minOf(dayOfMonth.toInt(), last))
        if (hour == 24L) day++
        if (day !in MIN_DAY..MAX_DAY) return null
        val minuteOfDay = if (hour == 24L) 0 else hour * 60 + minute
        return ((day - EXCEL_EPOCH_DAY) * SECONDS_PER_DAY + minuteOfDay * 60) / 86400.0
    }

    /** The phone's clock now, as [serialToText] writes it. */
    fun nowText(): String = wallTimeNow().let {
        val minuteOfDay = it.nanoOfDay / 60_000_000_000L
        text(it.year.toLong(), it.month, it.day, (minuteOfDay / 60).toInt(), (minuteOfDay % 60).toInt())
    }

    private fun text(year: Long, month: Int, day: Int, hour: Int, minute: Int): String {
        val yearOfEra = if (year >= 1) year else 1 - year
        val y = if (yearOfEra > 9999) "+$yearOfEra" else yearOfEra.toString().padStart(4, '0')
        return "$y-${two(month)}-${two(day)} ${two(hour)}:${two(minute)}"
    }

    private fun two(n: Int) = n.toString().padStart(2, '0')

    private fun monthLength(year: Long, month: Int): Int = when (month) {
        4, 6, 9, 11 -> 30
        2 -> if (year % 4 == 0L && (year % 100 != 0L || year % 400 == 0L)) 29 else 28
        else -> 31
    }

    /** java.lang.Math.round: the nearest whole number, halves rounded up, saturated at the Long range. */
    private fun roundHalfUp(a: Double): Long {
        val bits = a.toRawBits()
        val shift = 1074 - ((bits and 0x7ff0000000000000L) shr 52)
        if (shift and -64L != 0L) return a.toLong()
        var r = (bits and 0x000fffffffffffffL) or 0x0010000000000000L
        if (bits < 0) r = -r
        return ((r shr shift.toInt()) + 1) shr 1
    }

    private val MIN_DAY = daysFromCivil(-999_999_999, 1, 1)
    private val MAX_DAY = daysFromCivil(999_999_999, 12, 31)
}

private const val SECONDS_PER_DAY = 86_400L

private val EXCEL_EPOCH_DAY = daysFromCivil(1899, 12, 30)

/** Days from 1970-01-01 to [y]-[m]-[d] (H. Hinnant's civil-day algorithm). */
internal fun daysFromCivil(y: Long, m: Int, d: Int): Long {
    val yy = if (m <= 2) y - 1 else y
    val era = yy.floorDiv(400L)
    val yoe = yy - era * 400
    val doy = (153 * ((m + 9) % 12) + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146_097 + doe - 719_468
}

/** The date [z] days after 1970-01-01: year, month, day. */
internal fun civilFromDays(z: Long): Triple<Long, Int, Int> {
    val shifted = z + 719_468
    val era = shifted.floorDiv(146_097L)
    val doe = shifted - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
    val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
    return Triple(yoe + era * 400 + (if (m <= 2) 1 else 0), m, d)
}
