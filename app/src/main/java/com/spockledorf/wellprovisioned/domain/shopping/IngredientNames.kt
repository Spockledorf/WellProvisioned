package com.spockledorf.wellprovisioned.domain.shopping

import java.util.Locale

/**
 * Ingredient identity: the normalized name is the key that decides which ingredients combine.
 *
 * Lowercase, apostrophes removed, other punctuation turned into spaces, whitespace collapsed and
 * trimmed, then a light singularization of the last word only. No fuzzy matching: "Olive or canola
 * oil" and "Oil" stay different ingredients.
 */
public object IngredientNames {

    /** Plurals the suffix rules would get wrong. */
    private val IRREGULAR: Map<String, String> = mapOf(
        "cookies" to "cookie",
        "brownies" to "brownie",
        "veggies" to "veggie",
        "smoothies" to "smoothie",
        "leaves" to "leaf",
        "loaves" to "loaf",
        "halves" to "half",
    )

    /** Words that end in "s" but are not plurals. */
    private val INVARIANT: Set<String> = setOf(
        "molasses", "grits", "series", "species",
    )

    private val WHITESPACE = Regex("""\s+""")

    public fun normalize(name: String): String {
        val cleaned = buildString {
            name.lowercase(Locale.ROOT).forEach { c ->
                when {
                    c == '\'' || c == '’' -> Unit // "kid's" -> "kids"
                    c.isLetterOrDigit() -> append(c)
                    else -> append(' ')
                }
            }
        }
        val words = cleaned.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        return (words.dropLast(1) + singularize(words.last())).joinToString(" ")
    }

    private fun singularize(word: String): String {
        IRREGULAR[word]?.let { return it }
        return when {
            word.length <= 3 || word in INVARIANT -> word
            word.endsWith("ss") || word.endsWith("us") -> word
            word.endsWith("ies") -> word.dropLast(3) + "y"
            word.endsWith("oes") -> word.dropLast(2)
            SIBILANT_ES.any { word.endsWith(it) } -> word.dropLast(2)
            word.endsWith("s") -> word.dropLast(1)
            else -> word
        }
    }

    private val SIBILANT_ES = listOf("sses", "ches", "shes", "xes", "zes")
}
