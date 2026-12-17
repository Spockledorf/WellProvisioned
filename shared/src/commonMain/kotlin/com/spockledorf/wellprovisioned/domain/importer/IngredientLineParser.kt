package com.spockledorf.wellprovisioned.domain.importer

import com.spockledorf.wellprovisioned.domain.quantity.ParsedQuantity
import com.spockledorf.wellprovisioned.domain.quantity.QuantityParser
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.recipes.IngredientRowForm

/**
 * Turns an ingredient line from another recipe ("1 1/2 cups flour, sifted") into an editor row:
 * amount as text, a known unit, a name, and prep (after the first comma, plus anything in
 * parentheses). Lines it cannot read keep their text as the name, for the user to review.
 */
public class IngredientLineParser(units: UnitCatalog) {

    private val unitWords: Map<String, String>
    private val exactWords: Map<String, String>

    init {
        val known = units.all.filterNot { it.isPlainCount }.map { it.id }.toSet()
        val words = HashMap<String, String>()
        units.all.filterNot { it.isPlainCount }.forEach { unit ->
            listOf(unit.id, unit.singular, unit.plural, unit.abbr).forEach { words[it.lowercase()] = unit.id }
        }
        ALIASES.forEach { (word, id) -> if (id in known && word !in words) words[word] = id }
        unitWords = words
        exactWords = EXACT.filterValues { it in known }
    }

    public fun parse(line: String): IngredientRowForm {
        var text = tidy(line)
        val notes = mutableListOf<String>()
        PARENTHESES.findAll(text).forEach { match -> match.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let(notes::add) }
        text = text.replace(PARENTHESES, " ").replace(SPACES, " ").trim()

        val tokens = text.split(' ').filter { it.isNotEmpty() }
        var index = 0
        var quantity = ""
        var rangeText: String? = null

        // A range ("2-3", "1 to 2") keeps the larger amount and notes the range.
        if (tokens.size >= 3 && tokens[1] in RANGE_WORDS && amount(tokens[0]) != null && amount(tokens[2]) != null) {
            val low = amount(tokens[0])!!
            val high = amount(tokens[2])!!
            quantity = if (high >= low) tokens[2] else tokens[0]
            rangeText = if (tokens[1] == "to") "${tokens[0]} to ${tokens[2]}" else "${tokens[0]}-${tokens[2]}"
            index = 3
        } else if (tokens.size >= 2 && '/' in tokens[1] && amount("${tokens[0]} ${tokens[1]}") != null) {
            quantity = "${tokens[0]} ${tokens[1]}"
            index = 2
        } else if (tokens.isNotEmpty() && amount(tokens[0]) != null) {
            quantity = tokens[0]
            index = 1
        }

        var unitId: String? = null
        if (quantity.isNotEmpty() && index < tokens.size) {
            val (id, used) = unitAt(tokens, index)
            // A unit needs a name after it ("2 cans" is two of something called cans).
            val rest = tokens.drop(index + used).dropWhile { it.equals("of", ignoreCase = true) }
            if (id != null && rest.isNotEmpty()) {
                if (rangeText != null) rangeText += " " + tokens.subList(index, index + used).joinToString(" ")
                unitId = id
                index += used
                while (index < tokens.size && tokens[index].equals("of", ignoreCase = true)) index++
            }
        }

        val rest = tokens.drop(index).joinToString(" ")
        val comma = rest.indexOf(',')
        val name = (if (comma >= 0) rest.substring(0, comma) else rest).trim().trimEnd('.', ';', ':')
        val afterComma = if (comma >= 0) rest.substring(comma + 1).trim().trimEnd('.') else ""
        val prep = listOfNotNull(rangeText) + notes + listOf(afterComma).filter { it.isNotEmpty() }
        if (name.isEmpty()) return IngredientRowForm(name = line.trim())
        return IngredientRowForm(quantity = quantity, unitId = unitId, name = name, prep = prep.joinToString("; "))
    }

    /** The unit at [index] and how many tokens it takes ("fl oz" takes two). */
    private fun unitAt(tokens: List<String>, index: Int): Pair<String?, Int> {
        if (index + 1 < tokens.size) {
            val two = "${clean(tokens[index])} ${clean(tokens[index + 1])}".lowercase()
            unitWords[two]?.let { return it to 2 }
        }
        val word = clean(tokens[index])
        exactWords[word]?.let { return it to 1 }
        return unitWords[word.lowercase()] to 1
    }

    private fun clean(token: String) = token.trimEnd('.', ',')

    private fun amount(text: String): Double? = (QuantityParser.parse(text) as? ParsedQuantity.Amount)?.value

    internal companion object {
        private val PARENTHESES = Regex("""\(([^)]*)\)""")
        private val SPACES = Regex("""\s+""")
        private val BULLET = Regex("""^(?:[-*•·▢□☐◦‣–—]+)\s*""")
        private val DIGIT_LETTER = Regex("""(\d)([A-Za-z])""")
        private val DASH_RANGE = Regex("""(\d)\s*[-–]\s*(\d)""")
        private val RANGE_WORDS = setOf("-", "to")

        private val UNICODE_FRACTIONS = mapOf(
            '½' to "1/2", '⅓' to "1/3", '⅔' to "2/3", '¼' to "1/4", '¾' to "3/4",
            '⅕' to "1/5", '⅖' to "2/5", '⅗' to "3/5", '⅘' to "4/5", '⅙' to "1/6",
            '⅚' to "5/6", '⅛' to "1/8", '⅜' to "3/8", '⅝' to "5/8", '⅞' to "7/8",
        )

        /** Case matters: T is a tablespoon, t a teaspoon. */
        private val EXACT = mapOf("T" to "tbsp", "Tb" to "tbsp", "t" to "tsp", "C" to "cup", "c" to "cup")

        private val ALIASES = mapOf(
            "tbs" to "tbsp", "tbl" to "tbsp", "tbsps" to "tbsp", "tablespoons" to "tbsp",
            "tsps" to "tsp", "teaspoons" to "tsp",
            "lbs" to "lb", "pounds" to "lb", "ozs" to "oz", "ounces" to "oz",
            "gr" to "g", "grams" to "g", "gram" to "g", "kilos" to "kg", "kgs" to "kg",
            "mls" to "ml", "millilitre" to "ml", "millilitres" to "ml", "litre" to "l", "litres" to "l",
            "fl. oz" to "floz", "fluid ounce" to "floz", "fluid ounces" to "floz",
            "packages" to "pkg", "pkgs" to "pkg", "packet" to "pkg", "packets" to "pkg",
        )

        /** Bullets off, unicode fractions spelled out, "250ml" split, "2-3" spaced. */
        internal fun tidy(line: String): String {
            val spelled = buildString {
                line.replace('⁄', '/').forEach { c ->
                    val fraction = UNICODE_FRACTIONS[c]
                    if (fraction != null) append(' ').append(fraction).append(' ') else append(c)
                }
            }
            return spelled.trim()
                .replace(BULLET, "")
                .replace(DIGIT_LETTER, "$1 $2")
                .replace(DASH_RANGE, "$1 - $2")
                .replace(SPACES, " ")
                .trim()
        }
    }
}
