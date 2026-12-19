package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem

/** The web app's text, worded as the Android app's strings.xml where they show the same thing. */
internal object Strings {
    const val APP_NAME = "Well Provisioned"
    const val TAB_PLAN = "Plan"
    const val TAB_RECIPES = "Recipes"
    const val TAB_SHOP = "Shop"
    const val TAB_SYNC = "Sync"

    const val PREVIOUS_WEEK = "Previous week"
    const val NEXT_WEEK = "Next week"
    const val THIS_WEEK = "This week"
    const val EMPTY_SLOT = "—"
    const val RECIPE_MISSING = "Recipe no longer exists"
    fun recipeServings(name: String, servings: Int) = if (servings == 1) "$name · 1 serving" else "$name · $servings servings"
    const val ADD_MEAL = "Add"
    fun cellLabel(day: String, slot: MealSlot, content: String?) = "$day, ${slot(slot)}: ${content ?: "nothing planned"}. Edit meal"

    // The slot editor, worded as Android's.
    const val BACK_TO_PLAN = "Back to the plan"
    const val TYPE_RECIPE = "Recipe"
    const val TYPE_NOTE = "Note"
    const val TYPE_LEFTOVERS = "Leftovers"
    const val TYPE_EAT_OUT = "Eat out"
    const val MEAL_KIND = "Kind of meal"
    const val SEARCH_RECIPES = "Search recipes"
    const val NO_RECIPES = "No recipes yet. Add some on your Android phone and sync, or write a note instead."
    const val NO_MATCHING_RECIPES = "No recipes match."
    const val SELECTED = "Selected"
    const val NOTE_LABEL = "Note"
    const val NOTE_HINT = "e.g. Chicken salad"
    const val NOTE_REQUIRED = "Write a note, or pick another kind."
    const val EAT_OUT_LABEL = "Where or what (optional)"
    const val EAT_OUT_HINT = "e.g. Date night"
    const val LEFTOVERS_FROM = "Leftovers from"
    const val LEFTOVERS_UNSPECIFIED = "Not specified"
    const val SAVE = "Save"
    const val CLEAR = "Clear"
    fun cleared(slot: MealSlot) = "Cleared ${slot(slot)}"
    const val UNDO = "Undo"
    fun servings(count: Int) = "Servings: $count"
    fun servingsRecipe(count: Int) = "The recipe makes $count; the list scales to match"
    const val SERVINGS_UNKNOWN = "The recipe doesn't say how many it serves, so it isn't scaled."
    const val FEWER_SERVINGS = "Fewer servings"
    const val MORE_SERVINGS = "More servings"
    const val LEFTOVERS = "Leftovers"
    fun leftoversFrom(name: String) = "Leftovers: $name"
    const val EAT_OUT = "Eating out"
    fun eatOutDetail(detail: String) = "Eating out: $detail"
    const val TODAY = "Today"

    fun slot(slot: MealSlot) = when (slot) {
        MealSlot.BREAKFAST -> "Breakfast"
        MealSlot.LUNCH -> "Lunch"
        MealSlot.DINNER -> "Dinner"
        MealSlot.SNACK -> "Snack"
    }

    // Recipes, worded as Android's.
    const val RECIPES_EMPTY_TITLE = "No recipes yet"
    const val RECIPES_EMPTY_MESSAGE = "Add recipes on your Android phone, then sync."
    const val RECIPES_SEARCH = "Search recipes"
    const val RECIPES_FAVORITES = "Favorites"
    const val RECIPES_NO_MATCHES_TITLE = "No recipes match"
    const val RECIPES_NO_MATCHES_MESSAGE = "Try other words, or clear the filters."
    const val RECIPES_CLEAR_FILTERS = "Clear filters"
    const val RECIPES_INCOMPLETE = "Incomplete"
    const val FAVORITE = "Favorite"
    const val BACK_TO_RECIPES = "Back to recipes"
    const val RECIPE_NOT_FOUND = "This recipe no longer exists."
    const val RECIPE_INCOMPLETE_HINT = "Incomplete: add at least one ingredient and one direction step."
    fun prepMinutes(minutes: Int) = "Prep $minutes min"
    fun cookMinutes(minutes: Int) = "Cook $minutes min"
    fun serves(count: Int) = "Serves $count"
    fun calories(count: Int) = "$count cal"
    const val INGREDIENTS = "Ingredients"
    const val DIRECTIONS = "Directions"
    const val NOTES = "Notes"
    const val SOURCE = "Source"
    const val NO_INGREDIENTS = "No ingredients yet."
    const val NO_DIRECTIONS = "No directions yet."
    const val RECIPES_NOTE = "Adding and changing recipes on this phone comes in a later version; for now, do it on Android and sync."

