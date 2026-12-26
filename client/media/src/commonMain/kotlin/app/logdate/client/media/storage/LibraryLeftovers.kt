package app.logdate.client.media.storage

/**
 * LogDate's own photos and videos that the Library still lists though no entry holds them.
 *
 * Deleting an entry used to leave both its place in the Library and its file. That place is the
 * only sign of the deletion, so a file without one is never treated as a leftover: it could be the
 * only copy of something that was never saved.
 */
interface LibraryLeftovers {
    /** The stored reference of every leftover. */
    suspend fun find(): Set<String>

    /** Takes those of [references] that are leftovers out of the Library. Their files stay. */
    suspend fun remove(references: Set<String>)
}
