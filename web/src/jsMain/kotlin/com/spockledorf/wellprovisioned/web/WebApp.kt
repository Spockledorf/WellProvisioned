package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.recipes.FieldError
import com.spockledorf.wellprovisioned.domain.recipes.RecipeField
import com.spockledorf.wellprovisioned.domain.recipes.RecipeForm
import com.spockledorf.wellprovisioned.domain.recipes.RecipeFormResult
import com.spockledorf.wellprovisioned.domain.recipes.addDirection
import com.spockledorf.wellprovisioned.domain.recipes.addIngredient
import com.spockledorf.wellprovisioned.domain.recipes.moveDirection
import com.spockledorf.wellprovisioned.domain.recipes.moveIngredient
import com.spockledorf.wellprovisioned.domain.recipes.removeDirection
import com.spockledorf.wellprovisioned.domain.recipes.removeIngredient
import com.spockledorf.wellprovisioned.domain.recipes.toForm
import com.spockledorf.wellprovisioned.domain.recipes.updateDirection
import com.spockledorf.wellprovisioned.domain.recipes.updateIngredient
import com.spockledorf.wellprovisioned.domain.recipes.validate
import com.spockledorf.wellprovisioned.domain.recipes.webLink
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import com.spockledorf.wellprovisioned.domain.platform.dateOf
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListText
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import kotlin.js.Date

/** The tabs along the bottom. */
internal enum class Tab { PLAN, RECIPES, SHOP, SYNC }

/**
 * The page: plain HTML elements, rebuilt from the data on every change (the data is small). Text,
 * buttons and fields are the phone's own, so VoiceOver, text size and dark mode work as in Safari.
 */
internal class WebApp(private val app: AppData, private val values: KeyValues) {
    private val scope = MainScope()
    private val sync = WebSync(values, app, FetchGists(), now = { Date.now() }, onChange = {
        // Not while a meal is being edited or something is being typed: that would close the
        // keyboard. The page shows the synced data on its next redraw.
        if (editing == null && !typing()) render()
    })
    private var tab = Tab.PLAN
    private var weekOffset = 0L
    private var lastAutoSync = 0.0
    private var syncAfterEdit: Int? = null
    private var appVersion: String? = null
    private var alreadyHaveOpen = false
    private var editing: SlotEdit? = null
    private var removed: BackupPlanEntry? = null
    private var planScroll = 0.0
    private var recipeQuery = ""
    private var favoritesOnly = false
    private var openRecipe: String? = null

    /** Set while the open recipe was opened from the plan (M12): the line to go back to. */
    private var planLine: String? = null
    private var recipesScroll = 0.0
    private var recipeEdit: RecipeEdit? = null

    // What is typed into the join form, kept across redraws.
    private var tokenInput = ""
    private var gistInput = ""
    private var passphraseInput = ""
    private var notice: String? = null

    private val title get() = document.getElementById("title") as HTMLElement
    private val content get() = document.getElementById("content") as HTMLElement
    private val tabs get() = document.getElementById("tabs") as HTMLElement

    fun start() {
        scope.launch {
            // Storage that cannot be read (private browsing, full disk) still leaves a working page.
            try {
                app.load()
                sync.load()
            } catch (e: Throwable) {
                console.warn("Loading failed: ${e::class.simpleName}")
            }
            render()
            appVersion = publishedVersion()
            autoSync()
        }
        // Opening the app again from the home screen: sync, as Android does when the app comes back.
        // Leaving it with changes not yet synced: sync them now, as Android does on leaving.
        document.addEventListener("visibilitychange", {
            if (document.asDynamic().visibilityState == "visible") {
                scope.launch { if (!reloadIfUpdated()) autoSync() }
            } else if (syncAfterEdit != null) {
                syncEditsNow()
            }
        })
        window.addEventListener("online", {
            render()
            scheduleSync()
        })
        window.addEventListener("offline", { render() })
    }

    private suspend fun autoSync() {
        val now = Date.now()
        if (!sync.status.isSetUp || !online() || now - lastAutoSync < AUTO_SYNC_GAP_MS) return
        lastAutoSync = now
        sync.syncNow(quietWhenOffline = true)
    }

    private fun online(): Boolean = window.navigator.onLine

    private fun typing(): Boolean = (document.activeElement as? HTMLInputElement)?.type.let { it == "text" || it == "search" || it == "password" }

    /**
     * The version of the app on the site (app.js's ETag), asked of the site itself, past any cache.
     * Null offline or when the site doesn't say.
     */
    private suspend fun publishedVersion(): String? = try {
        val response: dynamic = window.fetch("app.js", js("({ method: 'HEAD', cache: 'no-cache' })")).await()
        if (response.ok as Boolean) (response.headers.get("ETag") ?: response.headers.get("Last-Modified")) as String? else null
    } catch (e: Throwable) {
        null
    }

    /**
     * The iPhone keeps a home-screen app running, so opening it again doesn't load a new version:
     * on coming back, reload when the site has a newer one. Not while a meal is being edited or the
     * join form has something typed in it. Changes are already saved, and sync runs after the reload.
     */
    private suspend fun reloadIfUpdated(): Boolean {
        if (!online()) return false
        val published = publishedVersion() ?: return false
        val running = appVersion ?: run {
            appVersion = published
            return false
        }
        if (published == running) return false
        if (editing != null || recipeEdit != null || tokenInput.isNotEmpty() || gistInput.isNotEmpty() || passphraseInput.isNotEmpty()) return false
        window.location.reload()
        return true
    }

    /** After a change: sync once the taps stop, so ticking through an aisle is one sync, not ten. */
    private fun scheduleSync() {
        if (!sync.status.isSetUp) return
        syncAfterEdit?.let(window::clearTimeout)
        syncAfterEdit = window.setTimeout({ syncEditsNow() }, SYNC_AFTER_EDIT_MS)
    }

    private fun syncEditsNow() {
        syncAfterEdit?.let(window::clearTimeout)
        syncAfterEdit = null
        if (!sync.status.isSetUp || !online()) return
        // A sync already running may have started before the change: go again when it ends.
        if (sync.status.isSyncing) {
            scheduleSync()
            return
        }
        scope.launch { sync.syncNow(quietWhenOffline = true) }
    }

    /**
     * A change made on this phone: saved, then synced once the taps stop. [after] runs once it is
     * saved, or straight away when it changed nothing (by default the page is drawn again).
     */
    private fun change(edit: (BackupFile) -> BackupFile, after: () -> Unit = { render() }) {
        scope.launch {
            val changed = app.edit(edit)
            after()
            if (changed) scheduleSync()
        }
    }

