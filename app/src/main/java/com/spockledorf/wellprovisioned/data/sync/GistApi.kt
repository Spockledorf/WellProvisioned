package com.spockledorf.wellprovisioned.data.sync

import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.GistFile
import com.spockledorf.wellprovisioned.domain.sync.GistIds
import com.spockledorf.wellprovisioned.domain.sync.GistJson
import com.spockledorf.wellprovisioned.domain.sync.SyncFormat
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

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
        val rawUrl = parsed.truncatedRawUrl
        return if (rawUrl == null) parsed.file else parsed.file.copy(content = raw(rawUrl))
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
        const val FILE_NAME = SyncFormat.FILE_NAME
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
