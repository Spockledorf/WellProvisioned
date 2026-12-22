package com.spockledorf.wellprovisioned.domain.plan

import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.platform.DayOfWeek
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import com.spockledorf.wellprovisioned.domain.platform.dateOf
import com.spockledorf.wellprovisioned.domain.platform.plusDays
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlanWeekTest {

    // Tuesday 15 December 2026.
    private val today = dateOf(2026, 12, 15)

    private fun entry(
        date: LocalDate,
        slot: MealSlot,
        type: MealEntryType = MealEntryType.RECIPE,
        recipeId: String? = "r",
        text: String? = null,
        id: String = "$date-$slot",
        leftoversFrom: String? = null,
        position: Int = 0,
        createdAt: Long = 0L,
    ) = MealPlanEntry(date, slot, type, recipeId = recipeId, text = text, id = id, leftoversFromEntryId = leftoversFrom, createdAt = createdAt, position = position)

    @Test
    fun rollingWeekStartsToday() {
        val week = WeekStart.Today.weekContaining(today)
        assertEquals(DateRange(today, today.plusDays(6)), week)
        assertEquals(7, week.days.size)
    }

    @Test
    fun fixedWeekStartsOnThatDayOnOrBeforeToday() {
        assertEquals(dateOf(2026, 12, 14), WeekStart.On(DayOfWeek.MONDAY).weekContaining(today).start)
        assertEquals(dateOf(2026, 12, 15), WeekStart.On(DayOfWeek.TUESDAY).weekContaining(today).start)
        assertEquals(dateOf(2026, 12, 13), WeekStart.On(DayOfWeek.SUNDAY).weekContaining(today).start)
        assertEquals(dateOf(2026, 12, 9), WeekStart.On(DayOfWeek.WEDNESDAY).weekContaining(today).start)
    }

    @Test
    fun weeksShiftBySevenDays() {
        val week = WeekStart.Today.weekContaining(today)
        assertEquals(DateRange(today.plusDays(7), today.plusDays(13)), week.shiftedWeeks(1))
        assertEquals(DateRange(today.plusDays(-(7).toLong()), today.plusDays(-(1).toLong())), week.shiftedWeeks(-1))
        assertTrue(today in week)
        assertTrue(today.plusDays(7) !in week)
    }

    @Test
    fun weekGridShowsVisibleSlotsInMealOrder() {
        val week = WeekStart.Today.weekContaining(today)
        val dinner = entry(today, MealSlot.DINNER)
        val days = buildWeek(week, listOf(dinner), setOf(MealSlot.DINNER, MealSlot.BREAKFAST, MealSlot.LUNCH))
        assertEquals(week.days, days.map { it.date })
        assertEquals(listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER), days[0].cells.map { it.slot })
        assertEquals(listOf(dinner), days[0].cells[2].entries)
        assertEquals(emptyList(), days[1].cells[2].entries)
    }

    @Test
    fun hiddenSlotStillShowsOnADayThatHasAnEntryInIt() {
        val week = WeekStart.Today.weekContaining(today)
        val breakfast = entry(today.plusDays(2), MealSlot.BREAKFAST, MealEntryType.NOTE, recipeId = null, text = "Eggs")
        val days = buildWeek(week, listOf(breakfast), setOf(MealSlot.LUNCH, MealSlot.DINNER))
        assertEquals(listOf(MealSlot.LUNCH, MealSlot.DINNER), days[0].cells.map { it.slot })
        assertEquals(listOf(MealSlot.BREAKFAST, MealSlot.LUNCH, MealSlot.DINNER), days[2].cells.map { it.slot })
    }

    @Test
    fun entriesOutsideTheRangeAreIgnored() {
        val week = WeekStart.Today.weekContaining(today)
        val days = buildWeek(week, listOf(entry(today.plusDays(-(1).toLong()), MealSlot.DINNER)), setOf(MealSlot.DINNER))
        assertTrue(days.all { day -> day.cells.all { it.entries.isEmpty() } })
    }

    @Test
    fun aMealListsAllItsItemsByPositionThenByWhenTheyWereAdded() {
        val week = WeekStart.Today.weekContaining(today)
        val chili = entry(today, MealSlot.DINNER, id = "chili", position = 0)
        val salad = entry(today, MealSlot.DINNER, MealEntryType.NOTE, recipeId = null, text = "Salad", id = "salad", position = 2)
        // Two devices both added a second item while apart: the earlier one comes first.
        val cornbread = entry(today, MealSlot.DINNER, id = "cornbread", position = 1, createdAt = 100)
        val pie = entry(today, MealSlot.DINNER, id = "pie", position = 1, createdAt = 200)
        val days = buildWeek(week, listOf(salad, pie, chili, cornbread), setOf(MealSlot.DINNER))
        assertEquals(listOf("chili", "cornbread", "pie", "salad"), days[0].cells.single().entries.map { it.id })
    }

    @Test
    fun copyingTakesWholeMealsInOrderAndSkipsMealsThatHaveSomething() {
        val monday = dateOf(2026, 12, 7)
        val source = listOf(
            entry(monday, MealSlot.DINNER, id = "chili", position = 0),
            entry(monday, MealSlot.DINNER, id = "cornbread", position = 1),
            entry(monday, MealSlot.DINNER, MealEntryType.NOTE, recipeId = null, text = "Salad", id = "salad", position = 2),
            entry(monday, MealSlot.LUNCH, id = "soup"),
            entry(monday, MealSlot.LUNCH, id = "bread", position = 1),
        )
        var n = 0
        val copies = copyEntries(source, byDays = 7, occupied = setOf(monday.plusDays(7) to MealSlot.LUNCH), newId = { "new${n++}" })
        assertEquals(listOf(MealSlot.DINNER), copies.map { it.slot }.distinct(), "lunch already has something this week")
        assertEquals(listOf(0, 1, 2), copies.map { it.position })
        assertEquals(listOf("r", "r", null), copies.map { it.recipeId })
    }

    @Test
    fun copyMovesEntriesForwardAndFillsOnlyEmptySlots() {
        val lastMonday = dateOf(2026, 12, 7)
        val source = listOf(
            entry(lastMonday, MealSlot.DINNER, id = "a"),
            entry(lastMonday.plusDays(1), MealSlot.LUNCH, MealEntryType.NOTE, recipeId = null, text = "Salad", id = "b"),
        )
        val occupied = setOf(lastMonday.plusDays(8) to MealSlot.LUNCH)
        var n = 0
        val copies = copyEntries(source, byDays = 7, occupied = occupied, newId = { "new${n++}" })
        assertEquals(1, copies.size)
        val copy = copies.single()
        assertEquals(lastMonday.plusDays(7), copy.date)
        assertEquals(MealSlot.DINNER, copy.slot)
        assertEquals("r", copy.recipeId)
        assertEquals("new0", copy.id)
        assertEquals(0L, copy.createdAt)
    }

    @Test
    fun copiedLeftoversPointAtTheCopiedMeal() {
        val monday = dateOf(2026, 12, 7)
        val source = listOf(
            entry(monday, MealSlot.DINNER, id = "tacos"),
            entry(monday.plusDays(1), MealSlot.LUNCH, MealEntryType.LEFTOVERS, recipeId = null, id = "lo", leftoversFrom = "tacos"),
            entry(monday.plusDays(2), MealSlot.LUNCH, MealEntryType.LEFTOVERS, recipeId = null, id = "lo2", leftoversFrom = "older"),
        )
        var n = 0
        val copies = copyEntries(source, byDays = 7, occupied = emptySet(), newId = { "new${n++}" }).associateBy { it.date }
        val tacos = copies.getValue(monday.plusDays(7))
        assertEquals(tacos.id, copies.getValue(monday.plusDays(8)).leftoversFromEntryId)
        assertNull(copies.getValue(monday.plusDays(9)).leftoversFromEntryId) // source not copied
    }

    @Test
    fun leftoverSourcesAreEarlierRecipeMealsNewestFirst() {
        val monday = dateOf(2026, 12, 14)
        val entries = listOf(
            entry(monday, MealSlot.DINNER, id = "mon-dinner"),
            entry(monday.plusDays(1), MealSlot.LUNCH, MealEntryType.NOTE, recipeId = null, id = "note"),
            entry(monday.plusDays(1), MealSlot.BREAKFAST, id = "tue-breakfast"),
            entry(monday.plusDays(1), MealSlot.DINNER, id = "tue-dinner"),
            entry(monday.plusDays(2), MealSlot.DINNER, id = "wed-dinner"),
        )
        val sources = leftoverSources(entries, monday.plusDays(1), MealSlot.DINNER)
        assertEquals(listOf("tue-breakfast", "mon-dinner"), sources.map { it.id })
    }
}
