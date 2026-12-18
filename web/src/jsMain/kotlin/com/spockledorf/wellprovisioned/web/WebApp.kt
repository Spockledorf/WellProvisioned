package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.platform.LocalDate
import com.spockledorf.wellprovisioned.domain.platform.dateOf
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListText
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import kotlin.js.Date

/** The tabs along the bottom. */
internal enum class Tab { PLAN, SHOP, SYNC }

/**
 * The page: plain HTML elements, rebuilt from the data on every change (the data is small). Text,
 * buttons and fields are the phone's own, so VoiceOver, text size and dark mode work as in Safari.
 */
internal class WebApp(private val app: AppData, private val values: KeyValues) {
    private val scope = MainScope()
    private val sync = WebSync(values, app, FetchGists(), now = { Date.now() }, onChange = { render() })
    private var tab = Tab.PLAN
    private var weekOffset = 0L
    private var lastAutoSync = 0.0
    private var syncAfterEdit: Int? = null
    private var alreadyHaveOpen = false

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
            autoSync()
        }
        // Opening the app again from the home screen: sync, as Android does when the app comes back.
        // Leaving it with changes not yet synced: sync them now, as Android does on leaving.
        document.addEventListener("visibilitychange", {
            if (document.asDynamic().visibilityState == "visible") {
                scope.launch { autoSync() }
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

    private fun toggleBought(itemId: String) {
        scope.launch {
            if (!app.edit { Edits.toggleBought(it, itemId, Date.now().toLong()) }) return@launch
            render()
            // The item moves within its aisle; keep VoiceOver and the keyboard on it.
            (document.getElementById(itemBoxId(itemId)) as HTMLElement?)?.asDynamic()?.focus(js("({ preventScroll: true })"))
            scheduleSync()
        }
    }

    fun render() {
        title.textContent = when (tab) {
            Tab.PLAN -> Strings.TAB_PLAN
            Tab.SHOP -> Strings.SHOP_TITLE
            Tab.SYNC -> Strings.SYNC_TITLE
        }
        renderTabs()
        content.clear()
        when (tab) {
            Tab.PLAN -> renderPlan()
            Tab.SHOP -> renderShop()
            Tab.SYNC -> renderSync()
        }
    }

    private fun renderTabs() {
        tabs.clear()
        listOf(Tab.PLAN to Strings.TAB_PLAN, Tab.SHOP to Strings.TAB_SHOP, Tab.SYNC to Strings.TAB_SYNC).forEach { (which, label) ->
            tabs.add(button(label) {
                if (which == tab) setAttribute("aria-current", "page")
                onClick {
                    tab = which
                    notice = null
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
        val data = app.data
        val range = Views.week(data, today(), weekOffset)
        content.add(el("div", "week-bar") {
            add(button("‹", "icon") {
                setAttribute("aria-label", Strings.PREVIOUS_WEEK)
                onClick { weekOffset--; render() }
            })
            add(el("h2", "week-range", "${shortDate(range.start)} – ${shortDate(range.end)}"))
            add(button("›", "icon") {
                setAttribute("aria-label", Strings.NEXT_WEEK)
                onClick { weekOffset++; render() }
            })
        })
        if (weekOffset != 0L) content.add(button(Strings.THIS_WEEK, "text") { onClick { weekOffset = 0; render() } })
        val today = today().toString()
        Views.planDays(data, range).forEach { day ->
            content.add(el("section", "day") {
                val isToday = day.date.toString() == today
                add(el("h3", text = dayLabel(day.date) + if (isToday) " · ${Strings.TODAY}" else ""))
                if (isToday) classList.add("today")
                add(el("ul", "slots") {
                    day.cells.forEach { cell ->
                        add(el("li") {
                            add(el("span", "slot", Strings.slot(cell.slot)))
                            val text = cell.entry?.let { Views.entryText(data, it) }
                            add(el("span", if (text == null) "entry none" else "entry", text ?: Strings.EMPTY_SLOT))
                        })
                    }
                })
            })
        }
        content.add(el("p", "note", Strings.PLAN_NOTE))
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
