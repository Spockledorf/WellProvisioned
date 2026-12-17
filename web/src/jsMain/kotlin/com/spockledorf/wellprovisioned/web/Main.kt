package com.spockledorf.wellprovisioned.web

import kotlinx.browser.window

/** The web app's entry point (docs/PLAN.md, M11). */
public fun main() {
    // The tests load this module in Node.js, which has no page.
    if (js("typeof document === 'undefined'") as Boolean) return
    // Offline: the service worker keeps the app's files, so it opens with no connection.
    val workers = window.navigator.asDynamic().serviceWorker
    if (workers != undefined) workers.register("sw.js").catch { _: dynamic -> }
    val values = IndexedDbValues()
    WebApp(AppData(values), values).start()
}
