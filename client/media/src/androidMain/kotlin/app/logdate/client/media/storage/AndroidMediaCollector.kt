package app.logdate.client.media.storage

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

/**
 * Erases the files of deleted entries once nothing uses them.
 *
 * It only looks at files the [journal] lists: those an entry released when it was deleted, and, once
 * per install, the [leftovers] of entries deleted before the journal existed. Photos in the phone's
 * gallery are never on that list, and neither is a file with no sign that its entry was deleted.
 *
 * A file waits [wait] after its release, so an entry that comes back, an editor that is still open,
 * or an import of the same photo has time to claim it again. After that it is erased only when both
 * checks in the [census] find no use of it, while every media writer is held off.
 * Anything that can't be read fails the collection and keeps every file.
 */
class AndroidMediaCollector(
    private val fence: MediaClaimFence,
    private val census: MediaOwnerCensus,
    private val references: StoredMediaReferences,
    private val journal: AndroidMediaReclamationJournal,
    private val tickets: AndroidMediaPublicationTickets,
    private val store: AndroidCanonicalMediaStore,
    private val leftovers: LibraryLeftovers,
    private val clock: Clock = Clock.System,
    private val wait: Duration = DELETED_MEDIA_WAIT,
) {
    /** Returns how many files it erased. */
    suspend fun collect(): Int {
        journal.recordLeftoversOnce(leftovers::find)
        val releasedBy = clock.now() - wait
        val candidates = journal.candidatesReleasedBy(releasedBy)
        // While the Library lists a file, the census counts it as used. Database changes take a claim
        // of their own, so this can't wait until the fence is held.
        leftovers.remove(candidates.toSet())
        var erased = 0
        // Small batches keep saves from waiting long while the fence is held.
        candidates.chunked(BATCH_SIZE).forEach { batch -> erased += collect(batch) }
        return erased
    }

    private suspend fun collect(candidates: List<String>): Int =
        fence.withExclusiveReclamation {
            // Released again since the list was read, so it waits again.
            val stillReleased = journal.candidatesReleasedBy(clock.now() - wait).toSet()
            val recentTickets = tickets.pendingSince(clock.now() - wait)
            // An import that has not said which file it is saving could be saving any of these.
            if (recentTickets.any { it.reference == null }) return@withExclusiveReclamation 0
            val claimed =
                (census.references() + recentTickets.mapNotNull { it.reference })
                    .mapTo(mutableSetOf()) { references.storedReference(UnavailableMediaReferences.nativeSource(it) ?: it) }
            val mentioned = census.mentioned(candidates.map(::fileName).filterTo(mutableSetOf(), ::isPlainName))

            candidates.filter { it in stillReleased }.count { candidate ->
                val name = fileName(candidate)
                // A name that can be spelled several ways can't be searched for, so its file is kept.
                if (references.storedReference(candidate) in claimed || name in mentioned || !isPlainName(name)) {
                    // The last user can still go away later, so the file stays on the list.
                    journal.postponeCandidate(candidate)
                    return@count false
                }
                val erased = store.deleteOwned(candidate)
                if (erased || !store.holds(candidate)) journal.acknowledgeCandidate(candidate)
                erased
            }
        }

    private fun fileName(reference: String): String = reference.substringAfterLast('/')

    private fun isPlainName(name: String): Boolean = PLAIN_NAME.matches(name)

    private companion object {
        const val BATCH_SIZE = 50

        /** Characters that every spelling of a reference writes the same way. */
        val PLAIN_NAME = Regex("[A-Za-z0-9._-]+")
    }
}

/** How long a deleted entry's files stay on the phone. The server waits as long for its copy. */
val DELETED_MEDIA_WAIT: Duration = 1.days
