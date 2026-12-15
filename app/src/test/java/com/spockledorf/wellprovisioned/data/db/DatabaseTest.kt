package com.spockledorf.wellprovisioned.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.spockledorf.wellprovisioned.data.db.entity.AisleEntity
import com.spockledorf.wellprovisioned.data.db.entity.IngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeEntity
import org.junit.After
import org.junit.Before

/** In-memory Room database on Robolectric; runs on the JVM with the unit tests. */
abstract class DatabaseTest {
    protected lateinit var db: WellProvisionedDatabase

    @Before
    fun openDatabase() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), WellProvisionedDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun closeDatabase() = db.close()

    protected fun recipe(id: String, name: String = id) = RecipeEntity(
        id = id, name = name, categoryId = null, prepMinutes = null, cookMinutes = null,
        servings = 4, calories = null, directionsJson = "[]", notes = "", sourceUrl = null,
        isFavorite = false, isComplete = false, createdAt = 1L, updatedAt = 1L,
    )

    protected fun ingredient(id: String, name: String, aisleId: String? = null) = IngredientEntity(
        id = id, name = name, normalizedName = name.lowercase(), defaultAisleId = aisleId,
        excludeFromShopping = false, isStaple = false,
    )

    protected fun aisle(id: String, sortOrder: Int = 1) = AisleEntity(id, "Aisle $id", sortOrder)
}
