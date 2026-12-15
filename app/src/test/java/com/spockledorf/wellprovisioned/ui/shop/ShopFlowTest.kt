package com.spockledorf.wellprovisioned.ui.shop

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.eventually
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Shop tab end to end: sample week loaded, list made from the UI, then edited. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
class ShopFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject
    lateinit var sampleData: SampleDataLoader

    @Inject
    lateinit var shopping: ShoppingListRepository

    private fun text(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    private fun plural(@PluralsRes id: Int, count: Int): String =
        compose.activity.resources.getQuantityString(id, count, count)

    @Before
    fun setUp() {
        hilt.inject()
        // The week is rolling by default, so the sample week starts today.
        runBlocking { sampleData.load(LocalDate.now()) }
        compose.setContent { WellProvisionedTheme { WellProvisionedAppShell() } }
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun list() = compose.onNode(hasTestTag(ShopTags.LIST))

    private fun row(name: String) = hasTestTag(ShopTags.item(name.lowercase()))

    private fun openShopAndMakeList() {
        compose.onNode(hasText(text(R.string.nav_shop)) and isSelectable()).performClick()
        waitFor(hasText(text(R.string.shop_empty_title)))
        compose.onNode(hasText(text(R.string.shop_make_list)) and hasClickAction()).performClick()
        waitFor(hasTestTag(ShopTags.LIST))
        waitFor(hasText("Milk"))
    }

    /** Opens an item's menu and picks [choice]; the menu is a popup that shows a frame later. */
    private fun openItemMenu(name: String, choice: String) {
        list().performScrollToNode(hasContentDescription(text(R.string.shop_item_options, name)))
        compose.onNodeWithContentDescription(text(R.string.shop_item_options, name)).performClick()
        waitFor(hasText(choice))
        compose.onAllNodesWithText(choice).onLast().performScrollTo().performClick()
    }

    private suspend fun items(): Map<String, ShoppingItem> =
        shopping.items(shopping.observeCurrentList().first()!!.id).associateBy { it.displayName }

    @Test
    fun makeTheSampleWeekListAndCheckThingsOff() {
        openShopAndMakeList()
        // Aisles in store order, items with combined amounts.
        compose.onNodeWithText("Dairy & Eggs").assertExists()
        compose.onNode(row("Milk") and hasText("1 cup")).assertExists()
        list().performScrollToNode(hasText("Oils, Sauces & Condiments"))
        waitFor(hasText(plural(R.plurals.shop_left, 7), substring = true))

        list().performScrollToNode(row("Milk"))
        compose.onNode(row("Milk")).performClick()
        waitFor(hasText(plural(R.plurals.shop_left, 6), substring = true))
        compose.onNode(row("Milk")).assertIsOn()
        assertEquals(ShoppingStatus.BOUGHT, runBlocking { items() }.getValue("Milk").status)

        // Clear checked, then undo.
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.shop_clear_checked)).performClick()
        waitFor(hasText(plural(R.plurals.shop_cleared, 1)))
        assertTrue("Milk" !in runBlocking { items() })
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { runBlocking { items() }["Milk"]?.status == ShoppingStatus.BOUGHT }
        waitFor(row("Milk"))
        compose.onNode(row("Milk")).assertIsOn()
    }

    @Test
    fun manualItemsHaveItAtHomeAndDelete() {
        openShopAndMakeList()
        compose.onNode(hasTestTag(ShopTags.ADD_FIELD)).performTextInput("Paper towels")
        compose.onNode(hasTestTag(ShopTags.ADD_FIELD)).performImeAction()
        compose.eventually { "Paper towels" in runBlocking { items() } }
        val towels = runBlocking { items() }.getValue("Paper towels")
        assertTrue(towels.isManual)
        list().performScrollToNode(hasText(text(R.string.shop_other_aisle)))

        // "I have it at home" moves Salt to the collapsed "Already have" section.
        list().performScrollToNode(row("Salt"))
        openItemMenu("Salt", text(R.string.shop_have_it))
        compose.eventually { runBlocking { items() }["Salt"]?.status == ShoppingStatus.HAVE_AT_HOME }
        list().performScrollToNode(hasText(text(R.string.shop_already_have, 1)))
        // Last on the list, so the snackbar may cover it: use the click action, as TalkBack would.
        compose.onNodeWithText(text(R.string.shop_already_have, 1)).performSemanticsAction(SemanticsActions.OnClick)
        list().performScrollToNode(row("Salt"))

        // Delete, then undo.
        list().performScrollToNode(row("Oil"))
        openItemMenu("Oil", text(R.string.shop_delete))
        waitFor(hasText(text(R.string.shop_removed, "Oil")))
        assertTrue("Oil" !in runBlocking { items() })
        compose.onNodeWithText(text(R.string.action_undo)).performClick()
        compose.eventually { runBlocking { items() }["Oil"]?.status == ShoppingStatus.NEED }
        waitFor(row("Oil"))
        compose.onNode(row("Oil")).assertIsOff()
    }

    @Test
    fun planMenuMakesTheListAndOpensShop() {
        waitFor(hasTestTag("plan"))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.plan_make_shopping_list)).performClick()
        waitFor(hasTestTag(ShopTags.LIST))
        waitFor(hasText("Milk"))
        compose.onNode(hasText(text(R.string.nav_shop)) and isSelectable()).assertExists()
        assertEquals(7, runBlocking { items() }.size)
    }
}
