package com.spockledorf.wellprovisioned.ui.shop

import androidx.annotation.StringRes
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** M8: prices on checked items, the cart bar with estimated tax, and adding straight to the cart. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
// Robolectric's default size (en-US, so dollars): dialogs with text fields settle there (see PantryFlowTest).
@Config(application = HiltTestApplication::class)
class CartFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var shopping: ShoppingListRepository
    @Inject lateinit var referenceData: ReferenceDataRepository

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    /** The dialog opens after a database lookup (the last price), so wait for the field. */
    private fun field(label: String): SemanticsNodeInteraction {
        waitFor(hasSetTextAction() and hasText(label))
        return compose.onNode(hasSetTextAction() and hasText(label))
    }

    private fun save() = compose.onNode(hasText(text(R.string.cart_save)) and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

    private fun item(name: String, key: String, vararg lines: QuantityLine) =
        ShoppingItem(id = key, listId = "l", key = key, displayName = name, lines = lines.toList())

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            sampleData.load(WeekStart.Today.weekContaining(LocalDate.now()).start)
            val lb = referenceData.unitCatalog().byId("lb")
            val today = LocalDate.now()
            shopping.replaceList(
                ShoppingList("l", today, today.plusDays(6), generatedAt = Long.MAX_VALUE / 2),
                listOf(item("Milk", "milk"), item("Coffee", "coffee"), item("Apples", "apple", QuantityLine(1.6, lb))),
            )
        }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
        waitFor(hasText(text(R.string.nav_shop)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_shop)) and isSelectable()).performClick()
        waitFor(hasText("Apples"))
    }

    /** Rows below the fold are not composed until the list scrolls to them. */
    private fun scrollTo(tag: String) = compose.onNodeWithTag(ShopTags.LIST).performScrollToNode(hasTestTag(tag))

    private fun priced(key: String) = runBlocking { shopping.items("l").first { it.key == key }.price }

    @Test
    fun threeCheckedItemsOneByWeightGiveTheSubtotalTaxAndTotal() {
        listOf("milk", "coffee", "apple").forEach {
            scrollTo(ShopTags.item(it))
            compose.onNodeWithTag(ShopTags.item(it)).performClick()
            // The list re-sorts and the cart bar appears as each check is saved: wait until the
            // screen shows it, so the next tap does not land on a row that is still moving.
            compose.eventually { runBlocking { shopping.items("l") }.first { item -> item.key == it }.status == ShoppingStatus.BOUGHT }
            waitFor(hasTestTag(ShopTags.price(it)))
            compose.waitForIdle()
        }
        waitFor(hasTestTag(ShopTags.CART))
        waitFor(hasText(compose.activity.resources.getQuantityString(R.plurals.cart_unpriced, 3, 3)))

        scrollTo(ShopTags.price("milk"))
        compose.onNodeWithTag(ShopTags.price("milk")).performClick()
        field(text(R.string.cart_total_price)).performTextReplacement("abc")
        save()
        compose.onNodeWithText(text(R.string.cart_price_invalid)).assertExists()
        field(text(R.string.cart_total_price)).performTextReplacement("2.50")
        save()
        compose.eventually { priced("milk") == Price.Total(250) }

        scrollTo(ShopTags.price("coffee"))
        compose.onNodeWithTag(ShopTags.price("coffee")).performClick()
        field(text(R.string.cart_total_price)).performTextReplacement("$4.99")
        save()
        compose.eventually { priced("coffee") == Price.Total(499) }

        // By weight: the amount starts from the list (1.6 lb).
        scrollTo(ShopTags.price("apple"))
        compose.onNodeWithTag(ShopTags.price("apple")).performClick()
        // Like field(): the dialog appears only after the last-price lookup, so wait for it.
        waitFor(hasText(text(R.string.cart_mode_per_unit)))
        compose.onNodeWithText(text(R.string.cart_mode_per_unit)).performClick()
        field(text(R.string.cart_unit_price)).performTextReplacement("3.49")
        field(text(R.string.cart_amount_bought)).assertExists()
        compose.onNode(hasSetTextAction() and hasText("1.6")).assertExists()
        save()
        compose.eventually { (priced("apple") as? Price.PerUnit)?.unitCents == 349L }

        // 2.50 + 4.99 + 3.49 x 1.6 (5.58) = 13.07; 6% = 0.78; total 13.85.
        waitFor(hasText("$13.07"))
        compose.onNodeWithText(text(R.string.cart_tax, "6")).assertExists()
        compose.onNodeWithText("$0.78").assertExists()
        compose.onNodeWithText("$13.85").assertExists()
        compose.onNodeWithContentDescription(text(R.string.cart_price_for, "Apples", "$3.49/lb × 1.6 = $5.58")).assertExists()
    }

    @Test
    fun addingStraightToTheCartRemembersThePrice() {
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.cart_add_menu)).performClick()
        field(text(R.string.cart_name)).performTextReplacement("Paper towels")
        field(text(R.string.cart_total_price)).performTextReplacement("8.99")
        save()
        compose.eventually {
            runBlocking { shopping.items("l") }.any { it.displayName == "Paper towels" && it.status == ShoppingStatus.BOUGHT }
        }
        waitFor(hasText("$8.99") and hasAnyAncestor(hasTestTag(ShopTags.CART)))
        assertEquals(Price.Total(899), runBlocking { shopping.lastPrice("paper towels") })

        // Pricing it again starts from the last price.
        val towels = ShopTags.price(runBlocking { shopping.items("l") }.first { it.displayName == "Paper towels" }.key)
        scrollTo(towels)
        compose.onNodeWithTag(towels).performClick()
        compose.onNode(hasSetTextAction() and hasText("8.99")).assertExists()
    }
}
