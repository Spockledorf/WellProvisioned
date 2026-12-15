package com.spockledorf.wellprovisioned.data.repo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.data.db.entity.AisleEntity
import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PantryRepositoryTest : RepositoryTest() {

    private val pantry by lazy { RoomPantryRepository(db, RoomReferenceDataRepository(db.referenceDataDao()), clock) }

    private fun item(name: String, id: String = "p-$name") = PantryItem(id = id, key = "", displayName = name)

    @Test
    fun savingSetsTheKeyAndTheIngredientsAisle() = runBlocking {
        db.referenceDataDao().insertAisles(listOf(AisleEntity("baking", "Baking & Spices", 1)))
        db.ingredientDao().insert(ingredient("flour", "bread flour", aisleId = "baking"))
        now = 42L

        val saved = pantry.save(item("  Bread flour ").copy(quantity = 2.0, unit = SeedUnits.unit("cup"))).getOrThrow()

        assertEquals("bread flour", saved.key)
        assertEquals("Bread flour", saved.displayName)
        assertEquals("flour", saved.ingredientId)
        assertEquals("baking", saved.aisleId)
        assertEquals(42L, saved.updatedAt)
        // Units come back from the database's catalog; compare everything else as saved.
        assertEquals(saved.copy(unit = null), pantry.observePantry().first().single().copy(unit = null))
        assertEquals("cup", pantry.item(saved.id)!!.unit!!.id)
    }

    @Test
    fun aBlankNameIsRefused() = runBlocking {
        assertTrue(pantry.save(item("   ")).isFailure)
        assertTrue(pantry.items().isEmpty())
    }

    @Test
    fun aZeroAmountMeansSome() = runBlocking {
        val saved = pantry.save(item("Rice").copy(quantity = 0.0, unit = SeedUnits.unit("cup"))).getOrThrow()
        assertNull(saved.quantity)
        assertNull(saved.unit)
    }

    @Test
    fun renamingOntoAnotherItemReplacesIt() = runBlocking {
        pantry.save(item("Eggs", id = "a")).getOrThrow()
        pantry.save(item("Milk", id = "b")).getOrThrow()

        pantry.save(item("Egg", id = "b")).getOrThrow()

        assertEquals(listOf("b" to "Egg"), pantry.items().map { it.id to it.displayName })
    }

    @Test
    fun deleteAndPutBack() = runBlocking {
        val salt = pantry.save(item("Salt").copy(alwaysHave = true)).getOrThrow()
        pantry.delete(listOf(salt.id))
        assertTrue(pantry.items().isEmpty())
        pantry.saveAll(listOf(salt))
        assertEquals(listOf(salt), pantry.items())
    }
}
