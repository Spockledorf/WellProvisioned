// M11 spike, plain HTML written in Kotlin/JS. Throwaway: it answers "does this work well on the iPhone?"
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import kotlin.js.Date
import kotlin.js.Promise

private val app: HTMLElement get() = document.getElementById("app") as HTMLElement
private val spike: dynamic get() = window.asDynamic().wpSpike

fun main() {
    features()
    checklist()
    cryptoTest()
    wakeLock()
    window.addEventListener("load", {
        window.setTimeout({ size() }, 500)
    })
}

private fun el(tag: String, text: String? = null): HTMLElement {
    val e = document.createElement(tag) as HTMLElement
    if (text != null) e.textContent = text
    return e
}

private fun section(title: String, intro: String): HTMLElement {
    val s = el("section")
    s.appendChild(el("h2", title))
    s.appendChild(el("p", intro))
    app.appendChild(s)
    return s
}

private fun yes(b: Boolean): String = if (b) "yes" else "no"

private fun features() {
    val nav: dynamic = window.navigator
    val standalone = nav.standalone == true || window.matchMedia("(display-mode: standalone)").matches
    val rows = listOf(
        "iOS / browser" to (nav.userAgent as String),
        "Encryption (Web Crypto)" to yes(js("!!(window.crypto && window.crypto.subtle)") as Boolean),
        "Built-in gzip (needs iOS 16.4)" to yes(js("typeof CompressionStream === 'function'") as Boolean),
        "Screen wake lock (needs iOS 16.4)" to yes(js("'wakeLock' in navigator") as Boolean),
        "Storage (IndexedDB)" to yes(js("!!window.indexedDB") as Boolean),
        "Offline (service worker)" to yes(js("'serviceWorker' in navigator") as Boolean),
        "Compose Wasm (needs iOS 18.2)" to yes(spike.wasmGc() as Boolean),
        "Opened from the home screen" to yes(standalone),
        "Online now" to yes(nav.onLine as Boolean),
    )
    val s = section("What this phone supports", "Take a screenshot of this table and send it to Claude.")
    val table = el("table")
    rows.forEach { (name, value) ->
        val tr = el("tr")
        tr.appendChild(el("td", name))
        val v = el("td", value)
        if (value == "yes" || value == "no") v.className = value
        tr.appendChild(v)
        table.appendChild(tr)
    }
    s.appendChild(table)
}

// IndexedDB through plain callbacks wrapped in promises.
private fun <T> request(r: dynamic): Promise<T> = Promise { resolve, reject ->
    r.onsuccess = { _: dynamic -> resolve(r.result.unsafeCast<T>()) }
    r.onerror = { _: dynamic -> reject(Error("IndexedDB request failed")) }
}

private fun openDb(): Promise<dynamic> {
    val r: dynamic = window.asDynamic().indexedDB.open("wp-spike", 1)
    r.onupgradeneeded = { _: dynamic -> r.result.createObjectStore("items", js("({ keyPath: 'id' })")) }
    return request(r)
}

private fun items(db: dynamic, mode: String): dynamic = db.transaction("items", mode).objectStore("items")

private fun checklist() {
    val s = section(
        "Typing and a checklist",
        "Add a few items and tick some. Then close the app, turn on airplane mode and open it again: they should still be here.",
    )
    val form = el("form")
    val field = el("div")
    val label = el("label", "Item")
    label.setAttribute("for", "item")
    val input = document.createElement("input") as HTMLInputElement
    input.id = "item"
    input.type = "text"
    input.setAttribute("autocomplete", "off")
    input.setAttribute("enterkeyhint", "done")
    field.appendChild(label)
    field.appendChild(input)
    val add = el("button", "Add")
    add.setAttribute("type", "submit")
    form.appendChild(field)
    form.appendChild(add)
    val list = el("ul")
    s.appendChild(form)
    s.appendChild(list)

    openDb().then<Unit> { db: dynamic ->
        fun row(item: dynamic) {
            val li = el("li")
            val label2 = el("label")
            val box = document.createElement("input") as HTMLInputElement
            box.type = "checkbox"
            box.checked = item.done as Boolean
            box.onchange = {
                item.done = box.checked
                items(db, "readwrite").put(item)
                null
            }
            label2.appendChild(box)
            label2.appendChild(el("span", item.name as String))
            li.appendChild(label2)
            list.appendChild(li)
        }
        request<Array<dynamic>>(items(db, "readonly").getAll()).then { all -> all.forEach { row(it) } }
        form.onsubmit = { e ->
            e.preventDefault()
            val name = input.value.trim()
            if (name.isNotEmpty()) {
                val item: dynamic = js("({})")
                item.id = Date.now().toString()
                item.name = name
                item.done = false
                items(db, "readwrite").put(item)
                row(item)
                input.value = ""
            }
            null
        }
    }
}

private fun button(s: HTMLElement, text: String, action: () -> Promise<String>) {
    val b = el("button", text)
    val out = el("p")
    out.setAttribute("aria-live", "polite")
    b.onclick = {
        out.textContent = "Working…"
        action().then { out.textContent = it }.catch { out.textContent = "Failed: ${it.message}" }
        null
    }
    s.appendChild(b)
    s.appendChild(out)
}

private fun cryptoTest() {
    val s = section(
        "Encryption speed",
        "Sync turns your passphrase into a key with 600,000 rounds, like the Android app. This times it on this phone.",
    )
    button(s, "Run the test") { spike.cryptoTest().unsafeCast<Promise<String>>() }
}

private fun wakeLock() {
    val s = section("Keep the screen on", "Cook mode keeps the screen awake. Tap, then leave the phone alone past its auto-lock time.")
    button(s, "Keep screen on / off") { spike.toggleWakeLock().unsafeCast<Promise<String>>() }
}

private fun size() {
    app.appendChild(el("p", "This page downloaded ${spike.pageSizeKb()} KB (0 once it is cached)."))
}
