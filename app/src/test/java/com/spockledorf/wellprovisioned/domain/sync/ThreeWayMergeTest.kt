package com.spockledorf.wellprovisioned.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** docs/SYNC_SPEC.md sections 2, 3 and 5: the generic rules. Example numbers match the spec. */
class ThreeWayMergeTest {

    private data class Row(val id: String, val text: String, val updatedAt: Long? = null)

    private fun pick(base: Row?, local: Row?, remote: Row?) = ThreeWayMerge.pick(base, local, remote) { it.updatedAt }

    private val b = Row("1", "base", 100)

    @Test
    fun example1_bothSidesAgree() {
        val same = Row("1", "same", 200)
        assertEquals(same, pick(b, same, same))
        assertNull(pick(b, null, null))
    }

    @Test
    fun example2_onlyTheGistChanged() {
        val r = Row("1", "remote", 200)
        assertEquals(r, pick(b, b, r))
    }

    @Test
    fun example3_onlyThisDeviceChanged() {
        val l = Row("1", "local", 200)
        assertEquals(l, pick(b, l, b))
    }

    @Test
    fun example4and5_addedOnOneSide() {
        val l = Row("1", "local")
        assertEquals(l, pick(null, l, null))
        assertEquals(l, pick(null, null, l))
    }

    @Test
    fun example6and7_deletedOnOneSideUntouchedOnTheOther() {
        assertNull(pick(b, null, b))
        assertNull(pick(b, b, null))
    }

    @Test
    fun example8and9_anEditBeatsADelete() {
        val edited = Row("1", "edited", 200)
        assertEquals(edited, pick(b, null, edited))
        assertEquals(edited, pick(b, edited, null))
    }

    @Test
    fun example10_bothEditedTheNewerWins() {
        val l = Row("1", "local", 300)
        val r = Row("1", "remote", 400)
        assertEquals(r, pick(b, l, r))
        val newerHere = l.copy(updatedAt = 500)
        assertEquals(newerHere, pick(b, newerHere, r))
    }

    @Test
    fun example11_aTieOrNoTimestampsLocalWins() {
        val l = Row("1", "local", 300)
        val r = Row("1", "remote", 300)
        assertEquals(l, pick(b, l, r))
        assertEquals(l.copy(updatedAt = null), pick(b.copy(updatedAt = null), l.copy(updatedAt = null), r.copy(updatedAt = null)))
        // Added on both sides with the same id (first sync): the same rule.
        val newerThere = r.copy(updatedAt = 301)
        assertEquals(newerThere, pick(null, l, newerThere))
    }

    @Test
    fun rowsMergesEveryIdOnEitherSide() {
        val base = mapOf("a" to Row("a", "a"), "b" to Row("b", "b"), "c" to Row("c", "c"))
        val local = mapOf("a" to Row("a", "a2"), "b" to Row("b", "b"), "d" to Row("d", "d"))
        val remote = mapOf("a" to Row("a", "a"), "c" to Row("c", "c3"), "e" to Row("e", "e"))
        val merged = ThreeWayMerge.rows(base, local, remote) { it.updatedAt }
        // a: edited here; b: deleted there; c: deleted here but edited there; d, e: added.
        assertEquals(listOf("a2", "c3", "d", "e"), merged.values.map { it.text }.sorted())
    }

    @Test
    fun example12and13_settingsValues() {
        assertEquals("remote", ThreeWayMerge.value("base", "base", "remote"))
        assertEquals("local", ThreeWayMerge.value("base", "local", "base"))
        assertEquals("local", ThreeWayMerge.value("base", "local", "remote"))
        assertEquals("same", ThreeWayMerge.value("base", "same", "same"))
    }

    @Test
    fun duplicatesKeepTheOneInTheBaseElseTheSmallerId() {
        val rows = listOf(Row("z", "garlic"), Row("m", "garlic"), Row("a", "onion"))
        val firstSync = ThreeWayMerge.dedupe(rows, id = { it.id }, key = { it.text }, inBase = { false }) { it.updatedAt }
        assertEquals(listOf("m", "a"), firstSync.rows.map { it.id })
        assertEquals(mapOf("z" to "m"), firstSync.replaced)

        val later = ThreeWayMerge.dedupe(rows, id = { it.id }, key = { it.text }, inBase = { it == "z" }) { it.updatedAt }
        assertEquals(listOf("z", "a"), later.rows.map { it.id })
        assertEquals(mapOf("m" to "z"), later.replaced)
    }

    @Test
    fun duplicatesWithTimestampsKeepTheNewer() {
        val rows = listOf(Row("a", "mon-dinner", 100), Row("b", "mon-dinner", 200))
        val result = ThreeWayMerge.dedupe(rows, id = { it.id }, key = { it.text }, inBase = { it == "a" }) { it.updatedAt }
        assertEquals(listOf("b"), result.rows.map { it.id })
        assertEquals(mapOf("a" to "b"), result.replaced)
    }

    @Test
    fun noDuplicatesNoChanges() {
        val rows = listOf(Row("a", "x"), Row("b", "y"))
        val result = ThreeWayMerge.dedupe(rows, id = { it.id }, key = { it.text }, inBase = { false }) { it.updatedAt }
        assertEquals(rows, result.rows)
        assertEquals(emptyMap<String, String>(), result.replaced)
    }
}
