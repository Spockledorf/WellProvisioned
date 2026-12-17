package com.spockledorf.wellprovisioned.domain.platform

/**
 * A calendar date with no time or zone. On the JVM (the Android app) this is `java.time.LocalDate`
 * itself, so Android code and Room keep using it unchanged; on JavaScript it is a small date type.
 * `toString()` is ISO 8601 ("2026-12-16") on both.
 */
public expect class LocalDate

/** On the JVM, `java.time.DayOfWeek`. */
public expect enum class DayOfWeek { MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY, SUNDAY }

/** The date [year]-[month]-[day]; throws IllegalArgumentException-like errors for an invalid date. */
public expect fun dateOf(year: Int, month: Int, day: Int): LocalDate

/** An ISO 8601 date, "2026-12-16"; throws for anything else. */
public expect fun parseDate(iso: String): LocalDate

public expect fun LocalDate.plusDays(days: Long): LocalDate

public expect fun LocalDate.plusWeeks(weeks: Long): LocalDate

public expect fun LocalDate.isBefore(other: LocalDate): Boolean

public expect fun LocalDate.isAfter(other: LocalDate): Boolean

/** Days since 1970-01-01, for ordering and arithmetic. */
public expect fun LocalDate.toEpochDay(): Long

public expect fun LocalDate.dayOfWeekOf(): DayOfWeek

/** [day] on or before this date. */
public expect fun LocalDate.previousOrSame(day: DayOfWeek): LocalDate