    const val SHOP_TITLE = "Shopping list"
    const val SHOP_EMPTY_TITLE = "Your shopping list is empty"
    const val SHOP_EMPTY_MESSAGE = "Make a list on your Android phone, then sync."
    const val SHOP_OTHER_AISLE = "Other"
    fun alreadyHave(count: Int) = "Already have ($count)"
    const val PLUS_SOME = "plus some"
    fun remaining(count: Int) = if (count == 1) "1 item left" else "$count items left"
    const val SHOP_NOTE = "Tick items off as you shop; they sync to your Android phone. " +
        "Prices, adding items and the pantry are on Android for now."

    const val NO_DATA_TITLE = "Nothing here yet"
    const val NO_DATA_MESSAGE = "Join your gist on the Sync tab to bring in your recipes, plan and list from your Android phone."
    const val PLAN_NOTE = "Tap a meal to change it; changes sync to your Android phone. " +
        "The shopping list is made on Android: after planning, tap Make shopping list there."

    const val SYNC_TITLE = "Sync"
    const val SYNC_INTRO = "Sync keeps your devices in step through one secret gist on your GitHub account. " +
        "Everything is encrypted with your passphrase on this phone first, so GitHub only stores scrambled data."
    const val SYNC_JOIN_INTRO = "Join the gist your Android phone made: Settings, Sync on Android shows its ID."
    const val SYNC_TOKEN_LABEL = "GitHub token"
    const val SYNC_TOKEN_HELP = "A token with only the \"gist\" scope (github.com: Settings, Developer settings, " +
        "Personal access tokens, Tokens (classic)). This phone keeps it in the browser's storage for this site, " +
        "which can't protect it as strongly as Android's Keystore does; anyone who can unlock this phone could read it."
    const val SYNC_GIST_LABEL = "Gist ID or link"
    const val SYNC_PASSPHRASE_LABEL = "Passphrase"
    const val SYNC_PASSPHRASE_HELP = "The same passphrase as on your Android phone. This phone doesn't keep it: " +
        "it keeps only a key made from it, which the page can use but can't read back."
    const val SYNC_JOIN = "Join"
    const val SYNC_JOINING = "Joining… (checking the passphrase takes a moment)"
    const val SYNC_NOW = "Sync now"
    const val SYNCING = "Syncing…"
    const val SYNC_NEVER = "Not synced yet"
    fun syncedAt(time: String) = "Last synced $time"
    const val SYNC_GIST_ID = "Gist ID"
    const val SYNC_TURN_OFF = "Turn off sync"
    const val SYNC_TURN_OFF_CONFIRM = "Turn off sync on this phone? Your data stays on this phone, and the gist stays on GitHub. " +
        "This phone forgets the token and the key. To join again, you'll need the gist ID, the token and the passphrase."
    const val SYNC_DONE = "Synced."
    const val OFFLINE_NOTE = "Offline: showing what this phone has. Sync runs again when you're back online."

    fun problem(problem: SyncProblem) = when (problem) {
        SyncProblem.NO_CONNECTION -> "No connection. Your changes are kept and sync next time."
        SyncProblem.TOKEN_REFUSED -> "GitHub refused the token. Check that it has the gist scope and hasn't expired."
        SyncProblem.GIST_NOT_FOUND -> "Gist not found. Check the gist ID, and that the token belongs to the same GitHub account."
        SyncProblem.WRONG_PASSPHRASE -> "Wrong passphrase. Use the same passphrase as on your other device."
        SyncProblem.NOT_A_SYNC_FILE -> "That gist doesn't hold Well Provisioned sync data."
        SyncProblem.NEWER_VERSION -> "The gist was saved by a newer version of Well Provisioned. Reload this page to update it."
        SyncProblem.NEEDS_SETUP -> "This phone can no longer open the gist (it was set up again elsewhere). Turn sync off and join again."
        SyncProblem.FAILED -> "Sync didn't finish. Try again in a moment."
    }
}
