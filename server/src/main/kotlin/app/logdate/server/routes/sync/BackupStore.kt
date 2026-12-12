@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.routes.sync

import app.logdate.server.crypto.EncryptionService
import app.logdate.server.database.toJavaUUID
import app.logdate.server.entitlements.EntitlementEnforcer
import app.logdate.server.entitlements.QuotaCheck
import app.logdate.server.identity.adoption.IdentityWriteExpectation
import app.logdate.server.identity.adoption.IdentityWriteRefusedException
import app.logdate.server.logdate.LegacyObjectUploads
import app.logdate.server.logdate.LegacyObjectWriteFailure
import app.logdate.server.logdate.LogDateBackup
import app.logdate.server.logdate.LogDateBackupRepository
import app.logdate.server.logdate.LogDateBlobFileWriteRequest
import app.logdate.server.logdate.LogDateBlobNamespace
import app.logdate.server.logdate.LogDateBlobStorage
import app.logdate.server.logdate.LogDateBlobWriteRequest
import app.logdate.server.logdate.deleteLegacyObject
import app.logdate.server.responses.error
import app.logdate.shared.model.sync.BackupUploadResponse
import io.github.aakira.napier.Napier
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/**
 * Encrypts a received backup, stores it, and records it for the account [authority] names, then
 * answers the request: `201` with the new backup, or the error that stopped it. Returns whether the
 * backup was stored. The write is bound to the identity epoch captured in [authority], so a request
 * from before an identity change cannot publish a backup under the newer identity. The caller still
 * owns [received]'s file and deletes it.
 */
internal suspend fun ApplicationCall.storeReceivedBackup(
    authority: IdentityWriteExpectation,
    received: ParsedBackupMultipartFile,
    storage: LogDateBlobStorage?,
    encryptionService: EncryptionService,
    backupRepository: LogDateBackupRepository,
    entitlementEnforcer: EntitlementEnforcer?,
    objectUploads: LegacyObjectUploads,
    checkActive: () -> Unit,
): Boolean {
    val userId = authority.accountId.toJavaUUID()
    if (entitlementEnforcer != null) {
        val quota = entitlementEnforcer.checkBackupUpload(userId, received.sizeBytes)
        if (quota is QuotaCheck.Denied) {
            respondQuotaExceeded(this, quota)
            return false
        }
    }

    if (storage == null) {
        respond(HttpStatusCode.ServiceUnavailable, error("BACKUP_STORAGE_UNAVAILABLE", "Backup storage not configured"))
        return false
    }

    val backupId = UUID.randomUUID()
    val encryptedFile = createPrivateBackupTempFile("logdate-backup-encrypted-", ".bin")
    try {
        try {
            encryptionService.processBackupUpload(received.path, encryptedFile, checkActive)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            Napier.e("Failed to encrypt backup")
            respond(HttpStatusCode.InternalServerError, error("BACKUP_ENCRYPT_FAILED", "Failed to encrypt backup"))
            return false
        }
        val record =
            uploadAndRecordBackup(
                authority = authority,
                backupId = backupId,
                received = received,
                encryptedFile = encryptedFile,
                storage = storage,
                backupRepository = backupRepository,
                objectUploads = objectUploads,
                checkActive = checkActive,
            ) ?: return false

        response.headers.append(HttpHeaders.Location, "/api/v1/backups/${record.id}")
        respond(
            HttpStatusCode.Created,
            BackupUploadResponse(id = record.id.toString(), createdAt = record.createdAt, sizeBytes = record.sizeBytes),
        )
        return true
    } finally {
        deletePrivateBackupTempFile(encryptedFile)
    }
}

/**
 * Writes [encryptedFile] to storage and records it in one tracked upload, removing the object if the
 * record cannot be written. Answers the error and returns null on failure.
 */
private suspend fun ApplicationCall.uploadAndRecordBackup(
    authority: IdentityWriteExpectation,
    backupId: UUID,
    received: ParsedBackupMultipartFile,
    encryptedFile: Path,
    storage: LogDateBlobStorage,
    backupRepository: LogDateBackupRepository,
    objectUploads: LegacyObjectUploads,
    checkActive: () -> Unit,
): LogDateBackup? {
    val userId = authority.accountId.toJavaUUID()
    var candidate: String? = null
    return try {
        withContext(Dispatchers.IO) {
            uploadBackupObject(
                authority,
                backupId,
                received,
                encryptedFile,
                storage,
                backupRepository,
                objectUploads,
                checkActive,
            ) {
                candidate = it
            }
        }
    } catch (cancellation: CancellationException) {
        val path = candidate
        if (!objectUploads.isDurable && path != null) cleanupBackupObject(userId, path, backupRepository, storage)
        throw cancellation
    } catch (failure: IdentityWriteRefusedException) {
        respondIdentityWriteRefusal(failure)
        null
    } catch (_: LegacyObjectWriteFailure) {
        Napier.e("Failed to store backup blob")
        respond(HttpStatusCode.InternalServerError, error("BACKUP_STORAGE_FAILED", "Failed to store backup"))
        null
    } catch (_: Exception) {
        val path = candidate
        if (!objectUploads.isDurable && path != null) cleanupBackupObject(userId, path, backupRepository, storage)
        Napier.e("Failed to persist backup metadata")
        respond(
            HttpStatusCode.InternalServerError,
            error("BACKUP_METADATA_WRITE_FAILED", "Failed to store backup metadata"),
        )
        null
    }
}

/**
 * Uploads [encryptedFile] and publishes its backup record under the identity epoch in [authority].
 * Reports the written storage path through [onWritten] before publishing, so a caller can clean it up.
 */
private suspend fun uploadBackupObject(
    authority: IdentityWriteExpectation,
    backupId: UUID,
    received: ParsedBackupMultipartFile,
    encryptedFile: Path,
    storage: LogDateBlobStorage,
    backupRepository: LogDateBackupRepository,
    objectUploads: LegacyObjectUploads,
    checkActive: () -> Unit,
    onWritten: (String) -> Unit,
): LogDateBackup {
    val userId = authority.accountId.toJavaUUID()
    val write =
        LogDateBlobFileWriteRequest(
            ownerId = userId,
            namespace = LogDateBlobNamespace.BACKUP,
            blobId = backupId.toString(),
            fileName = null,
            contentType = "application/octet-stream",
            path = encryptedFile,
            checkActive = checkActive,
        )
    return objectUploads.upload(
        owner = userId,
        namespace = LogDateBlobNamespace.BACKUP,
        epoch = authority.identityEpoch,
        plannedPath = {
            storage.plannedPath(
                LogDateBlobWriteRequest(
                    ownerId = userId,
                    namespace = write.namespace,
                    blobId = write.blobId,
                    contentType = write.contentType,
                    bytes = ByteArray(0),
                ),
            )
        },
        write = { storage.putBlobFile(write).also(onWritten) },
        canonicalPath = LogDateBackup::storagePath,
        publish = { path, epoch ->
            backupRepository.createBackup(
                userId,
                LogDateBackup(
                    id = backupId,
                    userId = userId,
                    deviceId = received.deviceId,
                    manifest = received.manifest,
                    storagePath = path,
                    createdAt = System.currentTimeMillis(),
                    sizeBytes = received.sizeBytes,
                ),
                epoch,
            )
        },
        deleteObject = { storage.deleteLegacyObject(it) },
    )
}
