package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupCategory
import com.spockledorf.wellprovisioned.domain.backup.BackupCodec
import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag
import com.spockledorf.wellprovisioned.domain.backup.BackupSettings
import com.spockledorf.wellprovisioned.domain.backup.BackupTag
import com.spockledorf.wellprovisioned.domain.backup.BackupUnit
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.model.UnitSystem
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.recipes.DirectionForm
import com.spockledorf.wellprovisioned.domain.recipes.IngredientRowForm
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFormResult
import com.spockledorf.wellprovisioned.domain.recipes.toForm
import com.spockledorf.wellprovisioned.domain.recipes.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Saving from the recipe editor on the phone, by the rules Android's database applies. */
class RecipeEditsTest {

    private val units = listOf(
        BackupUnit("cup", "cup", "cups", "cup", Dimension.VOLUME, 236.588, "ml", UnitSystem.US, true),
        BackupUnit("tsp", "teaspoon", "teaspoons", "tsp", Dimension.VOLUME, 4.929, "ml", UnitSystem.US, true),
        BackupUnit("g", "gram", "grams", "g", Dimension.WEIGHT, 1.0, "g", UnitSystem.METRIC, true),
        BackupUnit("each", "", "", "", Dimension.COUNT, null, null, null, true),
        BackupUnit("clove", "clove", "cloves", "clove", Dimension.COUNT, null, null, null, true),
    )
    private val catalog = UnitCatalog(units.map { UnitDef(it.id, it.singular, it.plural, it.abbr, it.dimension, it.toBase, it.system, it.isBuiltIn) })

    private val data = BackupFile(
        BackupCodec.FORMAT, BackupCodec.SCHEMA_VERSION, 0,
        BackupSettings("MONDAY", listOf(MealSlot.DINNER), "US", "SYSTEM", 6.0),
        categories = listOf(BackupCategory("dinner", "Dinner", 2), BackupCategory("breakfast", "Breakfast", 1)),
        units = units,
        tags = listOf(BackupTag("t1", "Weeknight")),
        ingredients = listOf(BackupIngredient("beans", "Black beans", "black bean", defaultAisleId = "canned")),
        recipes = listOf(BackupRecipe(id = "soup", name = "Soup", isFavorite = true, createdAt = 5, updatedAt = 5)),
        recipeTags = listOf(BackupRecipeTag("soup", "t1")),
        recipeIngredients = listOf(BackupRecipeIngredient("s1", "soup", 0, 1.0, "cup", "beans")),
    )

    private var next = 0
    private val makeId = { "id${++next}" }

    private fun save(file: BackupFile, form: RecipeForm, now: Long = 100): Pair<BackupFile, String> {
        val recipe = (form.validate(catalog) as RecipeFormResult.Valid).recipe
        return Edits.saveRecipe(file, recipe, now, makeId)!!
    }

    private val chili = RecipeForm(
        name = "  Chili ",
        categoryId = "dinner",
        servings = "6",
        tags = "weeknight, Spicy, spicy",
        ingredients = listOf(
            IngredientRowForm(quantity = "2", unitId = "cup", name = "Black Beans", prep = "rinsed"),
            IngredientRowForm(),
            IngredientRowForm(quantity = "1 1/2", unitId = "tsp", name = "Cumin", prep = " "),
        ),
        directions = listOf(DirectionForm(text = "Simmer."), DirectionForm(text = "  ")),
    )

    @Test
    fun a_new_recipe_reuses_ingredients_and_tags_and_adds_the_new_ones() {
        val (saved, id) = save(data, chili)
        val recipe = saved.recipes.single { it.id == id }
        assertEquals("Chili", recipe.name)
        assertEquals("dinner", recipe.categoryId)
        assertEquals(6, recipe.servings)
        assertTrue(recipe.isComplete)
        assertEquals("""["Simmer."]""", recipe.directionsJson)
        assertEquals(100, recipe.createdAt)
        val rows = saved.recipeIngredients.filter { it.recipeId == id }
        assertEquals(listOf("beans", saved.ingredients.single { it.name == "Cumin" }.id), rows.map { it.ingredientId }, "same normalized name, same ingredient")
        assertEquals(listOf(2.0, 1.5), rows.map { it.quantity })
        assertEquals(listOf("rinsed", null), rows.map { it.prep })
        assertEquals(listOf(0, 1), rows.map { it.sortOrder })
        assertEquals("cumin", saved.ingredients.single { it.name == "Cumin" }.normalizedName)
        val tags = saved.recipeTags.filter { it.recipeId == id }.map { ref -> saved.tags.single { it.id == ref.tagId }.name }
        assertEquals(listOf("Weeknight", "Spicy"), tags, "matched regardless of case, no duplicates")
        assertEquals(2, saved.tags.size)
        assertEquals(data.recipes + recipe, saved.recipes, "other recipes are untouched")
    }

    @Test
    fun editing_keeps_the_id_creation_time_and_favorite_and_replaces_the_rows() {
        val form = Views.recipeForEditing(data, "soup")!!.toForm()
        assertEquals("1", form.ingredients.single().quantity)
        val (saved, id) = save(data, form.copy(name = "Bean soup", tags = "", ingredients = listOf(IngredientRowForm(name = "Broth"))), now = 200)
        assertEquals("soup", id)
        val recipe = saved.recipes.single()
        assertEquals(listOf("Bean soup", "5", "200", "true"), listOf(recipe.name, recipe.createdAt.toString(), recipe.updatedAt.toString(), recipe.isFavorite.toString()))
        assertFalse(recipe.isComplete, "no steps yet")
        assertEquals(listOf("Broth"), saved.recipeIngredients.map { row -> saved.ingredients.single { it.id == row.ingredientId }.name })
        assertTrue(saved.recipeTags.isEmpty())
        assertEquals(data.ingredients.single(), saved.ingredients.first(), "the catalog keeps what is no longer used")
    }

    @Test
    fun opening_and_saving_without_changes_keeps_the_recipe_the_same() {
        val (first, id) = save(data, chili)
        val (again, _) = save(first, Views.recipeForEditing(first, id)!!.toForm(), now = 300)
        fun content(file: BackupFile) = Triple(
            file.recipes.map { it.copy(updatedAt = 0) },
            file.recipeIngredients.map { it.copy(id = "") },
            Pair(file.recipeTags, file.ingredients + file.tags.map { BackupIngredient(it.id, it.name, "") }),
        )
        assertEquals(content(first), content(again))
    }

    @Test
    fun a_blank_name_is_not_saved_and_unknown_units_and_categories_are_dropped() {
        val recipe = (chili.validate(catalog) as RecipeFormResult.Valid).recipe
        assertNull(Edits.saveRecipe(data, recipe.copy(name = " "), 100, makeId))
        val (saved, id) = Edits.saveRecipe(
            data.copy(units = data.units.filter { it.id != "tsp" }, categories = emptyList()),
            recipe, 100, makeId,
        )!!
        assertNull(saved.recipes.single { it.id == id }.categoryId)
        assertEquals(listOf("cup", null), saved.recipeIngredients.filter { it.recipeId == id }.map { it.unitId })
    }

    @Test
    fun the_unit_picker_and_categories_are_in_androids_order() {
        assertEquals(listOf("tsp", "cup", "g", "clove"), Views.pickerUnits(data).map { it.id }, "no plain count: that is 'No unit'")
        assertEquals(listOf("Breakfast", "Dinner"), Views.categories(data).map { it.second })
    }
}
