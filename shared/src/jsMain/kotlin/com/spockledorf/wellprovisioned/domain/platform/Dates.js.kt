package com.spockledorf.wellprovisioned.domain.platform

/** A date as a day count from 1970-01-01, like java.time.LocalDate's epoch day. */
public actual class LocalDate internal constructor(internal val epochDay: Long) {
    internal val year: Int
    internal val month: Int
    internal val day: Int

    init {
        // Days to civil date (Howard Hinnant's algorithm, proleptic Gregorian, as java.time).
        val z = epochDay + 719_468
        val era = (if (z >= 0) z else z - 146_096) / 146_097
        val doe = z - era * 146_097
        val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        day = (doy - (153 * mp + 2) / 5 + 1).toInt()
        month = (if (mp < 10) mp + 3 else mp - 9).toInt()
        year = (yoe + era * 400 + if (month <= 2) 1 else 0).toInt()
    }

    override fun equals(other: Any?): Boolean = other is LocalDate && other.epochDay == epochDay

    override fun hashCode(): Int = epochDay.hashCode()

    override fun toString(): String =
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
}

public actual enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY }

private fun isLeap(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

private fun daysIn(year: Int, month: Int): Int = when (month) {
    2 -> if (isLeap(year)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}

public actual fun dateOf(year: Int, month: Int, day: Int): LocalDate {
    require(year in -999_999_999..999_999_999 && month in 1..12 && day in 1..daysIn(year, month)) {
        "Invalid date: $year-$month-$day"
    }
    // Civil date to days (the inverse of LocalDate's init).
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val m = month.toLong()
    val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + day - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return LocalDate(era * 146_097 + doe - 719_468)
}

private val ISO_DATE = Regex("""(\d{4})-(\d{2})-(\d{2})""")

public actual fun parseDate(iso: String): LocalDate {
    val m = requireNotNull(ISO_DATE.matchEntire(iso)) { "Not an ISO date: $iso" }
    return dateOf(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
}

public actual fun LocalDate.plusDays(days: Long): LocalDate = if (days == 0L) this else LocalDate(epochDay + days)

public actual fun LocalDate.plusWeeks(weeks: Long): LocalDate = plusDays(weeks * 7)

public actual fun LocalDate.isBefore(other: LocalDate): Boolean = epochDay < other.epochDay

public actual fun LocalDate.isAfter(other: LocalDate): Boolean = epochDay > other.epochDay

public actual fun LocalDate.toEpochDay(): Long = epochDay

// 1970-01-01 was a Thursday (index 3 from Monday).
public actual fun LocalDate.dayOfWeekOf(): DayOfWeek = DayOfWeek.entries[(epochDay + 3).mod(7)]

public actual fun LocalDate.previousOrSame(day: DayOfWeek): LocalDate =
    plusDays(-((dayOfWeekOf().ordinal - day.ordinal).mod(7)).toLong())
