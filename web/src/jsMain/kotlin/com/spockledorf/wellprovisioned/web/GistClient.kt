package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.GistFile
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import com.spockledorf.wellprovisioned.domain.sync.GistJson
import com.spockledorf.wellprovisioned.domain.sync.SyncFormat
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import kotlin.js.Promise
import kotlinx.coroutines.await
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The gist calls sync needs. Throws [GistException]. */
internal interface Gists {
    suspend fun create(token: String, content: String): GistFile

    suspend fun read(token: String, gistId: String, version: String? = null): GistFile

    suspend fun update(token: String, gistId: String, content: String): GistFile
}

/**
 * The GitHub Gist API with the browser's fetch: `api.github.com`, and for a file over 1 MB its raw
 * URL on `gist.githubusercontent.com` (without the token). No other host; the page's
 * Content-Security-Policy refuses any other too. Mirrors the Android app's HttpsGistApi.
 */
internal class FetchGists : Gists {

    override suspend fun create(token: String, content: String): GistFile {
        val body = buildJsonObject {
            put("description", DESCRIPTION)
            put("public", false)
            putJsonObject("files") { putJsonObject(SyncFormat.FILE_NAME) { put("content", content) } }
        }
        return gist(call("POST", "$API/gists", token, body.toString()))
    }

    override suspend fun read(token: String, gistId: String, version: String?): GistFile {
        if (!GistIds.isValid(gistId) || (version != null && !GistIds.isValid(version))) throw GistException(SyncProblem.GIST_NOT_FOUND)
        val path = if (version == null) "$API/gists/$gistId" else "$API/gists/$gistId/$version"
        return gist(call("GET", path, token, null))
    }

    override suspend fun update(token: String, gistId: String, content: String): GistFile {
        if (!GistIds.isValid(gistId)) throw GistException(SyncProblem.GIST_NOT_FOUND)
        val body = buildJsonObject { putJsonObject("files") { putJsonObject(SyncFormat.FILE_NAME) { put("content", content) } } }
        return gist(call("PATCH", "$API/gists/$gistId", token, body.toString()))
    }

    private suspend fun gist(answer: String): GistFile {
        val parsed = GistJson.parse(answer)
        val rawUrl = parsed.truncatedRawUrl ?: return parsed.file
        val host = runCatching { js("new URL(rawUrl)") }.getOrNull()
        if (host?.protocol != "https:" || host.hostname != RAW_HOST) throw GistException(SyncProblem.FAILED)
        return parsed.file.copy(content = call("GET", rawUrl, null, null, accept = "text/plain"))
    }

    private suspend fun call(method: String, url: String, token: String?, body: String?, accept: String = ACCEPT): String {
        val headers: dynamic = js("({})")
        headers["Accept"] = accept
        if (token != null) {
            headers["Authorization"] = "Bearer $token"
            headers["X-GitHub-Api-Version"] = API_VERSION
        }
        if (body != null) headers["Content-Type"] = "application/json; charset=utf-8"
        val init: dynamic = js("({})")
        init.method = method
        init.headers = headers
        if (body != null) init.body = body
        init.cache = "no-store"
        init.credentials = "omit"
        init.redirect = "error"
        init.referrerPolicy = "no-referrer"
        init.signal = js("AbortSignal.timeout(20000)")
        val response: dynamic = try {
            js("fetch")(url, init).unsafeCast<Promise<dynamic>>().await()
        } catch (_: Throwable) {
            throw GistException(SyncProblem.NO_CONNECTION)
        }
        val status = response.status as Int
        if (status !in 200..299) {
            throw GistException(GistJson.problemFor(status) { name -> response.headers.get(name) as String? })
        }
        val text = try {
            response.text().unsafeCast<Promise<String>>().await()
        } catch (_: Throwable) {
            throw GistException(SyncProblem.NO_CONNECTION)
        }
        if (text.length > MAX_CHARS) throw GistException(SyncProblem.FAILED)
        return text
    }

    private companion object {
        const val DESCRIPTION = "Well Provisioned sync (encrypted)"
        const val API = "https://api.github.com"
        const val RAW_HOST = "gist.githubusercontent.com"
        const val ACCEPT = "application/vnd.github+json"
        const val API_VERSION = "2022-11-28"
        const val MAX_CHARS = 20 * 1024 * 1024
    }
}
