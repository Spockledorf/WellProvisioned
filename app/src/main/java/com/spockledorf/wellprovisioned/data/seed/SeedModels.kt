package com.spockledorf.wellprovisioned.data.seed

import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

/** JSON shapes of the seed files. Notes fields (`_note`, `fromSpreadsheet`) are ignored. */
internal object SeedJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * Stable UUID for built-in data, derived from its kind and name, so seeding twice (or a
     * restore) finds the same rows.
     */
    fun stableId(kind: String, name: String): String =
        UUID.nameUUIDFromBytes("wellprovisioned:$kind:${name.trim().lowercase()}".toByteArray()).toString()
}

@Serializable
internal data class ReferenceSeed(
    val categories: List<NamedSeed> = emptyList(),
    val units: List<UnitSeed> = emptyList(),
    val aisles: List<AisleSeed> = emptyList(),
)

@Serializable
internal data class NamedSeed(val name: String)

@Serializable
internal data class AisleSeed(val name: String, val sortOrder: Int? = null)

@Serializable
internal data class UnitSeed(
    val id: String,
    val singular: String,
    val plural: String,
    val abbr: String,
    val dimension: String,
    val toBase: Double? = null,
    val base: String? = null,
    val system: String? = null,
)

@Serializable
internal data class RecipesSeed(val recipes: List<RecipeSeed> = emptyList())

@Serializable
internal data class RecipeSeed(
    val name: String,
    val category: String? = null,
    val tags: List<String> = emptyList(),
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val servings: Int? = null,
    val calories: Int? = null,
    val notes: String? = null,
    val ingredients: List<IngredientSeed> = emptyList(),
    val directions: List<String> = emptyList(),
)

@Serializable
internal data class IngredientSeed(
    /** Text ("1/2") or a number (2): the spreadsheet had both. */
    val quantity: JsonPrimitive? = null,
    val unit: String? = null,
    val ingredient: String,
    val prep: String? = null,
    val aisle: String? = null,
    val excludeFromShopping: Boolean = false,
)

@Serializable
internal data class WeekSeed(val days: List<DaySeed> = emptyList())

@Serializable
internal data class DaySeed(
    val dayOffset: Int,
    val breakfast: SlotSeed? = null,
    val lunch: SlotSeed? = null,
    val dinner: SlotSeed? = null,
    val snack: SlotSeed? = null,
)

@Serializable
internal data class SlotSeed(val type: String, val recipe: String? = null, val text: String? = null)
