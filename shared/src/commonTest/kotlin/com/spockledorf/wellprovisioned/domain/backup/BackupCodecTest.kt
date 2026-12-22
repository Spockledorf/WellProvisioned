package com.spockledorf.wellprovisioned.domain.backup

import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Reading and writing the backup file, on both platforms (the web app's sync reads the same JSON). */
class BackupCodecTest {

    private val settings = BackupSettings("TODAY", listOf(MealSlot.DINNER), "US", "SYSTEM", 6.0)
    private val recipe = BackupRecipe(id = "r1", name = "Chili", createdAt = 1, updatedAt = 2)
    private val entry = BackupPlanEntry("e1", "2026-12-14", MealSlot.DINNER, MealEntryType.RECIPE, "r1", null, null, null, 1, 2)
    private val file = BackupFile(
        format = BackupCodec.FORMAT,
        schemaVersion = BackupCodec.SCHEMA_VERSION,
        exportedAt = 1_765_000_000_000,
        settings = settings,
        recipes = listOf(recipe),
        mealPlanEntries = listOf(entry),
    )

    private fun reason(text: String) = assertFailsWith<BackupException> { BackupCodec.decode(text) }.reason

    @Test
    fun round_trip_keeps_every_field() {
        assertEquals(file, BackupCodec.decode(BackupCodec.encode(file)))
    }

    @Test
    fun encode_writes_defaults_so_older_readers_see_every_field() {
        val text = BackupCodec.encode(file)
        assertTrue("\"pantryItems\"" in text)
        assertTrue("\"isFavorite\": false" in text)
    }

    @Test
    fun unknown_fields_are_ignored() {
        val text = BackupCodec.encode(file).replaceFirst("{", "{\n  \"addedLater\": [1, 2],")
        assertEquals(file, BackupCodec.decode(text))
    }

    @Test
    fun a_version_1_file_without_pantry_or_prices_reads() {
        val text = """{"format":"well-provisioned-backup","schemaVersion":1,"exportedAt":5,
            "settings":{"weekStart":"MONDAY","visibleSlots":["DINNER"],"unitPreference":"US","themeMode":"SYSTEM"}}"""
        val read = BackupCodec.decode(text)
        assertEquals(1, read.schemaVersion)
        assertEquals(null, read.settings.salesTaxPercent)
        assertEquals(emptyList(), read.pantryItems)
    }

    @Test
    fun refuses_what_is_not_a_backup() {
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason("not json"))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason("""{"hello":"world"}"""))
        assertEquals(BackupException.Reason.NOT_A_BACKUP, reason(BackupCodec.encode(file.copy(format = "something-else"))))
    }

    @Test
    fun version_4_keeps_several_items_in_a_meal_in_order() {
        assertEquals(4, BackupCodec.SCHEMA_VERSION)
        val meal = listOf(
            BackupPlanEntry("a", "2026-12-15", MealSlot.DINNER, MealEntryType.RECIPE, recipeId = null, createdAt = 1, updatedAt = 1),
            BackupPlanEntry("b", "2026-12-15", MealSlot.DINNER, MealEntryType.NOTE, text = "Salad", position = 1, createdAt = 1, updatedAt = 1),
        )
        val several = file.copy(mealPlanEntries = meal)
        assertEquals(several, BackupCodec.decode(BackupCodec.encode(several)))
    }

    @Test
    fun a_version_3_file_reads_with_each_item_first_in_its_meal() {
        val text = """{"format":"well-provisioned-backup","schemaVersion":3,"exportedAt":5,
            "settings":{"weekStart":"MONDAY","visibleSlots":["DINNER"],"unitPreference":"US","themeMode":"SYSTEM"},
            "mealPlanEntries":[{"id":"e","date":"2026-12-15","slot":"DINNER","type":"NOTE","text":"Tacos","createdAt":1,"updatedAt":1}]}"""
        assertEquals(0, BackupCodec.decode(text).mealPlanEntries.single().position)
    }

    @Test
    fun refuses_a_newer_version() {
        val newer = BackupCodec.encode(file.copy(schemaVersion = BackupCodec.SCHEMA_VERSION + 1))
        assertEquals(BackupException.Reason.NEWER_VERSION, reason(newer))
    }

    @Test
    fun ours_but_broken_is_damaged() {
        val truncated = BackupCodec.encode(file).dropLast(20)
        assertEquals(BackupException.Reason.DAMAGED, reason(truncated))
    }

    @Test
    fun links_to_missing_rows_are_damaged() {
        val orphan = file.copy(mealPlanEntries = listOf(entry.copy(recipeId = "missing")))
        assertEquals(BackupException.Reason.DAMAGED, reason(BackupCodec.encode(orphan)))
    }

    @Test
    fun dates_must_be_real() {
        assertTrue(BackupChecks.isConsistent(file.copy(mealPlanEntries = listOf(entry.copy(date = "2028-02-29")))))
        for (bad in listOf("2026-02-30", "2026-13-01", "14/12/2026", "")) {
            assertTrue(!BackupChecks.isConsistent(file.copy(mealPlanEntries = listOf(entry.copy(date = bad)))), bad)
        }
    }

    @Test
    fun tax_out_of_range_is_damaged() {
        for (bad in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY, 1_000.0)) {
            assertTrue(!BackupChecks.isConsistent(file.copy(settings = settings.copy(salesTaxPercent = bad))), "$bad")
        }
    }
}
