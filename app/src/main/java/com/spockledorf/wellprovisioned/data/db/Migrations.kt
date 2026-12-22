package com.spockledorf.wellprovisioned.data.db

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Every schema migration, oldest first. A schema change means: bump the database version, add a
 * Migration here, commit the new exported schema, and add a case to MigrationTest.
 * There is no destructive fallback.
 */
public object Migrations {

    /** Version 2 (M7): the pantry. A new table only; nothing existing changes. */
    public val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL(
                "CREATE TABLE IF NOT EXISTS `pantry_items` (`id` TEXT NOT NULL, `key` TEXT NOT NULL, " +
                    "`displayName` TEXT NOT NULL, `ingredientId` TEXT, `aisleId` TEXT, `quantity` REAL, " +
                    "`unitId` TEXT, `alwaysHave` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`), " +
                    "FOREIGN KEY(`ingredientId`) REFERENCES `ingredients`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , " +
                    "FOREIGN KEY(`aisleId`) REFERENCES `aisles`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL , " +
                    "FOREIGN KEY(`unitId`) REFERENCES `units`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL )",
            )
            connection.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_pantry_items_key` ON `pantry_items` (`key`)")
            connection.execSQL("CREATE INDEX IF NOT EXISTS `index_pantry_items_ingredientId` ON `pantry_items` (`ingredientId`)")
            connection.execSQL("CREATE INDEX IF NOT EXISTS `index_pantry_items_aisleId` ON `pantry_items` (`aisleId`)")
            connection.execSQL("CREATE INDEX IF NOT EXISTS `index_pantry_items_unitId` ON `pantry_items` (`unitId`)")
        }
    }

    /** Version 3 (M8): prices on shopping items, and the last price paid per item. */
    public val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE `shopping_items` ADD COLUMN `priceCents` INTEGER")
            connection.execSQL("ALTER TABLE `shopping_items` ADD COLUMN `unitPriceCents` INTEGER")
            connection.execSQL("ALTER TABLE `shopping_items` ADD COLUMN `priceAmount` REAL")
            connection.execSQL("ALTER TABLE `shopping_items` ADD COLUMN `priceUnitId` TEXT")
            connection.execSQL(
                "CREATE TABLE IF NOT EXISTS `last_prices` (`key` TEXT NOT NULL, `priceCents` INTEGER, " +
                    "`unitPriceCents` INTEGER, `priceAmount` REAL, `priceUnitId` TEXT, " +
                    "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`key`))",
            )
        }
    }

    /**
     * Version 4 (M12): a meal holds several items. The unique index on (date, slot) becomes a
     * plain one, and each item gets a position; existing items are each first in their meal.
     */
    public val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(connection: SQLiteConnection) {
            connection.execSQL("ALTER TABLE `meal_plan_entries` ADD COLUMN `position` INTEGER NOT NULL DEFAULT 0")
            connection.execSQL("DROP INDEX IF EXISTS `index_meal_plan_entries_date_slot`")
            connection.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_meal_plan_entries_date_slot` ON `meal_plan_entries` (`date`, `slot`)",
            )
        }
    }

    public val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
}
