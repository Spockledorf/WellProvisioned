package com.spockledorf.wellprovisioned.web

import com.spockledorf.wellprovisioned.domain.backup.BackupFile
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus

/**
 * Changes made on this phone, as the Android app makes them: the same rows change, and `updatedAt`
 * says when, so sync merges them as it merges Android's. Each returns the data unchanged when
 * there is nothing to do. No page code.
 */
internal object Edits {
    /**
     * Checks an item off, or puts it back on the list, as Android's checkbox does. Items under
     * "Already have" have no checkbox there, so they are left alone. A price stays with the item.
     */
    fun toggleBought(data: BackupFile, itemId: String, now: Long): BackupFile {
        val item = data.shoppingItems.firstOrNull { it.id == itemId } ?: return data
        val next = when (item.status) {
            ShoppingStatus.NEED -> ShoppingStatus.BOUGHT
            ShoppingStatus.BOUGHT -> ShoppingStatus.NEED
            ShoppingStatus.HAVE_AT_HOME -> return data
        }
        return data.copy(
            shoppingItems = data.shoppingItems.map { if (it.id == itemId) it.copy(status = next, updatedAt = now) else it },
        )
    }
}
