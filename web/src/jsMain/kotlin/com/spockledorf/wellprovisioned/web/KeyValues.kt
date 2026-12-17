package com.spockledorf.wellprovisioned.web

import kotlin.js.Promise
import kotlinx.coroutines.await

/**
 * The web app's storage: a few named values. Values are anything the browser can store as is:
 * strings, numbers and the sync key (a CryptoKey the page can use but never read).
 */
internal interface KeyValues {
    suspend fun get(key: String): Any?

    /** Writes every entry at once: all of them are saved, or none (a null value deletes). */
    suspend fun putAll(entries: Map<String, Any?>)
}

/** [KeyValues] in IndexedDB: one database, one object store. It stays on this phone, also offline. */
internal class IndexedDbValues(private val name: String = "well-provisioned") : KeyValues {
    private var db: dynamic = null

    private suspend fun open(): dynamic {
        if (db != null) return db
        val request: dynamic = js("indexedDB").open(name, VERSION)
        request.onupgradeneeded = { _: dynamic ->
            val database: dynamic = request.result
            if (!(database.objectStoreNames.contains(STORE) as Boolean)) database.createObjectStore(STORE)
        }
        val opened: dynamic = settle<dynamic>(request).await()
        db = opened
        return opened
    }

    override suspend fun get(key: String): Any? {
        val database: dynamic = open()
        val store = database.transaction(STORE, "readonly").objectStore(STORE)
        val value: dynamic = settle<dynamic>(store.get(key)).await()
        return if (value === undefined) null else value
    }

    override suspend fun putAll(entries: Map<String, Any?>) {
        val database: dynamic = open()
        val transaction: dynamic = database.transaction(STORE, "readwrite")
        val store = transaction.objectStore(STORE)
        entries.forEach { (key, value) -> if (value == null) store.delete(key) else store.put(value, key) }
        Promise<Unit> { resolve, reject ->
            transaction.oncomplete = { _: dynamic -> resolve(Unit) }
            transaction.onerror = { _: dynamic -> reject(Error("Storage failed")) }
            transaction.onabort = { _: dynamic -> reject(Error("Storage failed")) }
        }.await()
    }

    /** An IndexedDB request as a promise. */
    private fun <T> settle(request: dynamic): Promise<T> = Promise { resolve, reject ->
        request.onsuccess = { _: dynamic -> resolve(request.result.unsafeCast<T>()) }
        request.onerror = { _: dynamic -> reject(Error("Storage failed")) }
    }

    private companion object {
        const val VERSION = 1
        const val STORE = "values"
    }
}

/** [KeyValues] in memory, for tests. */
internal class MemoryValues : KeyValues {
    val values: MutableMap<String, Any?> = mutableMapOf()

    override suspend fun get(key: String): Any? = values[key]

    override suspend fun putAll(entries: Map<String, Any?>) {
        entries.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
    }
}
