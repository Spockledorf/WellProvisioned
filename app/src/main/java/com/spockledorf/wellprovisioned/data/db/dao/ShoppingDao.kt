package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingItemEntity
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingListEntity
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import kotlinx.coroutines.flow.Flow

@Dao
public interface ShoppingDao {
    @Query("SELECT * FROM shopping_lists ORDER BY generatedAt DESC LIMIT 1")
    public fun observeCurrentList(): Flow<ShoppingListEntity?>

    @Query("SELECT * FROM shopping_items WHERE listId = :listId ORDER BY displayName COLLATE NOCASE")
    public fun observeItems(listId: String): Flow<List<ShoppingItemEntity>>

    @Query("SELECT * FROM shopping_items WHERE listId = :listId ORDER BY displayName COLLATE NOCASE")
    public suspend fun items(listId: String): List<ShoppingItemEntity>

    @Upsert
    public suspend fun upsertList(list: ShoppingListEntity)

    @Query("DELETE FROM shopping_items WHERE listId = :listId")
    public suspend fun deleteItems(listId: String)

    @Insert
    public suspend fun insertItems(items: List<ShoppingItemEntity>)

    @Insert
    public suspend fun insertItem(item: ShoppingItemEntity)

    @Transaction
    public suspend fun replaceList(list: ShoppingListEntity, items: List<ShoppingItemEntity>) {
        upsertList(list)
        deleteItems(list.id)
        insertItems(items)
    }

    @Query("UPDATE shopping_items SET status = :status, updatedAt = :now WHERE id = :itemId")
    public suspend fun setStatus(itemId: String, status: ShoppingStatus, now: Long)

    @Query("DELETE FROM shopping_items WHERE id = :itemId")
    public suspend fun deleteItem(itemId: String)

    @Query("SELECT * FROM shopping_items WHERE id = :itemId")
    public suspend fun item(itemId: String): ShoppingItemEntity?

    @Query(
        "UPDATE shopping_items SET priceCents = :priceCents, unitPriceCents = :unitPriceCents, " +
            "priceAmount = :priceAmount, priceUnitId = :priceUnitId, updatedAt = :now WHERE id = :itemId",
    )
    public suspend fun setPrice(
        itemId: String,
        priceCents: Long?,
        unitPriceCents: Long?,
        priceAmount: Double?,
        priceUnitId: String?,
        now: Long,
    )

    @Query("DELETE FROM shopping_items WHERE listId = :listId AND status = 'BOUGHT'")
    public suspend fun deleteBought(listId: String): Int
}
