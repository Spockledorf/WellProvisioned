package com.spockledorf.wellprovisioned.data.db

import androidx.room.migration.Migration

/**
 * Every schema migration, oldest first. A schema change means: bump the database version, add a
 * Migration here, commit the new exported schema, and add a case to the migration test.
 * There is no destructive fallback.
 */
public object Migrations {
    public val ALL: Array<Migration> = emptyArray()
}
