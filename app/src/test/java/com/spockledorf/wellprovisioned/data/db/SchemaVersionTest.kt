package com.spockledorf.wellprovisioned.data.db

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM checks that a schema change came with its migration and exported schema. */
class SchemaVersionTest {

    private val schemaDir = listOf(File("schemas"), File("app/schemas"))
        .map { File(it, WellProvisionedDatabase::class.java.name) }
        .first { it.isDirectory }

    @Test
    fun migrationsAreContiguousUpToTheCurrentVersion() {
        val steps = Migrations.ALL.map { it.startVersion to it.endVersion }
        steps.forEachIndexed { index, (start, end) ->
            assertEquals("migration $index should go up one version", start + 1, end)
            if (index > 0) assertEquals("migrations must chain", steps[index - 1].second, start)
        }
        assertEquals(steps.lastOrNull()?.second ?: 1, WellProvisionedDatabase.VERSION)
    }

    @Test
    fun everyVersionHasAnExportedSchema() {
        (1..WellProvisionedDatabase.VERSION).forEach { version ->
            assertTrue("missing exported schema $version.json", File(schemaDir, "$version.json").isFile)
        }
    }
}
