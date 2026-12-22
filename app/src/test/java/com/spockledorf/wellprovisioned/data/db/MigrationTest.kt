package com.spockledorf.wellprovisioned.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migrations, checked against the exported schemas in app/schemas. Runs on Robolectric with the
 * unit tests, so CI covers it.
 *
 * Each test builds an old version straight from its exported JSON (the same SQL Room used), adds
 * rows, then opens it with the current Room database. Room runs the migrations and then checks
 * every table against the compiled entities, failing if a migration left anything different.
 * For each new version N, add a test that starts from N-1.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "migration-test.db"
    private var room: WellProvisionedDatabase? = null

    @After
    fun closeAndDelete() {
        room?.close()
        context.deleteDatabase(dbName)
    }

    /** Creates the database as exported schema [version] made it. */
    private fun createVersion(version: Int, rows: SQLiteDatabase.() -> Unit) {
        val schemaFile = listOf("schemas", "app/schemas")
            .map { File(it, "${WellProvisionedDatabase::class.qualifiedName}/$version.json") }
            .first { it.exists() }
        val database = Json.parseToJsonElement(schemaFile.readText()).jsonObject.getValue("database").jsonObject
        assertEquals(version, database.getValue("version").jsonPrimitive.int)
        val file = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            database.getValue("entities").jsonArray.forEach { entity ->
                val table = entity.jsonObject.getValue("tableName").jsonPrimitive.content
                fun sql(element: kotlinx.serialization.json.JsonElement) =
                    element.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)
                db.execSQL(sql(entity))
                entity.jsonObject["indices"]?.jsonArray?.forEach { db.execSQL(sql(it)) }
            }
            // room_master_table with this version's identity hash.
            database.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.version = version
            db.rows()
        }
    }

    private fun openCurrent(): WellProvisionedDatabase =
        Room.databaseBuilder(context, WellProvisionedDatabase::class.java, dbName)
            .addMigrations(*Migrations.ALL)
            .allowMainThreadQueries()
            .build()
            .also { room = it }

    private fun WellProvisionedDatabase.count(table: String): Int =
        openHelper.readableDatabase.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getInt(0)
        }

    @Test
    fun version1To2AddsThePantryAndKeepsEverything() {
        createVersion(1) {
            execSQL("INSERT INTO aisles (id, name, sortOrder) VALUES ('a1', 'Produce', 1)")
            execSQL(
                "INSERT INTO recipes (id, name, categoryId, servings, prepMinutes, cookMinutes, calories, " +
                    "directionsJson, notes, sourceUrl, isFavorite, isComplete, createdAt, updatedAt) " +
                    "VALUES ('r1', 'Tacos', NULL, 4, NULL, NULL, NULL, '[]', '', NULL, 1, 1, 0, 0)",
            )
        }
        val db = openCurrent()
        assertEquals(WellProvisionedDatabase.VERSION, db.openHelper.readableDatabase.version)
        assertEquals(1, db.count("aisles"))
        assertEquals(1, db.count("recipes"))
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO pantry_items (id, `key`, displayName, ingredientId, aisleId, quantity, unitId, " +
                "alwaysHave, updatedAt) VALUES ('p1', 'flour', 'Flour', NULL, 'a1', 2.0, NULL, 0, 0)",
        )
        assertEquals(1, db.count("pantry_items"))
    }

    @Test
    fun version2To3AddsPricesAndKeepsTheListAndPantry() {
        createVersion(2) {
            execSQL("INSERT INTO shopping_lists (id, startDate, endDate, generatedAt) VALUES ('l1', '2026-12-14', '2026-12-20', 0)")
            execSQL(
                "INSERT INTO shopping_items (id, listId, `key`, ingredientId, displayName, aisleId, linesJson, " +
                    "hasUnspecifiedAmount, status, isManual, sourceRecipeIdsJson, createdAt, updatedAt) " +
                    "VALUES ('i1', 'l1', 'milk', NULL, 'Milk', NULL, '[]', 0, 'BOUGHT', 0, '[]', 0, 0)",
            )
            execSQL(
                "INSERT INTO pantry_items (id, `key`, displayName, ingredientId, aisleId, quantity, unitId, " +
                    "alwaysHave, updatedAt) VALUES ('p1', 'salt', 'Salt', NULL, NULL, NULL, NULL, 1, 0)",
            )
        }
        val db = openCurrent()
        assertEquals(WellProvisionedDatabase.VERSION, db.openHelper.readableDatabase.version)
        assertEquals(1, db.count("shopping_items"))
        assertEquals(1, db.count("pantry_items"))
        // The old item has no price; a price can be set and the last price kept.
        db.openHelper.readableDatabase.query("SELECT priceCents, priceUnitId FROM shopping_items").use {
            it.moveToFirst()
            assertTrue(it.isNull(0) && it.isNull(1))
        }
        db.openHelper.writableDatabase.execSQL("UPDATE shopping_items SET priceCents = 249 WHERE id = 'i1'")
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO last_prices (`key`, priceCents, unitPriceCents, priceAmount, priceUnitId, updatedAt) " +
                "VALUES ('apple', NULL, 349, 1.6, 'lb', 0)",
        )
        assertEquals(1, db.count("last_prices"))
    }

    @Test
    fun version3To4LetsAMealHoldSeveralItems() {
        createVersion(3) {
            execSQL(
                "INSERT INTO meal_plan_entries (id, date, slot, type, recipeId, text, leftoversFromEntryId, " +
                    "servingsOverride, createdAt, updatedAt) VALUES ('e1', '2026-12-15', 'DINNER', 'NOTE', NULL, 'Chili', NULL, NULL, 1, 1)",
            )
        }
        val db = openCurrent()
        assertEquals(WellProvisionedDatabase.VERSION, db.openHelper.readableDatabase.version)
        db.openHelper.readableDatabase.query("SELECT position FROM meal_plan_entries WHERE id = 'e1'").use {
            it.moveToFirst()
            assertEquals(0, it.getInt(0))
        }
        // A second item in the same meal is now allowed.
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO meal_plan_entries (id, date, slot, type, recipeId, text, leftoversFromEntryId, " +
                "servingsOverride, createdAt, updatedAt, position) VALUES ('e2', '2026-12-15', 'DINNER', 'NOTE', NULL, 'Salad', NULL, NULL, 2, 2, 1)",
        )
        assertEquals(2, db.count("meal_plan_entries"))
    }

    @Test
    fun theLatestExportedSchemaIsTheCurrentVersion() {
        val latest = listOf("schemas", "app/schemas")
            .map { File(it, WellProvisionedDatabase::class.qualifiedName!!) }
            .first { it.exists() }
            .listFiles()!!.mapNotNull { it.nameWithoutExtension.toIntOrNull() }.max()
        assertEquals(WellProvisionedDatabase.VERSION, latest)
    }
}
