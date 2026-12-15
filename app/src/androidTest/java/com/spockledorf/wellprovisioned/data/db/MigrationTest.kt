package com.spockledorf.wellprovisioned.data.db

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Schema tests against the exported schemas in app/schemas (androidTest assets). For each new
 * version N, add a test that creates version N-1, inserts rows, runs
 * `helper.runMigrationsAndValidate(dbName, N, true, *Migrations.ALL)` and checks the rows.
 */
@RunWith(AndroidJUnit4::class)
public class MigrationTest {

    private val dbName = "migration-test.db"

    @get:Rule
    public val helper: MigrationTestHelper =
        MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), WellProvisionedDatabase::class.java)

    @Test
    public fun exportedVersion1MatchesTheEntities() {
        helper.createDatabase(dbName, 1).apply {
            execSQL("INSERT INTO aisles (id, name, sortOrder) VALUES ('a1', 'Produce', 1)")
            close()
        }
        // Room validates the on-disk schema against the compiled entities when it opens.
        val db = Room.databaseBuilder(
            ApplicationProvider.getApplicationContext(),
            WellProvisionedDatabase::class.java,
            dbName,
        )
            .addMigrations(*Migrations.ALL)
            .allowMainThreadQueries()
            .build()
        val count = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM aisles").use {
            it.moveToFirst()
            it.getInt(0)
        }
        assertEquals(1, count)
        db.close()
    }
}
