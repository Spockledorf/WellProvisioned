package com.spockledorf.wellprovisioned.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.spockledorf.wellprovisioned.HiltTestActivity
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.data.seed.SampleDataLoader
import com.spockledorf.wellprovisioned.data.shopping.ShoppingListGenerator
import com.spockledorf.wellprovisioned.data.sync.FakeGistApi
import com.spockledorf.wellprovisioned.data.sync.SyncManager
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.plan.WeekStart
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.ui.navigation.WellProvisionedAppShell
import com.spockledorf.wellprovisioned.ui.plan.PlanTags
import com.spockledorf.wellprovisioned.ui.recipes.AddToPlanTags
import com.spockledorf.wellprovisioned.ui.recipes.CookModeTags
import com.spockledorf.wellprovisioned.ui.recipes.CookTags
import com.spockledorf.wellprovisioned.ui.settings.SyncTags
import com.spockledorf.wellprovisioned.ui.shop.ShopTags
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

/**
 * Walks every screen with the sample data loaded and checks what TalkBack and touch users meet:
 * everything tappable has a spoken label and a touch target of at least 48dp. Runs at the normal
 * font size and at 200%.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
class AccessibilityTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose: AndroidComposeTestRule<ActivityScenarioRule<HiltTestActivity>, HiltTestActivity> =
        createAndroidComposeRule<HiltTestActivity>()

    @Inject lateinit var sampleData: SampleDataLoader
    @Inject lateinit var generator: ShoppingListGenerator
    @Inject lateinit var pantry: PantryRepository
    @Inject lateinit var plan: MealPlanRepository
    @Inject lateinit var shopping: ShoppingListRepository
    @Inject lateinit var referenceData: ReferenceDataRepository
    @Inject lateinit var sync: SyncManager

    private val today = LocalDate.now()
    private val problems = mutableListOf<String>()

    private fun text(@StringRes id: Int): String = compose.activity.getString(id)

    @Before
    fun setUp() {
        hilt.inject()
        runBlocking {
            val week = WeekStart.Today.weekContaining(today)
            sampleData.load(week.start)
            generator.generate(week).getOrThrow()
        }
    }

    @Test
    fun everyScreenAtNormalFontSize() = walkAllScreens(fontScale = 1f)

    @Test
    fun everyScreenAtDoubleFontSize() = walkAllScreens(fontScale = 2f)

    private fun setShell(fontScale: Float) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                WellProvisionedTheme { WellProvisionedAppShell() }
            }
        }
    }

    private fun walkAllScreens(fontScale: Float) {
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_plan)) and isSelectable())
        check("Plan")

        // A planned recipe's line opens the recipe; its editor is behind the Edit button (M12).
        val dinner = runBlocking { plan.entries(today, today) }.first { it.slot == MealSlot.DINNER }
        val edit = if (dinner.recipeId != null) PlanTags.edit(dinner.id) else PlanTags.cell(today, MealSlot.DINNER)
        waitFor(hasTestTag(edit))
        compose.onNodeWithTag(edit).performClick()
        waitFor(hasText(text(R.string.slot_type_note)))
        check("Slot editor")
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()

        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Spinach Feta Pizza"))
        check("Recipes")

        compose.onNodeWithText("Spinach Feta Pizza").performClick()
        waitFor(hasClickAction() and SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.recipe_edit))))
        check("Recipe")

        compose.onNodeWithContentDescription(text(R.string.recipe_edit)).performClick()
        waitFor(hasText("Spinach Feta Pizza"))
        compose.waitForIdle()
        check("Recipe editor")
        compose.onNodeWithContentDescription(text(R.string.editor_close)).performClick()
        waitFor(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.recipe_edit))))
        compose.onNodeWithContentDescription(text(R.string.action_back)).performClick()

        compose.onNode(hasText(text(R.string.nav_pantry)) and isSelectable()).performClick()
        waitFor(hasText(text(R.string.pantry_empty_title)))
        check("Pantry")

        compose.onNode(hasText(text(R.string.nav_shop)) and isSelectable()).performClick()
        waitFor(hasText(text(R.string.shop_add_item)))
        check("Shop")

        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.settings_open)).performClick()
        waitFor(hasText(text(R.string.settings_backup)))
        check("Settings")

        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    // Robolectric's default size: at w411dp-h891dp it never settles a dialog with a text field or
    // a switch (see PantryFlowTest). The dialog is checked on its own here.
    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun pantryDialogAtNormalFontSize() = pantryDialog(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun pantryDialogAtDoubleFontSize() = pantryDialog(fontScale = 2f)

    private fun pantryDialog(fontScale: Float) {
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_pantry)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_pantry)) and isSelectable()).performClick()
        waitFor(hasText(text(R.string.pantry_add)))
        compose.onNodeWithText(text(R.string.pantry_add)).performClick()
        waitFor(hasText(text(R.string.pantry_always_have_summary)))
        check("Pantry item dialog")
        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun cookedItDialogAtNormalFontSize() = cookedItDialog(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun cookedItDialogAtDoubleFontSize() = cookedItDialog(fontScale = 2f)

    private fun cookedItDialog(fontScale: Float) {
        runBlocking {
            val cup = referenceData.unitCatalog().byId("cup")
            pantry.save(PantryItem(id = "flour", key = "", displayName = "All-purpose flour", quantity = 3.0, unit = cup)).getOrThrow()
            pantry.save(PantryItem(id = "oil", key = "", displayName = "Oil")).getOrThrow()
        }
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_recipes)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Easy Pancakes"))
        compose.onNodeWithText("Easy Pancakes").performScrollTo().performClick()
        waitFor(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.action_more))))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.recipe_cooked_it)).performClick()
        waitFor(hasTestTag(CookTags.row("oil")))
        check("Cooked-it dialog")
        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun importScreenAtNormalFontSize() = importScreen(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun importScreenAtDoubleFontSize() = importScreen(fontScale = 2f)

    private fun importScreen(fontScale: Float) {
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_recipes)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Easy Pancakes"))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.import_title)).performClick()
        waitFor(hasText(text(R.string.import_text_heading)))
        check("Import recipe")
        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun syncScreenAtNormalFontSize() = syncScreen(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun syncScreenAtDoubleFontSize() = syncScreen(fontScale = 2f)

    private fun syncScreen(fontScale: Float) {
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_plan)) and isSelectable())
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.settings_open)).performClick()
        waitFor(hasText(text(R.string.settings_sync)))
        compose.onNodeWithText(text(R.string.settings_sync)).performScrollTo().performClick()
        waitFor(hasTestTag(SyncTags.TOKEN))
        check("Sync setup")
        runBlocking { sync.createGist(FakeGistApi.TOKEN, "pass phrase one") }
        waitFor(hasTestTag(SyncTags.GIST_ID))
        check("Sync on")
        compose.onNodeWithText(text(R.string.sync_change_token)).performScrollTo().performClick()
        waitFor(hasTestTag(SyncTags.NEW_TOKEN))
        check("Change token dialog")
        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun cookModeAtNormalFontSize() = cookMode(fontScale = 1f)

    @Test
    fun cookModeAtDoubleFontSize() = cookMode(fontScale = 2f)

    private fun cookMode(fontScale: Float) {
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_recipes)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Spinach Feta Pizza"))
        compose.onNodeWithText("Spinach Feta Pizza").performScrollTo().performClick()
        waitFor(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.cook_mode_title))))
        compose.onNodeWithContentDescription(text(R.string.cook_mode_title)).performClick()
        waitFor(hasText(text(R.string.cook_mode_gather)))
        check("Cook mode: ingredients")
        compose.onNodeWithText(text(R.string.cook_mode_begin)).performClick()
        waitFor(hasTestTag(CookModeTags.STEP))
        check("Cook mode: a step")
        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun addToPlanDialogAtNormalFontSize() = addToPlanDialog(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun addToPlanDialogAtDoubleFontSize() = addToPlanDialog(fontScale = 2f)

    private fun addToPlanDialog(fontScale: Float) {
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_recipes)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_recipes)) and isSelectable()).performClick()
        waitFor(hasText("Easy Pancakes"))
        compose.onNodeWithText("Easy Pancakes").performScrollTo().performClick()
        waitFor(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(text(R.string.action_more))))
        compose.onNodeWithContentDescription(text(R.string.action_more)).performClick()
        compose.onNodeWithText(text(R.string.add_to_plan)).performClick()
        waitFor(hasTestTag(AddToPlanTags.DAY))
        check("Add-to-plan dialog")
        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun cartAndPriceDialogAtNormalFontSize() = cartAndPriceDialog(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h470dp")
    fun cartAndPriceDialogAtDoubleFontSize() = cartAndPriceDialog(fontScale = 2f)

    private fun cartAndPriceDialog(fontScale: Float) {
        val first = runBlocking {
            val list = shopping.observeCurrentList().first()!!
            shopping.items(list.id).first().also {
                shopping.setStatus(it.id, ShoppingStatus.BOUGHT)
                shopping.setPrice(it.id, Price.Total(499)).getOrThrow()
            }
        }
        setShell(fontScale)
        waitFor(hasText(text(R.string.nav_shop)) and isSelectable())
        compose.onNode(hasText(text(R.string.nav_shop)) and isSelectable()).performClick()
        waitFor(hasTestTag(ShopTags.CART))
        compose.onNodeWithTag(ShopTags.LIST).performScrollToNode(hasTestTag(ShopTags.price(first.key)))
        check("Shop with cart")
        compose.onNodeWithTag(ShopTags.price(first.key)).performClick()
        waitFor(hasText(text(R.string.cart_mode_per_unit)))
        compose.onNodeWithText(text(R.string.cart_mode_per_unit)).performClick()
        waitFor(hasText(text(R.string.cart_amount_bought)))
        check("Price dialog")
        assertTrue("At font scale $fontScale:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    @Test
    fun theCheckCatchesASmallUnlabelledButton() {
        compose.setContent {
            // The root is stretched to the window, so the button sits inside it.
            Box { Box(Modifier.size(20.dp).clickable {}) }
        }
        check("Self-test")
        assertEquals(problems.joinToString(), 2, problems.size)
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(5_000) { compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Records every tappable thing on screen without a label or smaller than 48dp. */
    private fun check(screen: String) {
        compose.waitForIdle()
        val minPx = with(compose.density) { MIN_TARGET_DP.toFloat() * density } - TOLERANCE_PX
        val tappable = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        if (tappable.isEmpty()) problems += "$screen: nothing tappable found; the walk is not where it thinks"
        tappable.forEach { node ->
            val label = node.label()
            // The laid-out size, not touchBoundsInRoot: Compose stretches the hit area of anything
            // small to 48dp when there is room, which would let every target pass.
            val width = node.layoutInfo.width.toFloat()
            val height = node.layoutInfo.height.toFloat()
            val name = label.ifEmpty { "unlabelled node ${node.id}" }
            if (label.isEmpty()) problems += "$screen: $name has no label"
            if (width < minPx || height < minPx) {
                problems += "$screen: \"$name\" is ${toDp(width)}x${toDp(height)}dp"
            }
        }
    }

    private fun toDp(px: Float): Int = (px / compose.density.density).toInt()

    private fun SemanticsNode.label(): String {
        val config = config
        return listOfNotNull(
            config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" "),
            config.getOrNull(SemanticsProperties.Text)?.joinToString(" "),
            config.getOrNull(SemanticsProperties.EditableText)?.text,
            config.getOrNull(SemanticsProperties.StateDescription),
        ).joinToString(" ").trim()
    }

    private companion object {
        const val MIN_TARGET_DP = 48
        const val TOLERANCE_PX = 1f
    }
}
