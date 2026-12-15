package com.spockledorf.wellprovisioned.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.spockledorf.wellprovisioned.data.db.entity.LastPriceEntity

@Dao
public interface LastPriceDao {
    @Query("SELECT * FROM last_prices WHERE `key` = :key")
    public suspend fun byKey(key: String): LastPriceEntity?

    @Upsert
    public suspend fun upsert(row: LastPriceEntity)
}
