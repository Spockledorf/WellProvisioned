package com.spockledorf.wellprovisioned.domain.importer

import com.spockledorf.wellprovisioned.domain.SeedUnits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JsonLdRecipeParserTest {

    private val parser = JsonLdRecipeParser(SeedUnits.catalog)

    private fun page(json: String) = "<html><head><script type=\"application/ld+json\">$json</script></head></html>"

    @Test
    fun aSavedRecipePageBecomesADraft() {
        val html = checkNotNull(javaClass.getResource("/import/recipe_page.html")).readText()
        val form = checkNotNull(parser.parse(html, sourceUrl = "https://example.com/chili"))
        assertEquals("Weeknight Chili & Cornbread", form.name)
        assertEquals("6", form.servings)
        assertEquals("15", form.prepMinutes)
        assertEquals("65", form.cookMinutes)
        assertEquals("https://example.com/chili", form.sourceUrl)
        assertEquals(listOf("ground beef", "kidney beans", "chili powder", "Salt"), form.ingredients.map { it.name })
        assertEquals("can", form.ingredients[1].unitId)
        assertEquals("15 oz; rinsed", form.ingredients[1].prep)
        assertEquals(
            listOf("Brown the beef in a large pot.", "Add the beans and chili powder; simmer 1 hour.", "Season with salt & serve."),
            form.directions.map { it.text },
        )
    }

    @Test
    fun plainRecipeWithStringInstructions() {
        val form = checkNotNull(
            parser.parse(
                page(
                    """{"@type":"Recipe","name":"Toast","recipeYield":"Makes 2 slices","recipeIngredient":["2 slices bread"],""" +
                        """"recipeInstructions":"Toast the bread.\nButter it."}""",
                ),
                sourceUrl = null,
            ),
        )
        assertEquals("Toast", form.name)
        assertEquals("2", form.servings)
        assertEquals(listOf("Toast the bread.", "Butter it."), form.directions.map { it.text })
    }

    @Test
    fun aTopLevelArrayAndStepsAsStringsWork() {
        val form = checkNotNull(
            parser.parse(
                page("""[{"@type":"Person"},{"@type":"Recipe","name":"Ice","recipeYield":4,"recipeInstructions":["<p>Freeze water.</p>"]}]"""),
                sourceUrl = null,
            ),
        )
        assertEquals("Ice", form.name)
        assertEquals("4", form.servings)
        assertEquals("Freeze water.", form.directions.single().text)
    }

    @Test
    fun aPageWithoutARecipeOrWithBrokenJsonGivesNull() {
        assertNull(parser.parse("<html><body>No recipe here</body></html>", null))
        assertNull(parser.parse(page("""{"@type":"Article","name":"News"}"""), null))
        assertNull(parser.parse(page("""{ not json"""), null))
    }
}
