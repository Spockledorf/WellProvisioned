package com.spockledorf.wellprovisioned.data.sync

import com.spockledorf.wellprovisioned.domain.sync.GistException
import com.spockledorf.wellprovisioned.domain.sync.GistFile
import com.spockledorf.wellprovisioned.domain.sync.SyncProblem
import javax.inject.Inject
import javax.inject.Singleton

/** An in-memory gist for tests: every upload is a version, like GitHub keeps them. */
@Singleton
internal class FakeGistApi @Inject constructor() : GistApi {
    var offline = false
    var acceptedToken = TOKEN
    val versions = mutableListOf<String>()
    var updates = 0

    /** Runs once, just before the next update arrives: another device uploading at the same moment. */
    var beforeNextUpdate: (() -> Unit)? = null
    var creates = 0

    val latest: String get() = versions.last()

    override suspend fun create(token: String, content: String): GistFile {
        check(token)
        creates++
        versions.clear()
        versions += content
        return file(versions.lastIndex)
    }

    override suspend fun read(token: String, gistId: String, version: String?): GistFile {
        check(token)
        if (versions.isEmpty() || gistId != GIST_ID) throw GistException(SyncProblem.GIST_NOT_FOUND)
        val index = version?.let { v -> versions.indices.firstOrNull { versionId(it) == v } } ?: versions.lastIndex
        return file(index)
    }

    override suspend fun update(token: String, gistId: String, content: String): GistFile {
        check(token)
        if (versions.isEmpty() || gistId != GIST_ID) throw GistException(SyncProblem.GIST_NOT_FOUND)
        beforeNextUpdate?.also { beforeNextUpdate = null }?.invoke()
        versions += content
        updates++
        return file(versions.lastIndex)
    }

    /** Another device's upload. */
    fun push(content: String) {
        versions += content
    }

    private fun check(token: String) {
        if (offline) throw GistException(SyncProblem.NO_CONNECTION)
        if (token != acceptedToken) throw GistException(SyncProblem.TOKEN_REFUSED)
    }

    private fun file(index: Int) = GistFile(GIST_ID, (index downTo 0).map(::versionId), versions[index])

    private fun versionId(index: Int) = "%040x".format(index + 1)

    companion object {
        const val GIST_ID = "aa11bb22cc33dd44ee55"
        const val TOKEN = "test-token"
    }
}

/** Not a Keystore: tests only need the round trip. */
internal class FakeSecretBox @Inject constructor() : SecretBox {
    override fun seal(plain: String): String = "sealed:" + plain.reversed()

    override fun open(sealed: String): String? = sealed.removePrefix("sealed:").takeIf { sealed.startsWith("sealed:") }?.reversed()
}
