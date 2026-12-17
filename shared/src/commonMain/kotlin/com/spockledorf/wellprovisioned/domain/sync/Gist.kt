package com.spockledorf.wellprovisioned.domain.sync

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

// The gist as sync sees it, shared by the Android app and the web app (each has its own HTTPS client).

/** Why a sync, or setting sync up, did not work. Nothing is changed when one of these happens. */
public enum class SyncProblem {
    NO_CONNECTION,
    TOKEN_REFUSED,
    GIST_NOT_FOUND,
    WRONG_PASSPHRASE,
    NOT_A_SYNC_FILE,
    NEWER_VERSION,

    /** This device can no longer open its stored token and passphrase: set sync up again. */
    NEEDS_SETUP,
    FAILED,
}

/** The sync file as a gist version holds it. [content] is null when the gist has no sync file. */
public data class GistFile(
    val gistId: String,
    /** Version ids, newest first; the first is this version. Used to notice concurrent uploads. */
    val history: List<String>,
    val content: String?,
) {
    public val version: String get() = history.first()
}

/** Why a gist call failed. */
public class GistException(public val problem: SyncProblem) : Exception(problem.name)

/** Reading the Gist API's JSON. */
public object GistJson {
    public class Parsed(public val file: GistFile, public val truncatedRawUrl: String?)

    private val json = Json { ignoreUnknownKeys = true }

    /** What an unsuccessful answer means; [header] reads the answer's headers. */
    public fun problemFor(code: Int, header: (String) -> String?): SyncProblem {
        // GitHub's rate limits (403 with no requests left or a wait, or 429): not the token's fault.
        val limited = code == TOO_MANY_REQUESTS ||
            (code == FORBIDDEN && (header("x-ratelimit-remaining") == "0" || header("retry-after") != null))
        // A classic token lists its scopes; without "gist", GitHub answers gist writes with 404.
        val scopes = header("x-oauth-scopes")
        val lacksGistScope = scopes != null && scopes.split(',').none { it.trim() == "gist" }
        return when {
            limited -> SyncProblem.FAILED
            code == UNAUTHORIZED || code == FORBIDDEN -> SyncProblem.TOKEN_REFUSED
            code == NOT_FOUND && lacksGistScope -> SyncProblem.TOKEN_REFUSED
            code == NOT_FOUND -> SyncProblem.GIST_NOT_FOUND
            else -> SyncProblem.FAILED
        }
    }

    private const val UNAUTHORIZED = 401
    private const val FORBIDDEN = 403
    private const val NOT_FOUND = 404
    private const val TOO_MANY_REQUESTS = 429

    public fun parse(answer: String): Parsed {
        try {
            val root = json.parseToJsonElement(answer).jsonObject
            val id = root.string("id") ?: throw GistException(SyncProblem.FAILED)
            val history = (root["history"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.string("version") }
            if (history.isEmpty()) throw GistException(SyncProblem.FAILED)
            val file = (root["files"] as? JsonObject)?.get(SyncFormat.FILE_NAME) as? JsonObject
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
public object GistIds {
    private val hex = Regex("^[0-9a-fA-F]{8,64}$")

    public fun isValid(id: String): Boolean = hex.matches(id)

    /** The id from "abc123…", "abc1 23…" (as [grouped] shows it) or "https://gist.github.com/user/abc123…", or null. */
    public fun parse(input: String): String? {
        val last = input.filterNot(Char::isWhitespace).trimEnd('/').substringAfterLast('/').substringBefore('#').substringBefore('?')
        return last.takeIf(::isValid)?.lowercase()
    }

    /** [id] in groups of four, easier to read across to another device: "aa11 bb22 …". */
    public fun grouped(id: String): String = id.chunked(GROUP).joinToString(" ")

    private const val GROUP = 4
}
