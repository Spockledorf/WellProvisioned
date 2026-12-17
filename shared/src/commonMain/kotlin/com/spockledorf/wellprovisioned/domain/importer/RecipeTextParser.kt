package com.spockledorf.wellprovisioned.domain.importer

import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity
import com.spockledorf.wellprovisioned.domain.quantity.QuantityParser
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.recipes.DirectionForm
import com.spockledorf.wellprovisioned.domain.recipes.IngredientRowForm
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm

/**
 * Turns pasted or shared recipe text into a draft for the editor (M9, works offline). The first
 * line is the name; "Ingredients", "Directions" (or Instructions, Method, Steps, Preparation)
 * and "Notes" headings split the rest. Without headings, lines that start with an amount are
 * ingredients and the others are steps.
 */
public class RecipeTextParser(units: UnitCatalog) {

    private val lines = IngredientLineParser(units)

    private enum class Section { NONE, INGREDIENTS, DIRECTIONS, NOTES }

    public fun parse(text: String): RecipeForm {
        val url = URL.find(text)?.value?.trimEnd('.', ',', ')', ']')
        var section = Section.NONE
        var sawHeading = false
        var name: String? = null
        var servings: String? = null
        val ingredients = mutableListOf<String>()
        val directions = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val loose = mutableListOf<String>()

        for (raw in text.lines()) {
            val line = raw.trim()
            // A shared link's line ("Look at this! https://…") is not part of the recipe.
            if (line.isEmpty() || (url != null && url in line)) continue
            val heading = headingOf(line)
            if (heading != null) {
                section = heading
                sawHeading = true
                continue
            }
            if (section == Section.NONE && servings == null) {
                SERVINGS.find(line)?.let {
                    servings = it.groupValues[1]
                    continue
                }
            }
            when (section) {
                Section.NONE -> if (name == null) name = line.trimStart('#', ' ') else loose += line
                Section.INGREDIENTS -> ingredients += line
                Section.DIRECTIONS -> directions += line
                Section.NOTES -> notes += line
            }
        }
        if (sawHeading) {
            notes.addAll(0, loose)
        } else {
            loose.forEach { if (startsWithAmount(it)) ingredients += it else directions += it }
        }

        val rows = ingredients.map(lines::parse)
        val steps = directions.map(::stripStepNumber).filter { it.isNotEmpty() }.map { DirectionForm(text = it) }
        return RecipeForm(
            name = name.orEmpty(),
            servings = servings.orEmpty(),
            ingredients = rows.ifEmpty { listOf(IngredientRowForm()) },
            directions = steps.ifEmpty { listOf(DirectionForm()) },
            notes = notes.joinToString("\n"),
            sourceUrl = url.orEmpty(),
        )
    }

    private fun headingOf(line: String): Section? {
        val word = HEADING.matchEntire(line)?.groupValues?.get(1)?.lowercase() ?: return null
        return when {
            word.startsWith("ingredient") -> Section.INGREDIENTS
            word.startsWith("note") -> Section.NOTES
            else -> Section.DIRECTIONS
        }
    }

    private fun startsWithAmount(line: String): Boolean {
        val first = IngredientLineParser.tidy(line).substringBefore(' ')
        return QuantityParser.parse(first) is ParsedQuantity.Amount
    }

    private fun stripStepNumber(line: String): String =
        line.replace(BULLET, "").replace(STEP_NUMBER, "").trim()

    private companion object {
        val URL = Regex("""https?://\S+""")
        val HEADING = Regex(
            """^#*\s*(ingredients?|directions|instructions|method|steps|preparation|notes?)\s*:?\s*$""",
            RegexOption.IGNORE_CASE,
        )
        val SERVINGS = Regex("""^(?:serves|servings|yield|yields|makes)\s*:?\s*(\d+)""", RegexOption.IGNORE_CASE)
        val BULLET = Regex("""^[-*•·▢□☐◦‣–—]+\s*""")
        val STEP_NUMBER = Regex("""^(?:step\s*)?\d+\s*[.):]\s*|^step\s*\d+\s*""", RegexOption.IGNORE_CASE)
    }
}
