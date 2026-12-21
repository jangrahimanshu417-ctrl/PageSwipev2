package com.pageswipe.app

/**
 * v3.6.4 "Merge" restore (pure; unit-tested in BackupMergeTest): the union of this phone's items and a backup's,
 * keyed by id.
 * - The same id on both sides: the copy with the later change wins; a tie (or no timestamps) keeps this phone's.
 * - Deleted items stay deleted: an id one side removed (a tombstone with its time) is dropped from the other side's
 *   copy unless that copy changed after the removal. A side's tombstone for an id it holds again is ignored.
 * - The tombstones kept afterwards are both sides' (newest time per id), minus ids that are in the result.
 */
object BackupMerge {
    data class Outcome<T>(
        val items: List<T>,
        val tombstones: Map<String, Long>,
        val added: Int,
        val updated: Int,
        val removed: Int
    )

    fun <T> merge(
        local: List<T>,
        incoming: List<T>,
        idOf: (T) -> String,
        changedAt: (T) -> Long,
        localDeleted: Map<String, Long>,
        incomingDeleted: Map<String, Long>
    ): Outcome<T> {
        val incomingById = LinkedHashMap<String, T>()
        for (item in incoming) {
            val id = idOf(item)
            if (!incomingById.containsKey(id)) incomingById[id] = item
        }
        val localIds = HashSet<String>()
        val out = ArrayList<T>(local.size + incomingById.size)
        var added = 0
        var updated = 0
        var removed = 0
        for (mine in local) {
            val id = idOf(mine)
            if (!localIds.add(id)) continue
            val theirs = incomingById[id]
            val pick = if (theirs != null && changedAt(theirs) > changedAt(mine)) theirs else mine
            if (theirs == null) {
                val deletedThere = incomingDeleted[id]
                if (deletedThere != null && changedAt(mine) <= deletedThere) {
                    removed += 1
                    continue
                }
            }
            if (pick !== mine) updated += 1
            out.add(pick)
        }
        for ((id, theirs) in incomingById) {
            if (id in localIds) continue
            val deletedHere = localDeleted[id]
            if (deletedHere != null && changedAt(theirs) <= deletedHere) continue
            out.add(theirs)
            added += 1
        }
        val keptIds = HashSet<String>(out.size * 2)
        for (item in out) keptIds.add(idOf(item))
        val tombs = LinkedHashMap<String, Long>()
        for ((id, at) in localDeleted) if (id !in keptIds) tombs[id] = maxOf(at, tombs[id] ?: Long.MIN_VALUE)
        for ((id, at) in incomingDeleted) if (id !in keptIds) tombs[id] = maxOf(at, tombs[id] ?: Long.MIN_VALUE)
        return Outcome(out, tombs, added, updated, removed)
    }
}
