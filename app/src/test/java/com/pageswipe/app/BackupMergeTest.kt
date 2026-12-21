package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.6.4 Merge restore: newest version wins, ties keep this phone's copy, deleted items stay deleted. */
class BackupMergeTest {
    private data class Item(val id: String, val at: Long, val tag: String)

    private fun merge(
        local: List<Item>,
        incoming: List<Item>,
        localDeleted: Map<String, Long> = emptyMap(),
        incomingDeleted: Map<String, Long> = emptyMap()
    ) = BackupMerge.merge(local, incoming, { it.id }, { it.at }, localDeleted, incomingDeleted)

    @Test
    fun unionByIdNewestWinsTiesKeepThisPhone() {
        val out = merge(
            local = listOf(Item("a", 10, "phone"), Item("b", 50, "phone"), Item("c", 5, "phone")),
            incoming = listOf(Item("a", 20, "backup"), Item("b", 40, "backup"), Item("c", 5, "backup"), Item("d", 1, "backup"))
        )
        assertEquals(listOf("a" to "backup", "b" to "phone", "c" to "phone", "d" to "backup"), out.items.map { it.id to it.tag })
        assertEquals(1, out.added)
        assertEquals(1, out.updated)
        assertEquals(0, out.removed)
    }

    @Test
    fun mergeKeepsDeletions() {
        // This phone removed "x" at 100: the backup's older copy doesn't come back.
        val out = merge(
            local = listOf(Item("a", 1, "phone")),
            incoming = listOf(Item("a", 1, "backup"), Item("x", 90, "backup")),
            localDeleted = mapOf("x" to 100L)
        )
        assertEquals(listOf("a"), out.items.map { it.id })
        assertEquals(mapOf("x" to 100L), out.tombstones)

        // The backup's phone removed "y" at 100: this phone's unchanged copy goes too.
        val out2 = merge(
            local = listOf(Item("a", 1, "phone"), Item("y", 50, "phone")),
            incoming = listOf(Item("a", 1, "backup")),
            incomingDeleted = mapOf("y" to 100L)
        )
        assertEquals(listOf("a"), out2.items.map { it.id })
        assertEquals(1, out2.removed)
        assertTrue("y" in out2.tombstones)
    }

    @Test
    fun aChangeAfterTheRemovalWins() {
        // "z" was removed on the other phone at 100 but rated here at 200: it stays.
        val out = merge(
            local = listOf(Item("z", 200, "phone")),
            incoming = emptyList(),
            incomingDeleted = mapOf("z" to 100L)
        )
        assertEquals(listOf("z"), out.items.map { it.id })
        assertFalse("z" in out.tombstones)
        // A side that holds an id again ignores its own old tombstone for it.
        val again = merge(
            local = listOf(Item("w", 0, "phone")),
            incoming = listOf(Item("w", 0, "backup")),
            localDeleted = mapOf("w" to 100L),
            incomingDeleted = mapOf("w" to 100L)
        )
        assertEquals(listOf("w" to "phone"), again.items.map { it.id to it.tag })
    }
}