    private fun toggleBought(itemId: String) {
        change({ Edits.toggleBought(it, itemId, Date.now().toLong()) }) {
            render()
            // The item moves within its aisle; keep VoiceOver and the keyboard on it.
            (document.getElementById(itemBoxId(itemId)) as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })"))
        }
    }

    fun render() {
        title.textContent = when (tab) {
            Tab.PLAN -> Strings.TAB_PLAN
            Tab.RECIPES -> Strings.TAB_RECIPES
            Tab.SHOP -> Strings.SHOP_TITLE
            Tab.SYNC -> Strings.SYNC_TITLE
        }
        renderTabs()
        content.clear()
        when (tab) {
            Tab.PLAN -> renderPlan()
            Tab.RECIPES -> renderRecipes()
            Tab.SHOP -> renderShop()
            Tab.SYNC -> renderSync()
        }
    }

    private fun renderTabs() {
        tabs.clear()
        listOf(Tab.PLAN to Strings.TAB_PLAN, Tab.RECIPES to Strings.TAB_RECIPES, Tab.SHOP to Strings.TAB_SHOP, Tab.SYNC to Strings.TAB_SYNC).forEach { (which, label) ->
            tabs.add(button(label) {
                if (which == tab) setAttribute("aria-current", "page")
                onClick {
                    if (!leaveRecipeEditor()) return@onClick
                    tab = which
                    notice = null
                    editing = null
                    removed = null
                    openRecipe = null
                    planLine = null
                    render()
                    window.scrollTo(0.0, 0.0)
                }
            })
        }
    }

    private fun noData(): Boolean {
        if (app.hasData) return false
        content.add(el("section", "empty") {
            add(el("h2", text = Strings.NO_DATA_TITLE))
            add(el("p", text = Strings.NO_DATA_MESSAGE))
        })
        return true
    }

    private fun renderPlan() {
        if (noData()) return
        editing?.let {
            renderSlotEditor(it)
            return
        }
        val data = app.data
        val range = Views.week(data, today(), weekOffset)
        content.add(el("div", "week-bar") {
            add(button("‹", "icon") {
                setAttribute("aria-label", Strings.PREVIOUS_WEEK)
                onClick { weekOffset--; removed = null; render() }
            })
            add(el("h2", "week-range", "${shortDate(range.start)} – ${shortDate(range.end)}"))
            add(button("›", "icon") {
                setAttribute("aria-label", Strings.NEXT_WEEK)
                onClick { weekOffset++; removed = null; render() }
            })
        })
        if (weekOffset != 0L) content.add(button(Strings.THIS_WEEK, "text") { onClick { weekOffset = 0; removed = null; render() } })
        removed?.let { entry ->
            content.add(el("div", "undo-bar") {
                setAttribute("role", "status")
                add(el("span", text = Strings.removed(entry.slot)))
                add(button(Strings.UNDO, "text") {
                    onClick {
                        removed = null
                        change({ Edits.restore(it, entry, Date.now().toLong()) })
                    }
                })
            })
        }
        val today = today().toString()
        Views.planDays(data, range).forEach { day ->
            content.add(el("section", "day") {
                val isToday = day.date.toString() == today
                val label = dayLabel(day.date)
                add(el("h3", text = label + if (isToday) " · ${Strings.TODAY}" else ""))
                if (isToday) classList.add("today")
                add(el("ul", "slots") {
                    day.cells.forEach { cell -> add(mealRow(day.date, label, cell.slot, cell.entries)) }
                })
            })
        }
        content.add(el("p", "note", Strings.PLAN_NOTE))
    }

    /**
     * One meal of the plan: each item on its own line (M12), and an Add button for another item;
     * an empty meal is one "Add" line. A recipe's line opens the recipe, with an Edit button
     * beside it; any other item's line opens its editor.
     */
    private fun mealRow(date: LocalDate, dayLabel: String, slot: MealSlot, entries: List<MealPlanEntry>): HTMLElement =
        el("li", "meal") {
            if (entries.isEmpty()) {
                add(button("", "cell") {
                    id = cellId(date, slot)
                    setAttribute("aria-label", Strings.cellLabel(dayLabel, slot, null))
                    add(el("span", "slot", Strings.slot(slot)))
                    add(el("span", "entry none", Strings.ADD_MEAL))
                    onClick { openEditor(date, slot, null) }
                })
                return@el
            }
            add(el("div", "items") {
                entries.forEachIndexed { index, entry ->
                    val text = Views.entryText(app.data, entry)
                    val recipeId = Views.recipeToOpen(app.data, entry)
                    val line = button("", "cell") {
                        id = if (index == 0) cellId(date, slot) else itemId(entry.id)
                        setAttribute("aria-label", if (recipeId != null) Strings.recipeLabel(dayLabel, slot, text) else Strings.cellLabel(dayLabel, slot, text))
                        // The meal's name once, beside its first item; the rest line up under it.
                        add(el("span", "slot", if (index == 0) Strings.slot(slot) else "") { setAttribute("aria-hidden", "true") })
                        add(el("span", "entry", text))
                        onClick { if (recipeId != null) openRecipeFromPlan(recipeId, id) else openEditor(date, slot, entry.id) }
                    }
                    if (recipeId == null) {
                        add(line)
                    } else {
                        add(el("div", "recipe-line") {
                            add(line)
                            add(button(Strings.EDIT_ITEM, "icon edit-item") {
                                id = editId(entry.id)
                                setAttribute("aria-label", Strings.editItem(text, slot, dayLabel))
                                onClick { openEditor(date, slot, entry.id) }
                            })
                        })
                    }
                }
            })
            add(button("+", "icon add-item") {
                id = addId(date, slot)
                setAttribute("aria-label", Strings.addToMeal(slot, dayLabel))
                onClick { openEditor(date, slot, null) }
            })
        }

    /** What is being chosen in the slot editor; kept apart from the data so switching kind keeps the text. */
    private class SlotEdit(val date: LocalDate, val slot: MealSlot, val entryId: String?, entry: BackupPlanEntry?) {
        var type: MealEntryType = entry?.type ?: MealEntryType.RECIPE
        var query = ""
        var note = if (entry?.type == MealEntryType.NOTE) entry.text.orEmpty() else ""
        var eatOut = if (entry?.type == MealEntryType.EAT_OUT) entry.text.orEmpty() else ""
        var leftoversFrom: String? = entry?.leftoversFromEntryId
        var noteError = false
    }

    /** Opens the editor for one item of a meal, or for a new item when [entryId] is null. */
    private fun openEditor(date: LocalDate, slot: MealSlot, entryId: String?) {
        planScroll = window.scrollY
        removed = null
        val entry = entryId?.let { Edits.entry(app.data, it) }
        editing = SlotEdit(date, slot, entry?.id, entry)
        render()
        window.scrollTo(0.0, 0.0)
        (document.querySelector(".editor-bar button") as HTMLElement?)?.focus()
    }

    private fun closeEditor() {
        val edit = editing ?: return
        editing = null
        render()
        window.scrollTo(0.0, planScroll)
        // Back where the editor was opened: a recipe's Edit button, else the item's line (the first
        // item's line is the meal's), or the meal's Add button after adding; the meal's first line
        // if that is gone.
        val openers = if (edit.entryId != null) listOf(editId(edit.entryId), itemId(edit.entryId)) else listOf(addId(edit.date, edit.slot))
        val target = (openers + cellId(edit.date, edit.slot)).firstNotNullOfOrNull { document.getElementById(it) }
        (target as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })"))
    }

    /** Saves the item being edited (or adds it to the meal) and goes back to the plan. */
    private fun saveMeal(edit: SlotEdit, meal: Edits.Meal) {
        change({ Edits.saveItem(it, edit.date.toString(), edit.slot, edit.entryId, meal, Date.now().toLong()) }) { closeEditor() }
    }

    private fun renderSlotEditor(edit: SlotEdit) {
        val data = app.data
        val entry = edit.entryId?.let { Edits.entry(data, it) }
        val meal = Edits.meal(data, edit.date.toString(), edit.slot)
        content.add(el("div", "editor-bar") {
            add(button("‹", "icon") {
                setAttribute("aria-label", Strings.BACK_TO_PLAN)
                onClick { closeEditor() }
            })
            add(el("h2", text = "${Strings.slot(edit.slot)} · ${dayLabel(edit.date)}"))
        })
        val position = meal.indexOfFirst { it.id == entry?.id }
        if (entry != null && meal.size > 1 && position >= 0) {
            content.add(el("div", "order") {
                add(el("span", "help", Strings.position(position + 1, meal.size)) { setAttribute("aria-live", "polite") })
                add(button("↑", "icon") {
                    id = "move-up"
                    setAttribute("aria-label", Strings.MOVE_UP)
                    if (position == 0) setAttribute("disabled", "")
                    onClick { moveItem(entry.id, -1, "move-up") }
                })
                add(button("↓", "icon") {
                    id = "move-down"
                    setAttribute("aria-label", Strings.MOVE_DOWN)
                    if (position == meal.lastIndex) setAttribute("disabled", "")
                    onClick { moveItem(entry.id, 1, "move-down") }
                })
            })
        }
        content.add(el("fieldset", "kinds") {
            add(el("legend", "visually-hidden", Strings.MEAL_KIND))
            listOf(
                MealEntryType.RECIPE to Strings.TYPE_RECIPE,
                MealEntryType.NOTE to Strings.TYPE_NOTE,
                MealEntryType.LEFTOVERS to Strings.TYPE_LEFTOVERS,
                MealEntryType.EAT_OUT to Strings.TYPE_EAT_OUT,
            ).forEach { (type, label) ->
                add(el("label") {
                    val radio = document.createElement("input") as HTMLInputElement
                    radio.type = "radio"
                    radio.name = "kind"
                    radio.id = "kind-${type.name}"
                    radio.checked = edit.type == type
                    radio.addEventListener("change", {
                        edit.type = type
                        edit.noteError = false
                        render()
                        (document.getElementById(radio.id) as HTMLElement?)?.focus()
                    })
                    add(radio)
                    add(el("span", text = label))
                })
            }
        })
        when (edit.type) {
            MealEntryType.RECIPE -> renderRecipePicker(edit, entry)
            MealEntryType.NOTE -> renderTextMeal(edit, "note", Strings.NOTE_LABEL, Strings.NOTE_HINT, edit.note, { edit.note = it }) {
                if (edit.note.isBlank()) {
                    edit.noteError = true
                    render()
                    (document.getElementById("note") as HTMLElement?)?.focus()
                } else {
                    saveMeal(edit, Edits.Meal(MealEntryType.NOTE, text = edit.note))
                }
            }
            MealEntryType.EAT_OUT -> renderTextMeal(edit, "eat-out", Strings.EAT_OUT_LABEL, Strings.EAT_OUT_HINT, edit.eatOut, { edit.eatOut = it }) {
                saveMeal(edit, Edits.Meal(MealEntryType.EAT_OUT, text = edit.eatOut))
            }
            MealEntryType.LEFTOVERS -> renderLeftovers(edit)
        }
        if (entry != null) {
            content.add(button(Strings.REMOVE, "danger") {
                onClick {
                    var taken: BackupPlanEntry? = null
                    change({ data -> Edits.removeItem(data, entry.id).also { taken = it.second }.first }) {
                        removed = taken
                        closeEditor()
                    }
                }
            })
        }
    }

    /** Moves the item being edited within its meal, straight away, and keeps the button focused. */
    private fun moveItem(id: String, by: Int, focusId: String) {
        change({ Edits.moveItem(it, id, by, Date.now().toLong()) }) {
            render()
            val target = document.getElementById(focusId) as HTMLElement?
            // At an end that button is disabled; the other one keeps the focus.
            if (target?.hasAttribute("disabled") == true) {
                (document.getElementById(if (focusId == "move-up") "move-down" else "move-up") as HTMLElement?)?.focus()
            } else {
                target?.focus()
            }
        }
    }

    private fun renderRecipePicker(edit: SlotEdit, entry: BackupPlanEntry?) {
        val data = app.data
        entry?.let { Views.servings(data, it) }?.let { servings ->
            content.add(el("div", "servings") {
                val planned = servings.planned
                if (planned == null) {
                    add(el("p", "help", Strings.SERVINGS_UNKNOWN))
                } else {
                    add(el("div", "stepper") {
                        add(button("−", "icon") {
                            id = "fewer"
                            setAttribute("aria-label", Strings.FEWER_SERVINGS)
                            if (planned <= 1) setAttribute("disabled", "")
                            onClick { changeServings(edit, -1, "fewer") }
                        })
                        add(el("span", "count", Strings.servings(planned)) { setAttribute("aria-live", "polite") })
                        add(button("+", "icon") {
                            id = "more"
                            setAttribute("aria-label", Strings.MORE_SERVINGS)
                            if (planned >= Edits.MAX_SERVINGS) setAttribute("disabled", "")
                            onClick { changeServings(edit, 1, "more") }
                        })
                    })
                    servings.recipeMakes?.let { add(el("p", "help", Strings.servingsRecipe(it))) }
                }
            })
        }
        if (data.recipes.isEmpty()) {
            content.add(el("p", "note", Strings.NO_RECIPES))
            return
        }
        val results = el("ul", "recipes") { id = "recipe-results" }
        content.add(el("div", "field") {
            add(el("label", "visually-hidden", Strings.SEARCH_RECIPES) { setAttribute("for", "recipe-search") })
            val search = document.createElement("input") as HTMLInputElement
            search.id = "recipe-search"
            search.type = "search"
            search.value = edit.query
            search.placeholder = Strings.SEARCH_RECIPES
            search.setAttribute("autocomplete", "off")
            search.setAttribute("enterkeyhint", "search")
            // Only the results change while typing, so the field keeps the keyboard.
            search.addEventListener("input", {
                edit.query = search.value
                fillRecipes(results, edit, entry)
            })
            add(search)
        })
        fillRecipes(results, edit, entry)
        content.add(results)
    }

    private fun fillRecipes(results: HTMLElement, edit: SlotEdit, entry: BackupPlanEntry?) {
        results.clear()
        val current = entry?.recipeId?.takeIf { entry.type == MealEntryType.RECIPE }
        val choices = Views.recipeChoices(app.data, edit.query)
        if (choices.isEmpty()) results.add(el("li", "none", Strings.NO_MATCHING_RECIPES))
        choices.forEach { recipe ->
            results.add(el("li") {
                add(button("", "choice") {
                    add(el("span", text = (if (recipe.isFavorite) "★ " else "") + recipe.name))
                    if (recipe.id == current) {
                        setAttribute("aria-current", "true")
                        add(el("span", "selected", Strings.SELECTED))
                    }
                    // Picking a recipe fills the slot in one tap, as on Android.
                    onClick { saveMeal(edit, Edits.Meal(MealEntryType.RECIPE, recipeId = recipe.id)) }
                })
            })
        }
    }

    private fun changeServings(edit: SlotEdit, delta: Int, focusId: String) {
        val id = edit.entryId ?: return
        change({ Edits.changeServings(it, id, delta, Date.now().toLong()) }) {
            render()
            (document.getElementById(focusId) as HTMLElement?)?.focus()
        }
    }

    private fun renderTextMeal(edit: SlotEdit, id: String, label: String, hint: String, value: String, onInput: (String) -> Unit, onSave: () -> Unit) {
        content.add(el("form", "meal-form") {
            add(el("div", "field") {
                add(el("label", text = label) { setAttribute("for", id) })
                val input = document.createElement("input") as HTMLInputElement
                input.id = id
                input.type = "text"
                input.value = value
                input.placeholder = hint
                input.setAttribute("autocomplete", "off")
                input.setAttribute("enterkeyhint", "done")
                if (id == "note" && edit.noteError) {
                    input.setAttribute("aria-invalid", "true")
                    input.setAttribute("aria-describedby", "$id-error")
                }
                input.addEventListener("input", { onInput(input.value) })
                add(input)
                if (id == "note" && edit.noteError) add(el("p", "problem", Strings.NOTE_REQUIRED) { this.id = "$id-error" })
            })
            add(button(Strings.SAVE, "primary") { setAttribute("type", "submit") })
            addEventListener("submit", { event ->
                event.preventDefault()
                onSave()
            })
        })
    }

    private fun renderLeftovers(edit: SlotEdit) {
        val choices = Views.leftoverChoices(app.data, edit.date, edit.slot)
        content.add(el("form", "meal-form") {
            add(el("fieldset", "choices") {
                add(el("legend", text = Strings.LEFTOVERS_FROM))
                (listOf<Views.LeftoverChoice?>(null) + choices).forEach { choice ->
                    add(el("label") {
                        val radio = document.createElement("input") as HTMLInputElement
                        radio.type = "radio"
                        radio.name = "leftovers"
                        radio.checked = edit.leftoversFrom == choice?.entryId
                        radio.addEventListener("change", { edit.leftoversFrom = choice?.entryId })
                        add(radio)
                        add(el("span", text = choice?.let { "${it.recipeName} · ${weekdayDate(it.date)} ${Strings.slot(it.slot)}" } ?: Strings.LEFTOVERS_UNSPECIFIED))
                    })
                }
            })
            add(button(Strings.SAVE, "primary") { setAttribute("type", "submit") })
            addEventListener("submit", { event ->
                event.preventDefault()
                saveMeal(edit, Edits.Meal(MealEntryType.LEFTOVERS, leftoversFromEntryId = edit.leftoversFrom))
            })
        })
    }

    private fun cellId(date: LocalDate, slot: MealSlot) = "cell-$date-${slot.name}"
    private fun itemId(id: String) = "item-$id"
    private fun editId(id: String) = "edit-$id"
    private fun addId(date: LocalDate, slot: MealSlot) = "add-$date-${slot.name}"

    private fun renderRecipes() {
        if (noData()) return
        recipeEdit?.let {
            renderRecipeEditor(it)
            return
        }
        openRecipe?.let {
            renderRecipePage(it)
            return
        }
        val data = app.data
        if (data.recipes.isEmpty()) {
            content.add(el("section", "empty") {
                add(el("h2", text = Strings.RECIPES_EMPTY_TITLE))
                add(el("p", text = Strings.RECIPES_EMPTY_MESSAGE))
                add(button(Strings.RECIPES_ADD, "primary") { onClick { startRecipeEditor(null) } })
            })
            return
        }
        val results = el("div") { id = "recipe-list" }
        content.add(el("div", "field") {
            add(el("label", "visually-hidden", Strings.RECIPES_SEARCH) { setAttribute("for", "recipes-search") })
            val search = document.createElement("input") as HTMLInputElement
            search.id = "recipes-search"
            search.type = "search"
            search.value = recipeQuery
            search.placeholder = Strings.RECIPES_SEARCH
            search.setAttribute("autocomplete", "off")
            search.setAttribute("enterkeyhint", "search")
            // Only the list changes while typing, so the field keeps the keyboard.
            search.addEventListener("input", {
                recipeQuery = search.value
                fillRecipeList(results)
            })
            add(search)
        })
        content.add(el("div", "filters") {
            add(button(Strings.RECIPES_FAVORITES, "chip") {
                setAttribute("aria-pressed", favoritesOnly.toString())
                onClick {
                    favoritesOnly = !favoritesOnly
                    render()
                    (document.querySelector(".filters button") as HTMLElement?)?.focus()
                }
            })
            add(el("span", "spacer"))
            add(button(Strings.RECIPES_ADD, "primary small") { onClick { startRecipeEditor(null) } })
        })
        fillRecipeList(results)
        content.add(results)
    }

    private fun fillRecipeList(results: HTMLElement) {
        results.clear()
        val rows = Views.recipeList(app.data, recipeQuery, favoritesOnly)
        if (rows.isEmpty()) {
            results.add(el("section", "empty") {
                add(el("h2", text = Strings.RECIPES_NO_MATCHES_TITLE))
                add(el("p", text = Strings.RECIPES_NO_MATCHES_MESSAGE))
                add(button(Strings.RECIPES_CLEAR_FILTERS, "text") {
                    onClick {
                        recipeQuery = ""
                        favoritesOnly = false
                        render()
                    }
                })
            })
            return
        }
        results.add(el("ul", "recipe-rows") {
            rows.forEach { row ->
                add(el("li") {
                    add(button("", "recipe-row") {
                        id = "recipe-${row.id}"
                        add(el("span", "name") {
                            add(el("span", text = row.name))
                            val details = listOfNotNull(
                                Strings.RECIPES_INCOMPLETE.takeIf { !row.isComplete },
                                row.categoryName,
                                row.tags.takeIf { it.isNotEmpty() }?.joinToString(", "),
                            )
                            if (details.isNotEmpty()) add(el("span", "details", details.joinToString(" · ")))
                        })
                        if (row.isFavorite) {
                            add(el("span", "heart", "♥") { setAttribute("aria-hidden", "true") })
                            add(el("span", "visually-hidden", ", ${Strings.FAVORITE}"))
                        }
                        onClick { openRecipePage(row.id) }
                    })
                })
            }
        })
    }

    private fun openRecipePage(id: String) {
        recipesScroll = window.scrollY
        openRecipe = id
        render()
        window.scrollTo(0.0, 0.0)
        (document.querySelector(".editor-bar button") as HTMLElement?)?.focus()
    }

    /** Opens a planned recipe's page; Back returns to [line] on the plan (M12). */
    private fun openRecipeFromPlan(recipeId: String, line: String) {
        planScroll = window.scrollY
        removed = null
        tab = Tab.RECIPES
        openRecipe = recipeId
        planLine = line
        render()
        window.scrollTo(0.0, 0.0)
        (document.querySelector(".editor-bar button") as HTMLElement?)?.focus()
    }

    private fun closeRecipePage() {
        val id = openRecipe ?: return
        openRecipe = null
        planLine?.let { line ->
            planLine = null
            tab = Tab.PLAN
            render()
            window.scrollTo(0.0, planScroll)
            (document.getElementById(line) as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })"))
            return
        }
        render()
        window.scrollTo(0.0, recipesScroll)
        (document.getElementById("recipe-$id") as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })"))
    }

    private fun renderRecipePage(recipeId: String) {
        val page = Views.recipePage(app.data, recipeId)
        content.add(el("div", "editor-bar") {
            add(button("‹", "icon") {
                setAttribute("aria-label", if (planLine != null) Strings.BACK_TO_PLAN else Strings.BACK_TO_RECIPES)
                onClick { closeRecipePage() }
            })
            if (page != null) {
                add(el("span", "spacer"))
                add(button(Strings.RECIPE_EDIT, "small") {
                    setAttribute("aria-label", Strings.RECIPE_EDIT_LABEL)
                    onClick { startRecipeEditor(recipeId) }
                })
                add(button(if (page.isFavorite) "♥" else "♡", "icon heart-button") {
                    id = "favorite"
                    setAttribute("aria-label", Strings.FAVORITE)
                    setAttribute("aria-pressed", page.isFavorite.toString())
                    onClick {
                        change({ Edits.setFavorite(it, recipeId, !page.isFavorite, Date.now().toLong()) }) {
                            render()
                            (document.getElementById("favorite") as HTMLElement?)?.focus()
                        }
                    }
                })
            }
        })
        if (page == null) {
            content.add(el("p", "note", Strings.RECIPE_NOT_FOUND))
            return
        }
        content.add(el("article", "recipe") {
            add(el("h2", "recipe-name", page.name))
            page.categoryName?.let { add(el("p", "muted", it)) }
            val facts = listOfNotNull(
                page.prepMinutes?.let(Strings::prepMinutes),
                page.cookMinutes?.let(Strings::cookMinutes),
                page.servings?.let(Strings::serves),
                page.calories?.let(Strings::calories),
            )
            if (facts.isNotEmpty()) add(el("p", text = facts.joinToString(" · ")))
            if (page.tags.isNotEmpty()) add(el("p", "tags", page.tags.joinToString(" ") { "#$it" }))
            if (!page.isComplete) add(el("p", "hint", Strings.RECIPE_INCOMPLETE_HINT))
            add(el("h3", text = Strings.INGREDIENTS))
            if (page.ingredients.isEmpty()) add(el("p", "muted", Strings.NO_INGREDIENTS))
            add(el("ul", "ingredients") {
                page.ingredients.forEach { line ->
                    add(el("li") {
                        add(el("span", "amount", line.amount.orEmpty()))
                        add(el("span", text = listOfNotNull(line.name, line.prep).joinToString(", ")))
                    })
                }
            })
            add(el("h3", text = Strings.DIRECTIONS))
            if (page.directions.isEmpty()) add(el("p", "muted", Strings.NO_DIRECTIONS))
            add(el("ol", "steps") { page.directions.forEach { add(el("li", text = it)) } })
            if (page.notes.isNotBlank()) {
                add(el("h3", text = Strings.NOTES))
                add(el("p", "notes", page.notes))
            }
            page.sourceUrl?.let { source ->
                add(el("h3", text = Strings.SOURCE))
                val link = webLink(source)
                if (link == null) {
                    add(el("p", "source", source))
                } else {
                    // The browser opens the page, without telling it where the tap came from.
                    add(el("a", "source-link", source) {
                        setAttribute("href", link)
                        setAttribute("target", "_blank")
                        setAttribute("rel", "noopener noreferrer")
                    })
                }
            }
        })
    }

    /** The recipe being edited: the form as typed (shared rules), what it started as, and errors once Save was tapped. */
    private class RecipeEdit(var form: RecipeForm, val initial: RecipeForm) {
        val isNew: Boolean get() = initial.id.isBlank()
        var errors: Map<RecipeField, FieldError> = emptyMap()
        val hasChanges: Boolean get() = form != initial
    }

    private fun startRecipeEditor(recipeId: String?) {
        val form = recipeId?.let { Views.recipeForEditing(app.data, it) }?.toForm() ?: RecipeForm()
        recipesScroll = if (openRecipe == null) window.scrollY else recipesScroll
        recipeEdit = RecipeEdit(form, form)
        render()
        window.scrollTo(0.0, 0.0)
        (document.getElementById("recipe-name") as HTMLElement?)?.focus()
    }

    /** Leaves the editor, asking first when there are unsaved changes, as Android does. False when the user stays. */
    private fun leaveRecipeEditor(): Boolean {
        val edit = recipeEdit ?: return true
        if (edit.hasChanges && !window.confirm(Strings.EDITOR_DISCARD)) return false
        recipeEdit = null
        return true
    }

    private fun closeRecipeEditor() {
        if (!leaveRecipeEditor()) return
        render()
        window.scrollTo(0.0, if (openRecipe == null) recipesScroll else 0.0)
    }

    private fun saveRecipe(edit: RecipeEdit) {
        when (val result = edit.form.validate(Views.catalog(app.data))) {
            is RecipeFormResult.Invalid -> {
                edit.errors = result.errors
                render()
                (document.getElementById(fieldId(result.errors.keys.first())) as HTMLElement?)?.focus()
            }
            is RecipeFormResult.Valid -> {
                var savedId: String? = null
                change({ data -> Edits.saveRecipe(data, result.recipe, Date.now().toLong())?.also { savedId = it.second }?.first ?: data }) {
                    recipeEdit = null
                    openRecipe = savedId ?: openRecipe
                    render()
                    window.scrollTo(0.0, 0.0)
                    (document.querySelector(".editor-bar button") as HTMLElement?)?.focus()
                }
            }
        }
    }

    private fun fieldId(field: RecipeField): String = when (field) {
        RecipeField.Name -> "recipe-name"
        RecipeField.PrepMinutes -> "recipe-prep"
        RecipeField.CookMinutes -> "recipe-cook"
        RecipeField.Servings -> "recipe-servings"
        RecipeField.Calories -> "recipe-calories"
        is RecipeField.IngredientQuantity -> "ing-${field.rowKey}-amount"
        is RecipeField.IngredientName -> "ing-${field.rowKey}-name"
    }

    private fun errorText(field: RecipeField, error: FieldError): String = when {
        field is RecipeField.IngredientName -> Strings.EDITOR_ERROR_INGREDIENT_NAME
        error == FieldError.REQUIRED -> Strings.EDITOR_ERROR_REQUIRED
        error == FieldError.NOT_A_WHOLE_NUMBER -> Strings.EDITOR_ERROR_WHOLE_NUMBER
        error == FieldError.OUT_OF_RANGE -> Strings.EDITOR_ERROR_OUT_OF_RANGE
        else -> Strings.EDITOR_ERROR_AMOUNT
    }

    /**
     * A labelled text field. Typing only updates the form (no redraw, so the keyboard stays);
     * errors show after Save, as on Android.
     */
    private fun textField(
        id: String,
        label: String,
        value: String,
        field: RecipeField? = null,
        hint: String? = null,
        multiline: Boolean = false,
        inputMode: String? = null,
        type: String = "text",
        labelHidden: Boolean = false,
        onInput: (String) -> Unit,
    ): HTMLElement = el("div", "field") {
        add(el("label", if (labelHidden) "visually-hidden" else null, label) { setAttribute("for", id) })
        val input = document.createElement(if (multiline) "textarea" else "input") as HTMLElement
        input.id = id
        if (!multiline) input.setAttribute("type", type)
        input.asDynamic().value = value
        if (hint != null) input.setAttribute("placeholder", hint)
        if (inputMode != null) input.setAttribute("inputmode", inputMode)
        input.setAttribute("autocomplete", "off")
        if (multiline) input.setAttribute("rows", "3")
        val error = field?.let { recipeEdit?.errors?.get(it) }
        if (error != null) {
            input.setAttribute("aria-invalid", "true")
            input.setAttribute("aria-describedby", "$id-error")
        }
        input.addEventListener("input", { onInput(input.asDynamic().value as String) })
        add(input)
        if (error != null && field != null) add(el("p", "problem", errorText(field, error)) { this.id = "$id-error" })
    }

    private fun selectField(id: String, label: String, options: List<Pair<String?, String>>, selected: String?, labelHidden: Boolean = false, onChange: (String?) -> Unit) =
        el("div", "field") {
            add(el("label", if (labelHidden) "visually-hidden" else null, label) { setAttribute("for", id) })
            val select = document.createElement("select") as HTMLElement
            select.id = id
            options.forEach { (value, text) ->
                select.add(el("option", text = text) {
                    setAttribute("value", value.orEmpty())
                    if (value == selected) setAttribute("selected", "")
                })
            }
            select.addEventListener("change", { onChange((select.asDynamic().value as String).ifEmpty { null }) })
            add(select)
        }

    /** Up, down and remove for one ingredient or step. */
    private fun rowButtons(rowName: String, index: Int, count: Int, onMove: (Int) -> Unit, onRemove: () -> Unit) = el("div", "row-buttons") {
        add(button("↑", "icon") {
            setAttribute("aria-label", Strings.moveUp(rowName))
            if (index == 0) setAttribute("disabled", "")
            onClick { onMove(-1) }
        })
        add(button("↓", "icon") {
            setAttribute("aria-label", Strings.moveDown(rowName))
            if (index == count - 1) setAttribute("disabled", "")
            onClick { onMove(1) }
        })
        add(button("✕", "icon") {
            setAttribute("aria-label", Strings.remove(rowName))
            onClick { onRemove() }
        })
    }

    /** Redraws after a row is added, moved or removed, and puts focus on [focusId]. */
    private fun restructure(edit: RecipeEdit, change: (RecipeForm) -> RecipeForm, focusId: () -> String?) {
        edit.form = change(edit.form)
        val y = window.scrollY
        render()
        window.scrollTo(0.0, y)
        focusId()?.let { (document.getElementById(it) as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })")) }
    }

    private fun renderRecipeEditor(edit: RecipeEdit) {
        val data = app.data
        // Once Save has shown errors, each redraw shows them as they now stand, as on Android.
        if (edit.errors.isNotEmpty()) edit.errors = (edit.form.validate(Views.catalog(data)) as? RecipeFormResult.Invalid)?.errors.orEmpty()
        content.add(el("div", "editor-bar") {
            add(button("‹", "icon") {
                setAttribute("aria-label", Strings.EDITOR_CLOSE)
                onClick { closeRecipeEditor() }
            })
            add(el("h2", text = if (edit.isNew) Strings.EDITOR_NEW_TITLE else Strings.EDITOR_EDIT_TITLE))
            add(el("span", "spacer"))
            add(button(Strings.SAVE, "primary small") { onClick { saveRecipe(edit) } })
        })
        if (edit.errors.isNotEmpty()) content.add(el("p", "problem", Strings.EDITOR_FIX_ERRORS) { setAttribute("role", "alert") })
        content.add(el("form", "recipe-form") {
            addEventListener("submit", { event -> event.preventDefault() })
            val form = edit.form
            add(textField("recipe-name", Strings.EDITOR_NAME, form.name, RecipeField.Name) { edit.form = edit.form.copy(name = it) })
            add(selectField(
                "recipe-category", Strings.EDITOR_CATEGORY,
                listOf<Pair<String?, String>>(null to Strings.EDITOR_CATEGORY_NONE) + Views.categories(data),
                form.categoryId,
            ) { edit.form = edit.form.copy(categoryId = it) })
            add(el("div", "numbers") {
                add(textField("recipe-prep", Strings.EDITOR_PREP_MINUTES, form.prepMinutes, RecipeField.PrepMinutes, inputMode = "numeric") { edit.form = edit.form.copy(prepMinutes = it) })
                add(textField("recipe-cook", Strings.EDITOR_COOK_MINUTES, form.cookMinutes, RecipeField.CookMinutes, inputMode = "numeric") { edit.form = edit.form.copy(cookMinutes = it) })
                add(textField("recipe-servings", Strings.EDITOR_SERVINGS, form.servings, RecipeField.Servings, inputMode = "numeric") { edit.form = edit.form.copy(servings = it) })
                add(textField("recipe-calories", Strings.EDITOR_CALORIES, form.calories, RecipeField.Calories, inputMode = "numeric") { edit.form = edit.form.copy(calories = it) })
            })
            add(textField("recipe-tags", Strings.EDITOR_TAGS, form.tags, hint = Strings.EDITOR_TAGS_HINT) { edit.form = edit.form.copy(tags = it) })

            add(el("h3", text = Strings.EDITOR_INGREDIENTS))
            val units = listOf<Pair<String?, String>>(null to Strings.EDITOR_UNIT_NONE) +
                Views.pickerUnits(data).map { it.id to if (it.abbr.isBlank() || it.abbr == it.singular) it.singular else "${it.singular} (${it.abbr})" }
            add(el("datalist") {
                id = "ingredient-names"
                Views.ingredientNames(data).forEach { name -> add(el("option") { setAttribute("value", name) }) }
            })
            form.ingredients.forEachIndexed { index, row ->
                val rowName = Strings.ingredientRow(index + 1)
                add(el("fieldset", "ingredient-row") {
                    add(el("legend", "visually-hidden", rowName))
                    add(el("div", "amount-unit") {
                        add(textField("ing-${row.key}-amount", Strings.EDITOR_AMOUNT, row.quantity, RecipeField.IngredientQuantity(row.key), hint = Strings.EDITOR_AMOUNT_HINT) { v ->
                            edit.form = edit.form.updateIngredient(row.key) { it.copy(quantity = v) }
                        })
                        add(selectField("ing-${row.key}-unit", Strings.EDITOR_UNIT, units, row.unitId) { v ->
                            edit.form = edit.form.updateIngredient(row.key) { it.copy(unitId = v) }
                        })
                    })
                    add(textField("ing-${row.key}-name", Strings.EDITOR_INGREDIENT, row.name, RecipeField.IngredientName(row.key)) { v ->
                        edit.form = edit.form.updateIngredient(row.key) { it.copy(name = v) }
                    }.also { it.querySelector("input")?.setAttribute("list", "ingredient-names") })
                    add(textField("ing-${row.key}-prep", Strings.EDITOR_PREP_NOTE, row.prep, hint = Strings.EDITOR_PREP_NOTE_HINT) { v ->
                        edit.form = edit.form.updateIngredient(row.key) { it.copy(prep = v) }
                    })
                    add(rowButtons(rowName, index, form.ingredients.size,
                        onMove = { by -> restructure(edit, { it.moveIngredient(row.key, by) }) { "ing-${row.key}-amount" } },
                        onRemove = {
                            restructure(edit, { it.removeIngredient(row.key) }) {
                                edit.form.ingredients.getOrNull(index.coerceAtMost(edit.form.ingredients.lastIndex))?.let { "ing-${it.key}-amount" }
                            }
                        },
                    ))
                })
            }
            add(button(Strings.EDITOR_ADD_INGREDIENT, "text add") {
                onClick { restructure(edit, { it.addIngredient() }) { "ing-${edit.form.ingredients.last().key}-amount" } }
            })

            add(el("h3", text = Strings.EDITOR_DIRECTIONS))
            form.directions.forEachIndexed { index, step ->
                val rowName = Strings.stepRow(index + 1)
                add(el("div", "step-row") {
                    add(textField("step-${step.key}", Strings.editorStep(index + 1), step.text, multiline = true) { v ->
                        edit.form = edit.form.updateDirection(step.key, v)
                    })
                    add(rowButtons(rowName, index, form.directions.size,
                        onMove = { by -> restructure(edit, { it.moveDirection(step.key, by) }) { "step-${step.key}" } },
                        onRemove = {
                            restructure(edit, { it.removeDirection(step.key) }) {
                                edit.form.directions.getOrNull(index.coerceAtMost(edit.form.directions.lastIndex))?.let { "step-${it.key}" }
                            }
                        },
                    ))
                })
            }
            add(button(Strings.EDITOR_ADD_STEP, "text add") {
                onClick { restructure(edit, { it.addDirection() }) { "step-${edit.form.directions.last().key}" } }
            })

            add(el("h3", text = Strings.EDITOR_NOTES))
            add(textField("recipe-notes", Strings.EDITOR_NOTES, form.notes, multiline = true, labelHidden = true) { edit.form = edit.form.copy(notes = it) })
            add(textField("recipe-source", Strings.EDITOR_SOURCE, form.sourceUrl, type = "url", inputMode = "url") { edit.form = edit.form.copy(sourceUrl = it) })
            add(el("p", "help", Strings.EDITOR_COMPLETE_HINT))
            add(button(Strings.SAVE, "primary") { onClick { saveRecipe(edit) } })
        })
    }

    private fun renderShop() {
        if (noData()) return
        val sections = Views.shopping(app.data)
        if (sections.aisles.isEmpty() && sections.haveAtHome.isEmpty()) {
            content.add(el("section", "empty") {
                add(el("h2", text = Strings.SHOP_EMPTY_TITLE))
                add(el("p", text = Strings.SHOP_EMPTY_MESSAGE))
            })
            return
        }
        content.add(el("p", "summary", Strings.remaining(sections.remainingCount)))
        sections.aisles.forEach { section ->
            content.add(el("section", "aisle") {
                add(el("h2", text = section.aisle?.name ?: Strings.SHOP_OTHER_AISLE))
                add(itemList(section.items))
            })
        }
        if (sections.haveAtHome.isNotEmpty()) {
            content.add(el("details", "aisle") {
                if (alreadyHaveOpen) setAttribute("open", "")
                addEventListener("toggle", { alreadyHaveOpen = hasAttribute("open") })
                add(el("summary", text = Strings.alreadyHave(sections.haveAtHome.size)))
                add(atHomeList(sections.haveAtHome))
            })
        }
        content.add(el("p", "note", Strings.SHOP_NOTE))
    }

    /** One checkbox per item, as on Android: tap the row to tick it off, tap again to put it back. */
    private fun itemList(items: List<ShoppingItem>) = el("ul", "items") {
        items.forEach { item ->
            val bought = item.status == ShoppingStatus.BOUGHT
            add(el("li", if (bought) "bought" else null) {
                add(el("label") {
                    setAttribute("for", itemBoxId(item.id))
                    val box = document.createElement("input") as HTMLInputElement
                    box.type = "checkbox"
                    box.id = itemBoxId(item.id)
                    box.checked = bought
                    box.addEventListener("change", { toggleBought(item.id) })
                    add(box)
                    add(el("span", text = ShoppingListText.itemText(item, Strings.PLUS_SOME)))
                })
            })
        }
    }

    /** "Already have" has no checkboxes, as on Android. */
    private fun atHomeList(items: List<ShoppingItem>) = el("ul", "items") {
        items.forEach { item -> add(el("li", "at-home") { add(el("span", text = ShoppingListText.itemText(item, Strings.PLUS_SOME))) }) }
    }

    private fun itemBoxId(itemId: String) = "item-$itemId"

    private fun renderSync() {
        val status = sync.status
        content.add(el("p", text = Strings.SYNC_INTRO))
        if (!online()) content.add(el("p", "note", Strings.OFFLINE_NOTE))
        status.problem?.let { problem ->
            content.add(el("p", "problem", Strings.problem(problem)) { setAttribute("role", "alert") })
        }
        notice?.let { content.add(el("p", "notice", it) { setAttribute("role", "status") }) }
        if (status.isSetUp) renderSyncOn() else renderJoinForm()
    }

    private fun renderSyncOn() {
        val status = sync.status
        val last = status.lastSyncedAt?.let { Strings.syncedAt(Date(it).toLocaleString()) } ?: Strings.SYNC_NEVER
        content.add(el("p", "status", if (status.isSyncing) Strings.SYNCING else last) { setAttribute("aria-live", "polite") })
        content.add(button(Strings.SYNC_NOW, "primary") {
            if (status.isSyncing) setAttribute("disabled", "")
            onClick {
                scope.launch {
                    notice = null
                    if (sync.syncNow() == null) notice = Strings.SYNC_DONE
                    render()
                }
            }
        })
        status.gistId?.let { id ->
            content.add(el("h2", text = Strings.SYNC_GIST_ID))
            content.add(el("p", "gist-id", GistIds.grouped(id)))
        }
        content.add(button(Strings.SYNC_TURN_OFF, "danger") {
            onClick {
                if (window.confirm(Strings.SYNC_TURN_OFF_CONFIRM)) scope.launch { sync.turnOff(); notice = null; render() }
            }
        })
    }

    private fun renderJoinForm() {
        val busy = sync.status.isSyncing
        content.add(el("p", text = Strings.SYNC_JOIN_INTRO))
        content.add(el("form", "join") {
            add(field("token", Strings.SYNC_TOKEN_LABEL, "password", tokenInput, Strings.SYNC_TOKEN_HELP) { tokenInput = it })
            add(field("gist", Strings.SYNC_GIST_LABEL, "text", gistInput, null) { gistInput = it })
            add(field("passphrase", Strings.SYNC_PASSPHRASE_LABEL, "password", passphraseInput, Strings.SYNC_PASSPHRASE_HELP) { passphraseInput = it })
            add(button(if (busy) Strings.SYNC_JOINING else Strings.SYNC_JOIN, "primary") {
                setAttribute("type", "submit")
                if (busy) setAttribute("disabled", "")
            })
            addEventListener("submit", { event ->
                event.preventDefault()
                if (sync.status.isSyncing) return@addEventListener
                scope.launch {
                    notice = null
                    if (sync.connect(tokenInput, gistInput, passphraseInput) == null) {
                        tokenInput = ""
                        passphraseInput = ""
                        notice = Strings.SYNC_DONE
                    }
                    render()
                }
            })
        })
    }

    private fun field(id: String, label: String, type: String, value: String, help: String?, onInput: (String) -> Unit) =
        el("div", "field") {
            add(el("label", text = label) { setAttribute("for", id) })
            val input = document.createElement("input") as HTMLInputElement
            input.id = id
            input.type = type
            input.value = value
            input.required = true
            input.setAttribute("autocomplete", "off")
            input.setAttribute("autocapitalize", "off")
            input.setAttribute("spellcheck", "false")
            if (help != null) input.setAttribute("aria-describedby", "$id-help")
            input.addEventListener("input", { onInput(input.value) })
            add(input)
            if (help != null) add(el("p", "help", help) { this.id = "$id-help" })
        }

    private fun today(): LocalDate {
        val now = Date()
        return dateOf(now.getFullYear(), now.getMonth() + 1, now.getDate())
    }

    private fun jsDate(date: LocalDate): Date {
        val (y, m, d) = date.toString().split("-").map { it.toInt() }
        return Date(y, m - 1, d)
    }

    private fun dayLabel(date: LocalDate): String =
        jsDate(date).asDynamic().toLocaleDateString(js("undefined"), js("({ weekday: 'long', month: 'short', day: 'numeric' })")) as String

    private fun weekdayDate(date: LocalDate): String =
        jsDate(date).asDynamic().toLocaleDateString(js("undefined"), js("({ weekday: 'short', month: 'short', day: 'numeric' })")) as String

    private fun shortDate(date: LocalDate): String =
        jsDate(date).asDynamic().toLocaleDateString(js("undefined"), js("({ month: 'short', day: 'numeric' })")) as String

    private companion object {
        const val AUTO_SYNC_GAP_MS = 10_000.0
        const val SYNC_AFTER_EDIT_MS = 4_000
    }
}

internal fun el(tag: String, cls: String? = null, text: String? = null, build: HTMLElement.() -> Unit = {}): HTMLElement {
    val element = document.createElement(tag) as HTMLElement
    if (cls != null) element.className = cls
    if (text != null) element.textContent = text
    element.build()
    return element
}

internal fun button(label: String, cls: String? = null, build: HTMLElement.() -> Unit = {}): HTMLElement =
    el("button", cls, label) {
        setAttribute("type", "button")
        build()
    }

internal fun HTMLElement.add(child: HTMLElement) {
    appendChild(child)
}

internal fun HTMLElement.clear() {
    while (firstChild != null) removeChild(firstChild!!)
}

internal fun HTMLElement.onClick(action: () -> Unit) {
    addEventListener("click", { action() })
}
