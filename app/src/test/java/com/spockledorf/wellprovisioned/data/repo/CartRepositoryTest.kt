package com.spockledorf.wellprovisioned.data.repo

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** M8: prices on list items, the last price paid, and adding straight to the cart. */
@RunWith(AndroidJUnit4::class)
class CartRepositoryTest : RepositoryTest() {

    private val reference by lazy { RoomReferenceDataRepository(db.referenceDataDao()) }
    private val shopping by lazy { RoomShoppingListRepository(db, reference, clock) }
    private val list = ShoppingList("l", LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20), 0L)

    @Before
    fun setUpList() = runBlocking {
        seedUnits()
        shopping.replaceList(
            list,
            listOf(ShoppingItem(id = "apples", listId = "l", key = "apple", displayName = "Apples", status = ShoppingStatus.BOUGHT)),
        )
    }

    @Test
    fun aPriceIsSavedAndRememberedByName() = runBlocking {
        val lb = reference.unitCatalog().byId("lb")
        shopping.setPrice("apples", Price.PerUnit(349, 1.6, lb)).getOrThrow()

        assertEquals(Price.PerUnit(349, 1.6, lb), shopping.items("l").single().price)
        // Remembered under the normalized name, so "apple" finds it too.
        assertEquals(Price.PerUnit(349, 1.6, lb), shopping.lastPrice("apple"))
        assertNull(shopping.lastPrice("Pears"))
    }

    @Test
    fun clearingAPriceKeepsTheLastOne() = runBlocking {
        shopping.setPrice("apples", Price.Total(500)).getOrThrow()
        shopping.setPrice("apples", null).getOrThrow()
        assertNull(shopping.items("l").single().price)
        assertEquals(Price.Total(500), shopping.lastPrice("Apples"))
    }

    @Test
    fun addingToTheCartMakesACheckedManualItem() = runBlocking {
        val added = shopping.addToCart("l", "  Paper towels ", Price.Total(899)).getOrThrow()
        val stored = shopping.items("l").single { it.id == added.id }
        assertEquals("Paper towels", stored.displayName)
        assertEquals(ShoppingStatus.BOUGHT, stored.status)
        assertTrue(stored.isManual)
        assertEquals(Price.Total(899), stored.price)
        assertEquals(Price.Total(899), shopping.lastPrice("paper towels"))
        assertTrue(shopping.addToCart("l", " ", null).isFailure)
    }

    @Test
    fun undoingADeleteKeepsThePrice() = runBlocking {
        shopping.setPrice("apples", Price.Total(250)).getOrThrow()
        val item = shopping.items("l").single()
        shopping.deleteItem(item.id)
        shopping.restoreItems(listOf(item))
        assertEquals(Price.Total(250), shopping.items("l").single().price)
    }
}
