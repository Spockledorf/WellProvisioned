package com.spockledorf.wellprovisioned.domain.recipes

/**
 * The web address to open for a recipe's source, or null when [source] is not one (a cookbook's
 * name, say) and should stay plain text. Only http and https open: a synced or restored recipe
 * must not be able to start anything but the browser. "www." alone is taken as https.
 */
public fun webLink(source: String?): String? {
    val text = source?.trim().orEmpty()
    if (text.any { it.isWhitespace() || it.isISOControl() }) return null
    val url = if (text.startsWith("www.", ignoreCase = true)) "https://$text" else text
    val afterScheme = listOf("https://", "http://")
        .firstOrNull { url.startsWith(it, ignoreCase = true) }
        ?.let { url.substring(it.length) }
        ?: return null
    val host = afterScheme.takeWhile { it !in "/?#" }
    return url.takeIf { host.isNotEmpty() && !host.equals("www.", ignoreCase = true) }
}
