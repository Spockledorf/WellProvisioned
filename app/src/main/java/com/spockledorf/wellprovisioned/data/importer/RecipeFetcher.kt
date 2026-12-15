package com.spockledorf.wellprovisioned.data.importer

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import java.nio.charset.Charset
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What fetching a recipe page gave. */
public sealed interface FetchResult {
    public data class Page(val html: String, val url: String) : FetchResult

    /** Not a web link we can open (only http and https, fetched as https). */
    public data object NotALink : FetchResult

    /** No internet, or the site could not be reached. */
    public data object NoConnection : FetchResult

    /** The site answered with an error, or with something other than a web page. */
    public data object Failed : FetchResult
}

/** Fetches one web page. The app's only network use (M9: "Import from link", on the user's tap). */
public fun interface RecipeFetcher {
    public suspend fun fetch(link: String): FetchResult
}

/**
 * One HTTPS GET with timeouts, reading at most [MAX_BYTES] (recipe data sits near the top of a
 * page). Plain http links are asked for over https instead; no cookies, no other requests.
 */
public class HttpsRecipeFetcher @Inject constructor() : RecipeFetcher {

    override suspend fun fetch(link: String): FetchResult = withContext(Dispatchers.IO) {
        val url = toHttps(link) ?: return@withContext FetchResult.NotALink
        val connection = try {
            url.openConnection() as HttpURLConnection
        } catch (_: IOException) {
            return@withContext FetchResult.NoConnection
        }
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = true
            connection.useCaches = false
            connection.setRequestProperty("Accept", "text/html,application/xhtml+xml")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val code = connection.responseCode
            // Redirects never leave https (HttpURLConnection does not follow a switch to http).
            if (code !in 200..299 || connection.url.protocol != "https") return@withContext FetchResult.Failed
            val type = connection.contentType.orEmpty().lowercase()
            if (type.isNotEmpty() && "html" !in type) return@withContext FetchResult.Failed
            val bytes = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(BUFFER_BYTES)
                while (out.size() < MAX_BYTES) {
                    val read = input.read(buffer, 0, minOf(buffer.size, MAX_BYTES - out.size()))
                    if (read < 0) break
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
            FetchResult.Page(String(bytes, charsetOf(type)), connection.url.toString())
        } catch (_: UnknownHostException) {
            FetchResult.NoConnection
        } catch (_: SocketTimeoutException) {
            FetchResult.NoConnection
        } catch (_: IOException) {
            FetchResult.NoConnection
        } finally {
            connection.disconnect()
        }
    }

    private fun charsetOf(contentType: String): Charset {
        val name = contentType.substringAfter("charset=", "").substringBefore(';').trim().trim('"')
        return runCatching { Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
    }

    internal companion object {
        const val MAX_BYTES = 2 * 1024 * 1024
        const val TIMEOUT_MS = 15_000
        const val BUFFER_BYTES = 16 * 1024
        const val USER_AGENT = "Mozilla/5.0 (Android) WellProvisioned recipe import"

        /** The link as an https URL, or null if it is not a web link. */
        fun toHttps(link: String): URL? {
            val trimmed = link.trim()
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val scheme = uri.scheme ?: return null
            if (scheme.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank()) return null
            return runCatching { URI("https" + trimmed.substring(scheme.length)).toURL() }.getOrNull()
        }
    }
}
