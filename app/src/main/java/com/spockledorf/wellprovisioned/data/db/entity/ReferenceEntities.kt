package com.spockledorf.wellprovisioned.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.UnitSystem

@Entity(tableName = "categories")
public data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
    val isBuiltIn: Boolean,
)

@Entity(tableName = "aisles")
public data class AisleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
)

@Entity(tableName = "units")
public data class UnitEntity(
    @PrimaryKey val id: String,
    val singular: String,
    val plural: String,
    val abbr: String,
    val dimension: Dimension,
    /** Factor to [baseUnit] (ml or g) for VOLUME and WEIGHT. */
    val toBase: Double?,
    val baseUnit: String?,
    val system: UnitSystem?,
    val isBuiltIn: Boolean,
)

/** Tag names are unique regardless of case. */
@Entity(tableName = "tags", indices = [Index(value = ["name"], unique = true)])
public data class TagEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(collate = ColumnInfo.NOCASE) val name: String,
)

@Entity(
    tableName = "ingredients",
    foreignKeys = [
        ForeignKey(
            entity = AisleEntity::class,
            parentColumns = ["id"],
            childColumns = ["defaultAisleId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["normalizedName"], unique = true), Index("defaultAisleId")],
)
public data class IngredientEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String,
    val defaultAisleId: String?,
    val excludeFromShopping: Boolean,
    val isStaple: Boolean,
)
