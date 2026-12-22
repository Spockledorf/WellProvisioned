package com.spockledorf.wellprovisioned.domain.plan

import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.platform.DayOfWeek
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import com.spockledorf.wellprovisioned.domain.platform.isAfter
import com.spockledorf.wellprovisioned.domain.platform.isBefore
import com.spockledorf.wellprovisioned.domain.platform.plusDays
import com.spockledorf.wellprovisioned.domain.platform.plusWeeks
import com.spockledorf.wellprovisioned.domain.platform.previousOrSame
import com.spockledorf.wellprovisioned.domain.platform.toEpochDay

/** Where the plan's week begins. */
public sealed interface WeekStart {
    /** A rolling week: today and the next six days (the spreadsheet's `=TODAY()`). */
    public data object Today : WeekStart

    /** A calendar week starting on [day]. */
    public data class On(val day: DayOfWeek) : WeekStart

    /** The week that contains [today]. */
    public fun weekContaining(today: LocalDate): DateRange {
        val start = when (this) {
            Today -> today
            is On -> today.previousOrSame(day)
        }
        return DateRange(start, start.plusDays(DAYS_IN_WEEK - 1))
    }

    public companion object {
        public const val DAYS_IN_WEEK: Long = 7
    }
}

/** Dates from [start] to [end], inclusive. */
public data class DateRange(val start: LocalDate, val end: LocalDate) {
    init {
        require(!end.isBefore(start)) { "end $end is before start $start" }
    }

    val days: List<LocalDate>
        get() = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toList()

    public operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(end)

    public fun shiftedWeeks(weeks: Long): DateRange =
        DateRange(start.plusWeeks(weeks), end.plusWeeks(weeks))
}

/** One slot on one day, empty or filled. */
/** One meal of one day: its items in order (M12: any number). */
public data class PlanCell(val slot: MealSlot, val entries: List<MealPlanEntry>) {
    /** The first item, for screens that still show one per meal; goes when both apps show every item (M12). */
    val entry: MealPlanEntry? get() = entries.firstOrNull()
}

/** The order of a meal's items: by position, then by when they were added, then by id, so every device agrees. */
public val MEAL_ORDER: Comparator<MealPlanEntry> =
    compareBy<MealPlanEntry> { it.position }.thenBy { it.createdAt }.thenBy { it.id }

public data class PlanDay(val date: LocalDate, val cells: List<PlanCell>)

/**
 * The week as a grid. Each day shows the [visibleSlots] in meal order, plus any hidden slot that
 * has an entry that day, so hiding a meal never hides something already planned.
 */
public fun buildWeek(range: DateRange, entries: List<MealPlanEntry>, visibleSlots: Set<MealSlot>): List<PlanDay> {
    val bySlot = entries.filter { it.date in range }.groupBy { it.date to it.slot }
    return range.days.map { date ->
        PlanDay(
            date = date,
            cells = MealSlot.entries
                .filter { it in visibleSlots || (date to it) in bySlot }
                .map { slot -> PlanCell(slot, bySlot[date to slot].orEmpty().sortedWith(MEAL_ORDER)) },
        )
    }
}

/**
 * Copies [source] entries [byDays] later, as new entries, whole meals with their order. Slots in
 * [occupied] are skipped, never added to. Leftovers keep pointing at their meal when that meal is copied too.
 */
public fun copyEntries(
    source: List<MealPlanEntry>,
    byDays: Long,
    occupied: Set<Pair<LocalDate, MealSlot>>,
    newId: () -> String = ::newId,
): List<MealPlanEntry> {
    val copied = source.filter { (it.date.plusDays(byDays) to it.slot) !in occupied }
    val newIds = copied.associate { it.id to newId() }
    return copied.map { entry ->
        entry.copy(
            id = newIds.getValue(entry.id),
            date = entry.date.plusDays(byDays),
            leftoversFromEntryId = entry.leftoversFromEntryId?.let(newIds::get),
            createdAt = 0L,
            updatedAt = 0L,
        )
    }
}

/** Recipe meals before ([date], [slot]) that leftovers could come from, most recent first. */
public fun leftoverSources(entries: List<MealPlanEntry>, date: LocalDate, slot: MealSlot): List<MealPlanEntry> =
    entries
        .filter { it.type == MealEntryType.RECIPE }
        .filter { it.date.isBefore(date) || (it.date == date && it.slot.ordinal < slot.ordinal) }
        .sortedWith(compareByDescending<MealPlanEntry> { it.date.toEpochDay() }.thenByDescending { it.slot.ordinal })
