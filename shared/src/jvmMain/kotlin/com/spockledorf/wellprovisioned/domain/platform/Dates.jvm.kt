@file:Suppress("EXTENSION_SHADOWED_BY_MEMBER")

package com.spockledorf.wellprovisioned.domain.platform

import java.time.temporal.TemporalAdjusters

// On the JVM these are java.time's own types and calls, so Android behaves exactly as before.

public actual typealias LocalDate = java.time.LocalDate

public actual typealias DayOfWeek = java.time.DayOfWeek

public actual fun dateOf(year: Int, month: Int, day: Int): LocalDate = java.time.LocalDate.of(year, month, day)

public actual fun parseDate(iso: String): LocalDate = java.time.LocalDate.parse(iso)

public actual fun LocalDate.plusDays(days: Long): LocalDate = plusDays(days)

public actual fun LocalDate.plusWeeks(weeks: Long): LocalDate = plusWeeks(weeks)

public actual fun LocalDate.isBefore(other: LocalDate): Boolean = isBefore(other)

public actual fun LocalDate.isAfter(other: LocalDate): Boolean = isAfter(other)

public actual fun LocalDate.toEpochDay(): Long = toEpochDay()

public actual fun LocalDate.dayOfWeekOf(): DayOfWeek = getDayOfWeek()

public actual fun LocalDate.previousOrSame(day: DayOfWeek): LocalDate = with(TemporalAdjusters.previousOrSame(day))
