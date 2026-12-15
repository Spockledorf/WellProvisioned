package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import kotlinx.coroutines.flow.Flow

/**
 * Persistence for the saved shopping list. Generation and the regeneration merge
 * (SHOPPING_LIST_SPEC.md section 7) live in ShoppingListGenerator on top of this.
 */
public interface ShoppingListRepository {
    /** The most recently generated list, or null if there is none. */
    public fun observeCurrentList(): Flow<ShoppingList?>

    public fun observeItems(listId: String): Flow<List<ShoppingItem>>

    public suspend fun items(listId: String): List<ShoppingItem>

    /** Saves [list] and replaces all of its items with [items], in one transaction. */
    public suspend fun replaceList(list: ShoppingList, items: List<ShoppingItem>)

    public suspend fun setStatus(itemId: String, status: ShoppingStatus)

    public suspend fun addManualItem(listId: String, name: String): Result<ShoppingItem>

    public suspend fun deleteItem(itemId: String)

    /**
     * Sets or clears (null) the price on an item (M8). A price is also kept as the item's last
     * price, to fill in next time.
     */
    public suspend fun setPrice(itemId: String, price: Price?): Result<Unit>

    /** The last price paid for an item with [displayName], or null. */
    public suspend fun lastPrice(displayName: String): Price?

    /** Adds something that was not on the list straight to the cart: checked, with [price]. */
    public suspend fun addToCart(listId: String, name: String, price: Price?): Result<ShoppingItem>

    /** Puts back items removed by [deleteItem] or [clearBought] (undo). */
    public suspend fun restoreItems(items: List<ShoppingItem>)

    /** Removes BOUGHT items from the list. Returns how many were removed. */
    public suspend fun clearBought(listId: String): Int
}
