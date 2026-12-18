package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingList
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Changes made on the phone, and how they are kept. */
class EditsTest {

    private fun item(id: String, status: ShoppingStatus, priceCents: Long? = null) =
        BackupShoppingItem(id = id, listId = "list", key = id, displayName = id, status = status, createdAt = 1, updatedAt = 1, priceCents = priceCents)

    private val data = BackupFile(
        BackupCodec.FORMAT, BackupCodec.SCHEMA_VERSION, 0,
        BackupSettings("MONDAY", listOf(MealSlot.DINNER), "US", "SYSTEM", 6.0),
        shoppingLists = listOf(BackupShoppingList("list", "2026-12-14", "2026-12-20", 1)),
        shoppingItems = listOf(
            item("milk", ShoppingStatus.NEED),
            item("eggs", ShoppingStatus.BOUGHT, priceCents = 349),
            item("salt", ShoppingStatus.HAVE_AT_HOME),
        ),
    )

    private fun BackupFile.item(id: String) = shoppingItems.single { it.id == id }

    @Test
    fun ticking_an_item_marks_it_bought_and_stamps_the_time() {
        val ticked = Edits.toggleBought(data, "milk", now = 500)
        assertEquals(ShoppingStatus.BOUGHT, ticked.item("milk").status)
        assertEquals(500, ticked.item("milk").updatedAt)
        assertEquals(data.item("eggs"), ticked.item("eggs"), "other items are untouched")
    }

    @Test
    fun ticking_again_puts_it_back_and_keeps_its_price() {
        val back = Edits.toggleBought(data, "eggs", now = 500)
        assertEquals(ShoppingStatus.NEED, back.item("eggs").status)
        assertEquals(349, back.item("eggs").priceCents, "as on Android, unchecking keeps the price")
    }

    @Test
    fun items_already_at_home_and_unknown_items_are_left_alone() {
        assertSame(data, Edits.toggleBought(data, "salt", now = 500))
        assertSame(data, Edits.toggleBought(data, "gone", now = 500))
    }

    /** Storage that takes a moment to write, as IndexedDB does. */
    private class SlowValues : KeyValues {
        val stored = MemoryValues()

        override suspend fun get(key: String): Any? = stored.get(key)

        override suspend fun putAll(entries: Map<String, Any?>) {
            delay(5)
            stored.putAll(entries)
        }
    }

    @Test
    fun quick_taps_never_undo_each_other() = runAsync {
        val values = SlowValues()
        val app = AppData(values)
        app.save(data.copy(shoppingItems = data.shoppingItems + item("bread", ShoppingStatus.NEED)))
        coroutineScope {
            launch { app.edit { Edits.toggleBought(it, "milk", 2) } }
            launch { app.edit { Edits.toggleBought(it, "bread", 3) } }
        }
        assertEquals(ShoppingStatus.BOUGHT, app.data.item("milk").status)
        assertEquals(ShoppingStatus.BOUGHT, app.data.item("bread").status)
        // What is stored is the newest data too, so a reload shows both ticks.
        val reloaded = AppData(values).also { it.load() }
        assertEquals(app.data, reloaded.data)
    }

    @Test
    fun an_edit_that_changes_nothing_is_not_saved() = runAsync {
        val values = MemoryValues()
        val app = AppData(values)
        app.save(data)
        values.values.clear()
        assertFalse(app.edit { Edits.toggleBought(it, "salt", 2) })
        assertTrue(values.values.isEmpty())
        assertTrue(app.edit { Edits.toggleBought(it, "milk", 2) })
        assertTrue(values.values.containsKey(AppData.DATA))
    }
}
