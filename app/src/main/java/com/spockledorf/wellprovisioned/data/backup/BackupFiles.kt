package com.spockledorf.wellprovisioned.data.backup

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads and writes backup files the user picked with the system file picker. */
public class BackupFiles @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** Writes [text] to [uri], replacing what was there. */
    public suspend fun write(uri: Uri, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No stream for $uri")
            stream.bufferedWriter().use { it.write(text) }
        }
    }

    /** Reads [uri] as text, refusing anything larger than [MAX_BYTES]. */
    public suspend fun read(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("No stream for $uri")
            stream.use { input ->
                val bytes = input.readNBytesCompat(MAX_BYTES + 1)
                if (bytes.size > MAX_BYTES) throw IOException("File is too large to be a backup")
                bytes.toString(Charsets.UTF_8)
            }
        }
    }

    private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER)
        while (out.size() < limit) {
            val n = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private companion object {
        /** Far above any real backup; stops a wrong pick from filling memory. */
        const val MAX_BYTES = 50 * 1024 * 1024
        const val BUFFER = 64 * 1024
    }
}
