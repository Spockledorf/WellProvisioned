package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.aggregator
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.formatted
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingFixtures.need
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules from the spec that the worked examples do not pin down. */
class ShoppingListAggregatorTest {

    private fun lines(vararg needs: IngredientNeed, preferMetric: Boolean = false): List<String> =
        aggregator(preferMetric).aggregate(needs.toList()).single().formatted()

    @Test
    fun volumeLadderBoundaries() {
        assertEquals(listOf("2 3/4 tsp"), lines(need("Salt", 2.75, "tsp")))
        assertEquals(listOf("3 tbsp"), lines(need("Salt", 9.0, "tsp")))
        assertEquals(listOf("1/4 cup"), lines(need("Oil", 4.0, "tbsp")))
        assertEquals(listOf("3 3/4 tbsp"), lines(need("Oil", 3.75, "tbsp")))
    }

    @Test
    fun weightLadderBoundaries() {
        assertEquals(listOf("15 oz"), lines(need("Butter", 15.0, "oz")))
        assertEquals(listOf("1 1/2 lb"), lines(need("Butter", 24.0, "oz")))
    }

    @Test
    fun fluidOuncesJoinTheVolumeLadder() =
        assertEquals(listOf("1 cup"), lines(need("Milk", 8.0, "floz")))

    @Test
    fun mixedUsAndMetricShowsUs() =
        assertEquals(listOf("1 1/4 cups"), lines(need("Milk", 1.0, "cup"), need("Milk", 59.147, "ml")))

    @Test
    fun metricPreferenceConvertsUsAmounts() {
        // Converted amounts round to kitchen steps (spec section 4); 2 cups is 473.18 ml.
        assertEquals(listOf("475 ml"), lines(need("Milk", 2.0, "cup"), preferMetric = true))
        assertEquals(listOf("1.8 kg"), lines(need("Flour", 4.0, "lb"), preferMetric = true))
        assertEquals(listOf("30 ml"), lines(need("Oil", 2.0, "tbsp"), preferMetric = true))
        assertEquals(listOf("2.5 ml"), lines(need("Salt", 0.5, "tsp"), preferMetric = true))
        assertEquals(listOf("0.5 ml"), lines(need("Salt", 0.0625, "tsp"), preferMetric = true))
    }

    @Test
    fun amountsWrittenInMetricAreNotRounded() {
        assertEquals(listOf("473 ml"), lines(need("Milk", 473.0, "ml"), preferMetric = true))
        assertEquals(listOf("1.23 kg"), lines(need("Flour", 1234.0, "g"), preferMetric = true))
    }

    @Test
    fun metricLadderBoundaries() {
        assertEquals(listOf("990 ml"), lines(need("Milk", 990.0, "ml")))
        // Within the spec's 0.5% epsilon of 1 l, so it moves up the ladder.
        assertEquals(listOf("1 l"), lines(need("Milk", 999.0, "ml")))
        assertEquals(listOf("1 l"), lines(need("Milk", 1000.0, "ml")))
        assertEquals(listOf("1.5 kg"), lines(need("Flour", 1500.0, "g")))
    }

    @Test
    fun unfriendlyWithNoSmallerUnitShowsTwoDecimals() {
        // 0.1 tsp: not friendly, and nothing is smaller than tsp.
        assertEquals(listOf("0.1 tsp"), lines(need("Saffron", 0.1, "tsp")))
        // 0.1 tbsp is 0.3 tsp: under 3 tsp, so the ladder shows tsp, and 0.3 is not friendly.
        assertEquals(listOf("0.3 tsp"), lines(need("Saffron", 0.1, "tbsp")))
    }

    @Test
    fun unfriendlyCupsDropToFriendlyTablespoons() {
        // 0.43 cup is not friendly, but 6.88 tbsp is within 2% of 6 7/8. The written rules win.
        assertEquals(listOf("6 7/8 tbsp"), lines(need("Oil", 0.43, "cup")))
    }

