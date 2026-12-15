package com.spockledorf.wellprovisioned.domain.shopping

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class IngredientNamesTest {

    private fun assertKey(expected: String, name: String) =
        assertEquals("'$name'", expected, IngredientNames.normalize(name))

    @Test
    fun lowercaseTrimAndCollapseWhitespace() {
        assertKey("red onion", "  Red   Onion ")
        assertKey("baking powder", "Baking\tPowder")
    }

    @Test
    fun punctuationIsRemoved() {
        assertKey("kids cereal", "Kid's cereal")
        assertKey("salt pepper", "Salt, pepper.")
        assertKey("half and half", "Half-and-half")
        assertKey("pb j", "PB&J")
    }

    @Test
    fun specExamplesOfSingularization() {
        assertKey("egg", "Eggs")
        assertKey("tomato", "Tomatoes")
        assertKey("berry", "Berries")
    }

    @Test
    fun onlyTheLastWordIsSingularized() {
        assertKey("cherry tomato", "Cherry tomatoes")
        assertKey("mushroom", "Mushrooms")
        assertKey("green bean", "Green beans")
    }

    @Test
    fun esAfterSibilants() {
        assertKey("peach", "Peaches")
        assertKey("radish", "Radishes")
        assertKey("box", "Boxes")
    }

    @Test
    fun wordsEndingInSsOrUsAreLeftAlone() {
        assertKey("swiss", "Swiss")
        assertKey("hummus", "Hummus")
        assertKey("couscous", "Couscous")
        assertKey("asparagus", "Asparagus")
        assertKey("watercress", "Watercress")
    }

    @Test
    fun exceptions() {
        assertKey("molasses", "Molasses")
        assertKey("cookie", "Cookies")
        assertKey("brownie", "Brownies")
        assertKey("leaf", "Leaves")
        assertKey("loaf", "Loaves")
    }

    @Test
    fun alreadySingularIsUnchanged() {
        assertKey("garlic", "Garlic")
        assertKey("salt", "Salt")
        assertKey("spinach", "Spinach")
        assertKey("feta cheese", "Feta cheese")
        assertKey("olive", "Olives")
    }

    @Test
    fun singularAndPluralMatch() {
        assertEquals(IngredientNames.normalize("Egg"), IngredientNames.normalize("eggs"))
        assertEquals(IngredientNames.normalize("Clove"), IngredientNames.normalize("CLOVES"))
    }

    @Test
    fun noFuzzyMatching() {
        assertNotEquals(IngredientNames.normalize("Olive or canola oil"), IngredientNames.normalize("Oil"))
        assertNotEquals(IngredientNames.normalize("Scallions"), IngredientNames.normalize("Green onions"))
    }

    @Test
    fun blankAndPunctuationOnly() {
        assertKey("", "   ")
        assertKey("", "!!!")
    }
}
