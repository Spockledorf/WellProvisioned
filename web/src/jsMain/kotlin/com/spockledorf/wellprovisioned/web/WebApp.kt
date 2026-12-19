package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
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
    private var cleared: BackupPlanEntry? = null
    private var planScroll = 0.0
    private var recipeQuery = ""
    private var favoritesOnly = false
    private var openRecipe: String? = null
    private var recipesScroll = 0.0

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
        if (editing != null || tokenInput.isNotEmpty() || gistInput.isNotEmpty() || passphraseInput.isNotEmpty()) return false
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
                    tab = which
                    notice = null
                    editing = null
                    cleared = null
                    openRecipe = null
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
                onClick { weekOffset--; cleared = null; render() }
            })
            add(el("h2", "week-range", "${shortDate(range.start)} – ${shortDate(range.end)}"))
            add(button("›", "icon") {
                setAttribute("aria-label", Strings.NEXT_WEEK)
                onClick { weekOffset++; cleared = null; render() }
            })
        })
        if (weekOffset != 0L) content.add(button(Strings.THIS_WEEK, "text") { onClick { weekOffset = 0; cleared = null; render() } })
        cleared?.let { entry ->
            content.add(el("div", "undo-bar") {
                setAttribute("role", "status")
                add(el("span", text = Strings.cleared(entry.slot)))
                add(button(Strings.UNDO, "text") {
                    onClick {
                        cleared = null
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
                    day.cells.forEach { cell ->
                        val text = cell.entry?.let { Views.entryText(data, it) }
                        add(el("li") {
                            add(button("", "cell") {
                                id = cellId(day.date, cell.slot)
                                setAttribute("aria-label", Strings.cellLabel(label, cell.slot, text))
                                add(el("span", "slot", Strings.slot(cell.slot)))
                                add(el("span", if (text == null) "entry none" else "entry", text ?: Strings.ADD_MEAL))
                                onClick { openEditor(day.date, cell.slot) }
                            })
                        })
                    }
                })
            })
        }
        content.add(el("p", "note", Strings.PLAN_NOTE))
    }

    /** What is being chosen in the slot editor; kept apart from the data so switching kind keeps the text. */
    private class SlotEdit(val date: LocalDate, val slot: MealSlot, entry: BackupPlanEntry?) {
        var type: MealEntryType = entry?.type ?: MealEntryType.RECIPE
        var query = ""
        var note = if (entry?.type == MealEntryType.NOTE) entry.text.orEmpty() else ""
        var eatOut = if (entry?.type == MealEntryType.EAT_OUT) entry.text.orEmpty() else ""
        var leftoversFrom: String? = entry?.leftoversFromEntryId
        var noteError = false
    }

    private fun openEditor(date: LocalDate, slot: MealSlot) {
        planScroll = window.scrollY
        cleared = null
        editing = SlotEdit(date, slot, Edits.entryIn(app.data, date.toString(), slot))
        render()
        window.scrollTo(0.0, 0.0)
        (document.querySelector(".editor-bar button") as HTMLElement?)?.focus()
    }

    private fun closeEditor() {
        val edit = editing ?: return
        editing = null
        render()
        window.scrollTo(0.0, planScroll)
        (document.getElementById(cellId(edit.date, edit.slot)) as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })"))
    }

    /** Saves [meal] in the slot being edited and goes back to the plan. */
    private fun saveMeal(edit: SlotEdit, meal: Edits.Meal) {
        change({ Edits.setMeal(it, edit.date.toString(), edit.slot, meal, Date.now().toLong()) }) { closeEditor() }
    }

    private fun renderSlotEditor(edit: SlotEdit) {
        val data = app.data
        val entry = Edits.entryIn(data, edit.date.toString(), edit.slot)
        content.add(el("div", "editor-bar") {
            add(button("‹", "icon") {
                setAttribute("aria-label", Strings.BACK_TO_PLAN)
                onClick { closeEditor() }
            })
            add(el("h2", text = "${Strings.slot(edit.slot)} · ${dayLabel(edit.date)}"))
        })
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
            content.add(button(Strings.CLEAR, "danger") {
                onClick {
                    var removed: BackupPlanEntry? = null
                    change({ data -> Edits.clearSlot(data, edit.date.toString(), edit.slot).also { removed = it.second }.first }) {
                        cleared = removed
                        closeEditor()
                    }
                }
            })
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
        change({ Edits.changeServings(it, edit.date.toString(), edit.slot, delta, Date.now().toLong()) }) {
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

    private fun renderRecipes() {
        if (noData()) return
        openRecipe?.let {
            renderRecipePage(it)
            return
        }
        val data = app.data
        if (data.recipes.isEmpty()) {
            content.add(el("section", "empty") {
                add(el("h2", text = Strings.RECIPES_EMPTY_TITLE))
                add(el("p", text = Strings.RECIPES_EMPTY_MESSAGE))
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
        })
        fillRecipeList(results)
        content.add(results)
        content.add(el("p", "note", Strings.RECIPES_NOTE))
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

    private fun closeRecipePage() {
        val id = openRecipe ?: return
        openRecipe = null
        render()
        window.scrollTo(0.0, recipesScroll)
        (document.getElementById("recipe-$id") as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })"))
    }

    private fun renderRecipePage(recipeId: String) {
        val page = Views.recipePage(app.data, recipeId)
        content.add(el("div", "editor-bar") {
            add(button("‹", "icon") {
                setAttribute("aria-label", Strings.BACK_TO_RECIPES)
                onClick { closeRecipePage() }
            })
            if (page != null) {
                add(el("span", "spacer"))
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
            page.sourceUrl?.let {
                add(el("h3", text = Strings.SOURCE))
                add(el("p", "source", it))
            }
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