    @Test
    fun countUnitsOnlyCombineWithTheIdenticalUnit() =
        assertEquals(
            listOf("2 cans", "1 box"),
            lines(need("Tomato", 1.0, "can"), need("Tomato", 1.0, "box"), need("Tomato", 1.0, "can")),
        )

    @Test
    fun lineOrderIsNoUnitSizeCountVolumeWeight() =
        assertEquals(
            listOf("2", "1 medium", "1 clove", "1 cup", "4 oz"),
            lines(
                need("Thing", 4.0, "oz"),
                need("Thing", 1.0, "cup"),
                need("Thing", 1.0, "clove"),
                need("Thing", 1.0, "medium"),
                need("Thing", 2.0, null),
            ),
        )

    @Test
    fun eachIsTheSameAsNoUnit() = assertEquals(listOf("3"), lines(need("Egg", 1.0, null), need("Egg", 2.0, "each")))

    @Test
    fun ingredientsAreGroupedByNormalizedName() {
        val result = aggregator().aggregate(
            listOf(need("Eggs", 2.0, null), need("egg", 1.0, null), need("Milk", 1.0, "cup")),
        )
        assertEquals(listOf("egg", "milk"), result.map { it.ingredientKey })
        assertEquals("Eggs", result.first().displayName)
        assertEquals(listOf("3"), result.first().formatted())
    }

    @Test
    fun resultIsSortedByDisplayName() {
        val result = aggregator().aggregate(
            listOf(need("salt", 1.0, "tsp"), need("Basil", 1.0, "tsp"), need("garlic", 1.0, "clove")),
        )
        assertEquals(listOf("Basil", "garlic", "salt"), result.map { it.displayName })
    }

    @Test
    fun excludedNeedIsDroppedButOthersForTheSameKeyStay() {
        val item = aggregator().aggregate(
            listOf(need("Water", 1.0, "cup", exclude = true), need("Water", 1.0, "cup")),
        ).single()
        assertEquals(listOf("1 cup"), item.formatted())
    }

    @Test
    fun nonPositiveOrNonFiniteQuantitiesAreIgnored() {
        val item = aggregator().aggregate(
            listOf(need("Salt", 0.0, "tsp"), need("Salt", -1.0, "tsp"), need("Salt", Double.NaN, "tsp"), need("Salt", 1.0, "tsp")),
        ).single()
        assertEquals(listOf("1 tsp"), item.formatted())
    }

    @Test
    fun emptyInputGivesEmptyList() = assertTrue(aggregator().aggregate(emptyList()).isEmpty())

    @Test
    fun missingLadderUnitsFallBackToTheFirstInputUnit() {
        val pint = UnitDef("pint", "pint", "pints", "pint", Dimension.VOLUME, toBase = 473.176)
        val gill = UnitDef("gill", "gill", "gills", "gill", Dimension.VOLUME, toBase = 118.294)
        val item = ShoppingListAggregator(UnitCatalog(listOf(pint, gill))).aggregate(
            listOf(
                IngredientNeed("cream", "Cream", 1.0, pint, "r", false),
                IngredientNeed("cream", "Cream", 2.0, gill, "r", false),
            ),
        ).single()
        assertEquals(listOf("1 1/2 pints"), item.formatted())
    }

    @Test
    fun volumeUnitWithoutAFactorOnlyCombinesWithItself() {
        val dash = UnitDef("dash", "dash", "dashes", "dash", Dimension.VOLUME, toBase = null)
        val item = ShoppingListAggregator(UnitCatalog(listOf(dash))).aggregate(
            listOf(
                IngredientNeed("hot sauce", "Hot sauce", 1.0, dash, "r", false),
                IngredientNeed("hot sauce", "Hot sauce", 2.0, dash, "r", false),
            ),
        ).single()
        assertEquals(listOf("3 dashes"), item.formatted())
    }
}
