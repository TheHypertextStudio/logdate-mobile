@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.database

import app.logdate.server.identity.IdentityLifecycleConflictException
import app.logdate.server.identity.adoption.IdentityAdoptionOutcome
import app.logdate.server.identity.adoption.IdentityAdoptionPhase
import app.logdate.server.identity.adoption.IdentityAdoptionRefusal
import app.logdate.server.identity.adoption.IdentityWriteExpectation
import app.logdate.server.identity.adoption.IdentityWriteRefusedException
import app.logdate.server.logdate.InMemoryLogDateBlobStorage
import app.logdate.server.logdate.LegacyObjectUploads
import app.logdate.server.logdate.LogDateBlobNamespace
import app.logdate.server.logdate.LogDateBlobWriteRequest
import app.logdate.server.logdate.ObjectUploadKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

class BackupPartStagingPostgresTest {
    @Test fun aStagedPartHoldsAdoptionUntilCompletionRetiresIt() =
        withIdentityAdoptionAuthorization {
            authorize()
            val uploads = PostgreSQLObjectUploads(clock = clock)
            val storage = InMemoryLogDateBlobStorage()
            val owner = operation.binding.accountId
            val request = part()
            val path = storage.plannedPath(request)

            val staged =
                LegacyObjectUploads(uploads).stagePart(owner.toJavaUUID(), 0, path) { storage.putBlob(request) == path }

            assertTrue(staged)
            assertEquals(IdentityAdoptionOutcome.Refused(IdentityAdoptionRefusal.MUTATION_PENDING), fence())
            assertEquals(listOf("STORED"), phases(path))
            LegacyObjectUploads(uploads).discardParts(owner.toJavaUUID(), listOf(path)) {
                storage.deleteLegacyObject(it)
            }
            assertNull(storage.getBlob(path))
            assertEquals(listOf("RETIRED"), phases(path))
            assertIs<IdentityAdoptionOutcome.Accepted<*>>(fence())
        }

    @Test fun aCompletedUploadRefusesALatePart() =
        withIdentityAdoptionAuthorization {
            val uploads = PostgreSQLObjectUploads(clock = clock)
            val storage = InMemoryLogDateBlobStorage()
            val owner = operation.binding.accountId
            val path = storage.plannedPath(part())
            val ticket = uploads.stagePart(IdentityWriteExpectation(owner, 0), path)
            uploads.stored(ticket)
            assertTrue(uploads.cleanup(ticket) { true })

            assertFailsWith<IdentityWriteRefusedException> {
                uploads.stagePart(IdentityWriteExpectation(owner, 0), path)
            }
        }

    @Test fun aPartSentAgainReopensItsTicketAndRestartsItsExpiry() =
        withIdentityAdoptionAuthorization {
            val uploads = PostgreSQLObjectUploads(clock = clock)
            val storage = InMemoryLogDateBlobStorage()
            val origin = IdentityWriteExpectation(operation.binding.accountId, 0)
            val path = storage.plannedPath(part())
            val first = uploads.stagePart(origin, path)
            uploads.stored(first)
            clock.time += 20.hours

            val again = uploads.stagePart(origin, path)
            // A request still writing the earlier copy settles after the resend reopened the ticket.
            uploads.stored(first)
            uploads.stored(again)

            assertEquals(first, again)
            assertEquals(first, uploads.stagedPart(origin.accountId.toJavaUUID(), path))
            clock.time += 20.hours
            assertTrue(uploads.pendingCleanup().isEmpty(), "A part keeps its ticket for a day after its latest write")
            assertFalse(uploads.recover(again) { error("An unexpired part must stay staged") })
        }

