package com.spockledorf.wellprovisioned.domain.importer

import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.recipes.DirectionForm
import com.spockledorf.wellprovisioned.domain.recipes.IngredientRowForm
import com.spockledorf.wellprovisioned.domain.platform.isoDurationMinutes
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads the schema.org Recipe that most recipe pages carry as JSON-LD (M9, "Import from link").
 * Returns null when the page has none; the caller then suggests pasting the text instead.
 */
public class JsonLdRecipeParser(units: UnitCatalog) {

    private val lines = IngredientLineParser(units)

    public fun parse(html: String, sourceUrl: String?): RecipeForm? {
        for (match in SCRIPT.findAll(html)) {
            val element = runCatching { Json.parseToJsonElement(match.groupValues[1].trim()) }.getOrNull() ?: continue
            val recipe = findRecipe(element) ?: continue
            return toForm(recipe, sourceUrl)
        }
        return null
    }

    private fun findRecipe(element: JsonElement): JsonObject? = when (element) {
        is JsonArray -> element.firstNotNullOfOrNull(::findRecipe)
        is JsonObject -> when {
            isRecipe(element) -> element
            else -> listOfNotNull(element["@graph"], element["mainEntity"]).firstNotNullOfOrNull(::findRecipe)
        }
        else -> null
    }

    private fun isRecipe(obj: JsonObject): Boolean = when (val type = obj["@type"]) {
        is JsonPrimitive -> type.content == RECIPE
        is JsonArray -> type.any { it is JsonPrimitive && it.content == RECIPE }
        else -> false
    }

    private fun toForm(recipe: JsonObject, sourceUrl: String?): RecipeForm {
        val ingredients = strings(recipe["recipeIngredient"] ?: recipe["ingredients"]).map(::clean).filter { it.isNotEmpty() }
        val steps = instructions(recipe["recipeInstructions"]).filter { it.isNotEmpty() }
        return RecipeForm(
            name = text(recipe["name"]),
            servings = servings(recipe["recipeYield"]).orEmpty(),
            prepMinutes = minutes(recipe["prepTime"]).orEmpty(),
            cookMinutes = minutes(recipe["cookTime"]).orEmpty(),
            ingredients = ingredients.map(lines::parse).ifEmpty { listOf(IngredientRowForm()) },
            directions = steps.map { DirectionForm(text = it) }.ifEmpty { listOf(DirectionForm()) },
            sourceUrl = sourceUrl.orEmpty(),
        )
    }

    private fun instructions(element: JsonElement?): List<String> = when (element) {
        null, JsonNull -> emptyList()
        is JsonPrimitive -> element.content.split('\n').map(::clean)
        is JsonArray -> element.flatMap(::instructions)
        is JsonObject -> element["itemListElement"]?.let(::instructions)
            ?: listOf(clean(text(element["text"]).ifEmpty { text(element["name"]) }))
    }

    private fun strings(element: JsonElement?): List<String> = when (element) {
        is JsonArray -> element.flatMap(::strings)
        is JsonPrimitive -> listOf(element.content)
        else -> emptyList()
    }

    private fun text(element: JsonElement?): String = clean((element as? JsonPrimitive)?.content.orEmpty())

    private fun servings(element: JsonElement?): String? =
        strings(element).firstNotNullOfOrNull { NUMBER.find(it)?.value }

    private fun minutes(element: JsonElement?): String? {
        val iso = (element as? JsonPrimitive)?.content ?: return null
        val minutes = isoDurationMinutes(iso) ?: return null
        return minutes.takeIf { it > 0 }?.toString()
    }

    private companion object {
        const val RECIPE = "Recipe"
        val SCRIPT = Regex(
            """<script[^>]*type\s*=\s*["']?application/ld\+json["']?[^>]*>([\s\S]*?)</script>""",
            RegexOption.IGNORE_CASE,
        )
        val NUMBER = Regex("""\d+""")
        val TAG = Regex("""<[^>]+>""")
        val SPACES = Regex("""\s+""")
        val NUMERIC_ENTITY = Regex("""&#(x?)([0-9a-fA-F]+);""")
        const val MAX_CODE_POINT = 0x10FFFF

        /** One Unicode code point as text: a surrogate pair above U+FFFF (as Character.toChars). */
        fun codePointText(code: Int): String = if (code < 0x10000) {
            code.toChar().toString()
        } else {
            val c = code - 0x10000
            charArrayOf((0xD800 + (c shr 10)).toChar(), (0xDC00 + (c and 0x3FF)).toChar()).concatToString()
        }

        val ENTITIES = mapOf("&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&apos;" to "'", "&nbsp;" to " ")

        /** Tags out, HTML entities decoded, spaces collapsed. */
        fun clean(text: String): String {
            var s = text.replace(TAG, " ")
            s = NUMERIC_ENTITY.replace(s) { m ->
                val code = m.groupValues[2].toIntOrNull(if (m.groupValues[1].isEmpty()) 10 else 16)
                code?.takeIf { it in 0..MAX_CODE_POINT }?.let(::codePointText) ?: m.value
            }
            ENTITIES.forEach { (entity, char) -> s = s.replace(entity, char) }
            return s.replace(SPACES, " ").trim()
        }
    }
}
