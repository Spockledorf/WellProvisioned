package com.spockledorf.wellprovisioned.domain.sync

/** Rows after [ThreeWayMerge.dedupe], and which dropped id was replaced by which kept id. */
public data class Deduped<T>(val rows: List<T>, val replaced: Map<String, String>)

/**
 * The generic sync rules of docs/SYNC_SPEC.md: a three-way merge of base (last synced), local
 * (this device) and remote (the gist), and the resolution of duplicates.
 */
public object ThreeWayMerge {

    /**
     * One row (section 2). A side that changed wins over one that did not; an edit wins over a
     * delete; when both edited, the newer [updatedAt] wins, and a tie or a missing time keeps local.
     * Null means the row is absent on that side (deleted, or never there).
     */
    public fun <T : Any> pick(base: T?, local: T?, remote: T?, updatedAt: (T) -> Long?): T? = when {
        local == remote -> local
        local == base -> remote
        remote == base -> local
        local == null -> remote
        remote == null -> local
        else -> {
            val l = updatedAt(local)
            val r = updatedAt(remote)
            if (l != null && r != null && r > l) remote else local
        }
    }

    /** A whole table, keyed by id: every id on any side goes through [pick]. */
    public fun <K, T : Any> rows(
        base: Map<K, T>,
        local: Map<K, T>,
        remote: Map<K, T>,
        updatedAt: (T) -> Long?,
    ): Map<K, T> {
        val ids = LinkedHashSet<K>(base.size + local.size + remote.size).apply {
            addAll(base.keys)
            addAll(local.keys)
            addAll(remote.keys)
        }
        val merged = LinkedHashMap<K, T>(ids.size)
        for (id in ids) pick(base[id], local[id], remote[id], updatedAt)?.let { merged[id] = it }
        return merged
    }

    /** One setting (section 3): the side that changed wins; if both changed, local wins. */
    public fun <T> value(base: T, local: T, remote: T): T = if (local == base) remote else local

    /**
     * Keeps one row per [key] (section 5). The kept row is the newer by [updatedAt] when both have
     * a time, else the one whose id [inBase], else the smaller id, so every device chooses alike.
     * Order is kept: each kept row stays where the first row of its key was.
     */
    public fun <T : Any> dedupe(
        rows: Collection<T>,
        id: (T) -> String,
        key: (T) -> Any,
        inBase: (String) -> Boolean,
        updatedAt: (T) -> Long?,
    ): Deduped<T> {
        val groups = rows.groupByTo(LinkedHashMap(), key)
        if (groups.size == rows.size) return Deduped(rows.toList(), emptyMap())
        val order = Comparator<T> { a, b ->
            val timeA = updatedAt(a)
            val timeB = updatedAt(b)
            val baseA = inBase(id(a))
            when {
                timeA != null && timeB != null && timeA != timeB -> timeB.compareTo(timeA)
                baseA != inBase(id(b)) -> if (baseA) -1 else 1
                else -> id(a).compareTo(id(b))
            }
        }
        val kept = ArrayList<T>(groups.size)
        val replaced = LinkedHashMap<String, String>()
        for (group in groups.values) {
            val winner = group.sortedWith(order).first()
            kept += winner
            group.filter { it !== winner }.forEach { replaced[id(it)] = id(winner) }
        }
        return Deduped(kept, replaced)
    }
}
