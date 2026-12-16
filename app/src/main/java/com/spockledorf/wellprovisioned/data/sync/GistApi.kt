package com.spockledorf.wellprovisioned.data.sync

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** The sync file as a gist version holds it. [content] is null when the gist has no sync file. */
internal data class GistFile(
    val gistId: String,
    /** Version ids, newest first; the first is this version. Used to notice concurrent uploads. */
    val history: List<String>,
    val content: String?,
) {
    val version: String get() = history.first()
}

/** Why a gist call failed. */
internal class GistException(val problem: SyncProblem) : Exception(problem.name)

/** The few gist calls sync needs. Implementations throw [GistException]. */
internal interface GistApi {
    suspend fun create(token: String, content: String): GistFile

    /** The latest version, or the given [version]. */
    suspend fun read(token: String, gistId: String, version: String? = null): GistFile

    suspend fun update(token: String, gistId: String, content: String): GistFile
}

/**
 * The GitHub Gist API over HTTPS with the platform HTTP client: `api.github.com`, and for a file
 * over 1 MB its raw URL on `gist.githubusercontent.com`. No other host. M10's only network use
 * besides "Import from link".
 */
internal class HttpsGistApi @Inject constructor() : GistApi {

    override suspend fun create(token: String, content: String): GistFile {
        val body = buildJsonObject {
            put("description", DESCRIPTION)
            put("public", false)
            putJsonObject("files") { putJsonObject(FILE_NAME) { put("content", content) } }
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
        val body = buildJsonObject { putJsonObject("files") { putJsonObject(FILE_NAME) { put("content", content) } } }
        return gist(call("PATCH", "$API/gists/$gistId", token, body.toString()))
    }

    /** Parses a gist answer; a truncated file (over 1 MB) is read from its raw URL. */
    private suspend fun gist(answer: String): GistFile {
        val parsed = GistJson.parse(answer)
        return if (parsed.truncatedRawUrl == null) parsed.file else parsed.file.copy(content = raw(parsed.truncatedRawUrl))
    }

    private suspend fun raw(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull()
        if (uri?.scheme != "https" || uri.host != RAW_HOST) throw GistException(SyncProblem.FAILED)
        // A secret gist's raw URL needs no token, so the token is not sent to this host.
        return call("GET", url, null, null, accept = "text/plain")
    }

    private suspend fun call(method: String, url: String, token: String?, body: String?, accept: String = ACCEPT): String =
        withContext(Dispatchers.IO) {
            val connection = try {
                URL(url).openConnection() as HttpURLConnection
            } catch (_: IOException) {
                throw GistException(SyncProblem.NO_CONNECTION)
            }
            try {
                connection.requestMethod = method
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.setRequestProperty("Accept", accept)
                if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
                connection.setRequestProperty("X-GitHub-Api-Version", API_VERSION)
                connection.setRequestProperty("User-Agent", USER_AGENT)
                if (body != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                if (code in 200..299) connection.inputStream.use(::readCapped)
                else throw GistException(GistJson.problemFor(code, connection::getHeaderField))
            } catch (e: GistException) {
                throw e
            } catch (_: IOException) {
                throw GistException(SyncProblem.NO_CONNECTION)
            } finally {
                connection.disconnect()
            }
        }

    private fun readCapped(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_BYTES)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_BYTES) throw GistException(SyncProblem.FAILED)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        const val FILE_NAME = "well-provisioned-sync.json"
        private const val DESCRIPTION = "Well Provisioned sync (encrypted)"
        private const val API = "https://api.github.com"
        private const val RAW_HOST = "gist.githubusercontent.com"
        private const val ACCEPT = "application/vnd.github+json"
        private const val API_VERSION = "2022-11-28"
        private const val USER_AGENT = "WellProvisioned-Android"
        private const val TIMEOUT_MS = 20_000
        private const val BUFFER_BYTES = 16 * 1024
        private const val MAX_BYTES = 20 * 1024 * 1024
    }
}

/** Reading the Gist API's JSON. */
internal object GistJson {
    class Parsed(val file: GistFile, val truncatedRawUrl: String?)

    private val json = Json { ignoreUnknownKeys = true }

    /** What an unsuccessful answer means; [header] reads the answer's headers. */
    fun problemFor(code: Int, header: (String) -> String?): SyncProblem {
        // GitHub's rate limits (403 with no requests left or a wait, or 429): not the token's fault.
        val limited = code == TOO_MANY_REQUESTS ||
            (code == HttpURLConnection.HTTP_FORBIDDEN && (header("x-ratelimit-remaining") == "0" || header("retry-after") != null))
        // A classic token lists its scopes; without "gist", GitHub answers gist writes with 404.
        val scopes = header("x-oauth-scopes")
        val lacksGistScope = scopes != null && scopes.split(',').none { it.trim() == "gist" }
        return when {
            limited -> SyncProblem.FAILED
            code == HttpURLConnection.HTTP_UNAUTHORIZED || code == HttpURLConnection.HTTP_FORBIDDEN -> SyncProblem.TOKEN_REFUSED
            code == HttpURLConnection.HTTP_NOT_FOUND && lacksGistScope -> SyncProblem.TOKEN_REFUSED
            code == HttpURLConnection.HTTP_NOT_FOUND -> SyncProblem.GIST_NOT_FOUND
            else -> SyncProblem.FAILED
        }
    }

    private const val TOO_MANY_REQUESTS = 429

    fun parse(answer: String): Parsed {
        try {
            val root = json.parseToJsonElement(answer).jsonObject
            val id = root.string("id") ?: throw GistException(SyncProblem.FAILED)
            val history = (root["history"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.string("version") }
            if (history.isEmpty()) throw GistException(SyncProblem.FAILED)
            val file = (root["files"] as? JsonObject)?.get(HttpsGistApi.FILE_NAME) as? JsonObject
            val truncated = (file?.get("truncated") as? JsonPrimitive)?.booleanOrNull == true
            return Parsed(
                GistFile(id, history, file?.string("content")),
                if (truncated) file.string("raw_url") else null,
            )
        } catch (_: SerializationException) {
            throw GistException(SyncProblem.FAILED)
        } catch (_: IllegalArgumentException) {
            throw GistException(SyncProblem.FAILED)
        }
    }

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

/** Gist ids and version ids are hex; a pasted gist link works too. */
internal object GistIds {
    private val hex = Regex("^[0-9a-fA-F]{8,64}$")

    fun isValid(id: String): Boolean = hex.matches(id)

    /** The id from "abc123…", "abc1 23…" (as [grouped] shows it) or "https://gist.github.com/user/abc123…", or null. */
    fun parse(input: String): String? {
        val last = input.filterNot(Char::isWhitespace).trimEnd('/').substringAfterLast('/').substringBefore('#').substringBefore('?')
        return last.takeIf(::isValid)?.lowercase()
    }

    /** [id] in groups of four, easier to read across to another device: "aa11 bb22 …". */
    fun grouped(id: String): String = id.chunked(GROUP).joinToString(" ")

    private const val GROUP = 4
}