    @Test fun anAbandonedPartIsDeletedOnlyAfterItExpires() =
        withIdentityAdoptionAuthorization {
            val uploads = PostgreSQLObjectUploads(clock = clock)
            val storage = InMemoryLogDateBlobStorage()
            val request = part()
            val path = storage.plannedPath(request)
            val ticket = uploads.stagePart(IdentityWriteExpectation(operation.binding.accountId, 0), path)
            storage.putBlob(request)
            uploads.stored(ticket)

            clock.time += 3.minutes
            assertTrue(
                uploads.pendingCleanup().isEmpty(),
                "A part outlives the attachment grace of a one-request upload",
            )
            clock.time += 24.hours
            val restarted = PostgreSQLObjectUploads(clock = clock)
            assertEquals(listOf(ticket.id), restarted.pendingCleanup().map { it.id })
            assertTrue(restarted.recover(ticket) { storage.deleteLegacyObject(it) })
            assertNull(storage.getBlob(path))
            assertEquals(listOf("RETIRED"), phases(path))
        }

    @Test fun aPartCutOffMidWriteIsRecoveredOnceItExpires() =
        withIdentityAdoptionAuthorization {
            val uploads = PostgreSQLObjectUploads(clock = clock)
            val storage = InMemoryLogDateBlobStorage()
            val path = storage.plannedPath(part())
            val ticket = uploads.stagePart(IdentityWriteExpectation(operation.binding.accountId, 0), path)

            assertFalse(uploads.cleanup(ticket) { error("A part still writing keeps its object") })
            clock.time += 25.hours
            assertEquals(listOf(ticket.id), uploads.pendingCleanup().map { it.id })
            assertTrue(uploads.recover(ticket) { true })
            assertEquals(listOf("RETIRED"), phases(path))
        }

    @Test fun aPartCannotReopenUnderAnotherIdentityOrTakeAnotherUploadsPath() =
        withIdentityAdoptionAuthorization {
            val uploads = PostgreSQLObjectUploads(clock = clock)
            val storage = InMemoryLogDateBlobStorage()
            val owner = operation.binding.accountId
            val partPath = storage.plannedPath(part())
            uploads.stored(uploads.stagePart(IdentityWriteExpectation(owner, 0), partPath))
            val backupPath = storage.plannedPath(part())
            uploads.begin(IdentityWriteExpectation(owner, 0), null, backupPath, ObjectUploadKind.BACKUP)

            assertFailsWith<IdentityWriteRefusedException> {
                uploads.stagePart(IdentityWriteExpectation(owner, 1), partPath)
            }
            assertFailsWith<IdentityWriteRefusedException> {
                uploads.stagePart(IdentityWriteExpectation(owner, 0), backupPath)
            }
            assertNull(uploads.stagedPart(Uuid.random().toJavaUUID(), partPath))
            assertFailsWith<IdentityLifecycleConflictException> {
                uploads
                    .begin(
                        IdentityWriteExpectation(owner, 0),
                        null,
                        storage.plannedPath(part()),
                        ObjectUploadKind.BACKUP_PART,
                    )
            }
        }

    private suspend fun IdentityAdoptionAuthorizedFixture.fence() =
        operations
            .transition(
                operation.binding.accountId,
                operation.id,
                operation.revision,
                IdentityAdoptionPhase.FENCED,
                clock.now(),
            )

    private fun IdentityAdoptionAuthorizedFixture.phases(path: String): List<String> =
        source.connection.use { connection ->
            connection.prepareStatement("SELECT phase FROM object_upload_intents WHERE storage_path = ?").use {
                it.setString(1, path)
                it.executeQuery().use { rows -> buildList { while (rows.next()) add(rows.getString(1)) } }
            }
        }

    private fun IdentityAdoptionAuthorizedFixture.part() =
        LogDateBlobWriteRequest(
            operation.binding.accountId.toJavaUUID(),
            LogDateBlobNamespace.BACKUP,
            "upload-${Uuid.random()}-part-00000",
            null,
            "application/octet-stream",
            byteArrayOf(1, 2, 3),
        )

    private fun InMemoryLogDateBlobStorage.deleteLegacyObject(path: String): Boolean {
        deleteBlobIfExists(path)
        return true
    }
}
