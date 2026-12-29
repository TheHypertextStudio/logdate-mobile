@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto.migration

import app.logdate.server.atproto.AtprotoMigrationStateStore
import app.logdate.server.atproto.RepoImportService
import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountRepository
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.identity.didKeyFor
import app.logdate.server.passkeys.PasskeyStepUp
import app.logdate.server.passkeys.PasskeyStepUpProof
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import studio.hypertext.atproto.crypto.EcPublicKey
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.identity.DidDocument
import studio.hypertext.atproto.identity.IdentityResolver
import studio.hypertext.atproto.pds.PdsBlobService
import studio.hypertext.atproto.pds.UploadBlobRequest
import studio.hypertext.atproto.plc.PlcDirectoryClient
import studio.hypertext.atproto.plc.PlcOperation
import studio.hypertext.atproto.plc.PlcService
import studio.hypertext.atproto.repo.RepoCommit
import studio.hypertext.atproto.repo.RepoCommitSigner
import studio.hypertext.atproto.syntax.Handle
import java.util.Base64
import kotlin.uuid.ExperimentalUuidApi

/**
 * Orchestrates guided Atmosphere PDS-to-LogDate account migration (`inspect` -> `stage` -> `complete`).
 *
 * Supports Bluesky, photo-sharing apps, or any AT Protocol PDS. Defaults to `identity_only` so
 * LogDate never hosts another platform's posts or media unless the user opts in and stays inside
 * [BlueskyMigrationConfig.maxRepoBytes]. Never persists or logs source passwords or one-time PLC
 * confirmation tokens.
 */
class BlueskyMigrationService(
    val config: BlueskyMigrationConfig,
    private val identityResolver: IdentityResolver,
    private val sourcePds: BlueskySourcePdsClient,
    private val accountRepository: AccountRepository,
    private val identityService: AtprotoIdentityService,
    private val signingKeyService: SigningKeyService,
    private val migrationStateStore: AtprotoMigrationStateStore,
    private val plcDirectoryClient: PlcDirectoryClient,
    private val repoImportService: RepoImportService? = null,
    private val blobService: PdsBlobService? = null,
    private val passkeyStepUp: PasskeyStepUp? = null,
    private val sessionStore: BlueskyMigrationSessionStore = BlueskyMigrationSessionStore(maxSessions = config.maxSessions),
) {
    suspend fun inspect(
        account: Account,
        request: BlueskyMigrationInspectRequest,
    ): BlueskyMigrationInspectData {
        val (parsedHandle, identifier) = validateInspectInput(request)
        val resolvedDid =
            identityResolver
                .resolveDid(parsedHandle)
                .getOrElse { throw MigrationUpstreamException("Could not resolve DID for @${parsedHandle.normalized}", it) }
        ensureDidNotClaimedByOtherAccount(account, resolvedDid)
        val didDoc =
            identityResolver
                .resolveDocument(resolvedDid)
                .getOrElse { throw MigrationUpstreamException("Could not resolve DID document for $resolvedDid", it) }
        val rawPdsUrl =
            request.sourcePdsUrl?.trim()?.takeIf(String::isNotEmpty)
                ?: extractPdsEndpoint(didDoc)
                ?: throw MigrationValidationException("Could not determine the source PDS endpoint from the DID document")
        val sourcePdsUrl = validateSourcePdsUrl(rawPdsUrl, config.allowLoopbackSourcePds)
        val sourceSession = sourcePds.createSession(sourcePdsUrl, identifier, request.password)
        if (sourceSession.did != resolvedDid) {
            cleanupSourceSession(sourcePdsUrl, sourceSession.refreshJwt)
            throw MigrationAuthFailedException("Source credentials do not belong to @${parsedHandle.normalized}")
        }
        return saveInspectionSummary(account, parsedHandle, resolvedDid, didDoc, sourcePdsUrl, sourceSession)
    }

    private fun validateInspectInput(request: BlueskyMigrationInspectRequest): Pair<Handle, String> {
        val parsedHandle =
            Handle
                .parse(
                    request.handle
                        .trim()
                        .trim('.')
                        .lowercase(),
                ).getOrElse { throw MigrationValidationException("Enter a valid AT Protocol handle") }
        val identifier =
            request.identifier
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?: parsedHandle.normalized
        if (request.password.isEmpty()) {
            throw MigrationValidationException("Source account password or app password is required")
        }
        return parsedHandle to identifier
    }

    private suspend fun saveInspectionSummary(
        account: Account,
        parsedHandle: Handle,
        resolvedDid: AtprotoDid,
        didDoc: DidDocument,
        sourcePdsUrl: String,
        sourceSession: BlueskySourceSession,
    ): BlueskyMigrationInspectData {
        val repoStatus = sourcePds.getRepoStatus(sourcePdsUrl, sourceSession.accessJwt, resolvedDid)
        val blobCids = sourcePds.listBlobs(sourcePdsUrl, resolvedDid)
        val rotationKeys = currentPlcRotationKeys(resolvedDid)
        val stored =
            sessionStore.save(
                accountId = account.id,
                did = resolvedDid.toString(),
                handle = sourceSession.handle.ifBlank { parsedHandle.normalized },
                sourcePdsUrl = sourcePdsUrl,
                accessJwt = sourceSession.accessJwt,
                refreshJwt = sourceSession.refreshJwt,
                estimatedRepoBytes = repoStatus.estimatedRepoBytes,
                blobCount = blobCids.size,
            )
        return BlueskyMigrationInspectData(
            migrationId = stored.migrationId,
            did = stored.did,
            handle = stored.handle,
            sourcePdsUrl = stored.sourcePdsUrl,
            recommendedMode = BlueskyMigrationMode.IDENTITY_ONLY,
            maxRepoBytes = config.maxRepoBytes,
            estimatedRepoBytes = repoStatus.estimatedRepoBytes,
            blobCount = blobCids.size,
            repoActive = repoStatus.active,
            repoRev = repoStatus.rev,
            currentRotationKeys = rotationKeys,
            currentPdsEndpoint = extractPdsEndpoint(didDoc),
            phase = stored.phase,
        )
    }

    private suspend fun currentPlcRotationKeys(did: AtprotoDid): List<String> =
        if (did.method == "plc") {
            plcDirectoryClient
                .getAuditLog(did)
                .getOrNull()
                ?.lastOrNull { !it.nullified }
                ?.operation
                ?.let { (it as? PlcOperation)?.rotationKeys }
                .orEmpty()
        } else {
            emptyList()
        }

    suspend fun stage(
        account: Account,
        request: BlueskyMigrationStageRequest,
    ): BlueskyMigrationStageData {
        val current =
            sessionStore.findForAccount(account.id, request.migrationId.trim())
                ?: throw MigrationNotFoundException("Migration session was not found or has expired")
        if (current.phase != BlueskyMigrationPhase.INSPECTED) {
            throw MigrationConflictException("Migration session cannot be staged from phase ${current.phase.wireValue}")
        }
        val accessJwt =
            sessionStore.decryptAccessJwt(current)
                ?: throw MigrationConflictException("Migration source session has expired; inspect again")
        val stepUp = requirePasskeyStepUp(account)
        val did = AtprotoDid.require(current.did)
        ensureDidNotClaimedByOtherAccount(account, did)
        sessionStore.update(account.id, current.migrationId) {
            it.copy(phase = BlueskyMigrationPhase.STAGING, mode = request.mode, failureReason = null)
        }
        return try {
            performStaging(account, current, did, request.mode, accessJwt, stepUp)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            markFailed(account.id, current.migrationId, failure.message ?: "Migration staging failed")
            throw failure
        }
    }

    private suspend fun requirePasskeyStepUp(account: Account): PasskeyStepUp {
        val stepUp =
            passkeyStepUp
                ?: throw MigrationConflictException("This server cannot confirm migrations with a passkey")
        if (stepUp.credentialsFor(account.id).isEmpty()) {
            throw MigrationConflictException("Add a passkey to this account before migrating your identity")
        }
        return stepUp
    }

    private suspend fun performStaging(
        account: Account,
        current: BlueskyMigrationSessionStore.StoredMigrationSession,
        did: AtprotoDid,
        mode: BlueskyMigrationMode,
        accessJwt: String,
        stepUp: PasskeyStepUp,
    ): BlueskyMigrationStageData {
        val activeKey = signingKeyService.ensureActiveKey(account.id)
        val reservedDidKey = didKeyFor(activeKey.publicKeyMultibase)
        val imported =
            if (mode == BlueskyMigrationMode.FULL_REPO) {
                importFullRepo(current, did, accessJwt)
            } else {
                ImportedRepoSummary(0, 0, emptyMap())
            }
        val latestAccount = accountRepository.findById(account.id) ?: account
        val planned = buildPlannedCredentials(latestAccount, current.handle, reservedDidKey)
        sourcePds.requestPlcOperationSignature(current.sourcePdsUrl, accessJwt)
        val passkeyOptions = stepUp.begin(account.id)
        sessionStore.update(account.id, current.migrationId) {
            it.copy(
                phase = BlueskyMigrationPhase.AWAITING_CONFIRMATION,
                reservedSigningKeyDidKey = reservedDidKey,
                plannedCredentials = planned,
                passkeyChallenge = passkeyOptions.challenge,
                importedRecords = imported.records,
                importedBlobs = imported.blobs,
                importedCollectionCounts = imported.collectionCounts,
            )
        }
        return BlueskyMigrationStageData(
            migrationId = current.migrationId,
            did = current.did,
            handle = current.handle,
            mode = mode,
            phase = BlueskyMigrationPhase.AWAITING_CONFIRMATION,
            reservedSigningKey = reservedDidKey,
            importedRecords = imported.records,
            importedBlobs = imported.blobs,
            importedCollectionCounts = imported.collectionCounts,
            plcTokenRequested = true,
            plannedCredentials = planned,
            passkey = passkeyOptions,
        )
    }

    private fun buildPlannedCredentials(
        account: Account,
        handle: String,
        reservedDidKey: String,
    ): PlannedDidCredentials {
        // LogDate recovery key MUST precede the server signing key so the owner retains control.
        val rotationKeys = listOfNotNull(account.plcRecoveryDidKey, reservedDidKey).distinct()
        return PlannedDidCredentials(
            rotationKeys = rotationKeys,
            alsoKnownAs = listOf("at://$handle"),
            verificationMethods = mapOf("atproto" to reservedDidKey),
            services =
                mapOf(
                    "atproto_pds" to
                        PlcService(
                            type = "AtprotoPersonalDataServer",
                            endpoint = identityService.config.pdsServiceEndpoint,
                        ),
                ),
        )
    }

    suspend fun complete(
        account: Account,
        request: BlueskyMigrationCompleteRequest,
    ): BlueskyMigrationCompleteData {
        val current =
            sessionStore.findForAccount(account.id, request.migrationId.trim())
                ?: throw MigrationNotFoundException("Migration session was not found or has expired")
        val plcToken = validateCompletionRequest(account, current, request)
        val planned =
            current.plannedCredentials
                ?: throw MigrationConflictException("Migration session is missing planned PLC credentials")
        val accessJwt =
            sessionStore.decryptAccessJwt(current)
                ?: throw MigrationConflictException("Migration source session has expired; inspect again")
        val refreshJwt = sessionStore.decryptRefreshJwt(current)
        return try {
            performCompletion(account, current, planned, plcToken, accessJwt, refreshJwt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            markFailed(account.id, current.migrationId, failure.message ?: "Migration completion failed")
            throw failure
        }
    }

    private suspend fun validateCompletionRequest(
        account: Account,
        current: BlueskyMigrationSessionStore.StoredMigrationSession,
        request: BlueskyMigrationCompleteRequest,
    ): String {
        if (current.phase != BlueskyMigrationPhase.AWAITING_CONFIRMATION) {
            throw MigrationConflictException("Migration session is not awaiting confirmation")
        }
        val plcToken =
            request.plcToken.trim().takeIf(String::isNotEmpty)
                ?: throw MigrationValidationException("PLC email confirmation token is required")
        val expectedChallenge = current.passkeyChallenge
        if (expectedChallenge.isNullOrBlank() || request.challenge != expectedChallenge) {
            throw MigrationConfirmationFailedException("Passkey challenge does not match this migration")
        }
        val stepUp =
            passkeyStepUp
                ?: throw MigrationConflictException("This server cannot confirm migrations with a passkey")
        if (!stepUp.verify(account.id, PasskeyStepUpProof(request.challenge, request.credential))) {
            throw MigrationConfirmationFailedException("Passkey confirmation failed")
        }
        return plcToken
    }

    private suspend fun performCompletion(
        account: Account,
        current: BlueskyMigrationSessionStore.StoredMigrationSession,
        planned: PlannedDidCredentials,
        plcToken: String,
        accessJwt: String,
        refreshJwt: String?,
    ): BlueskyMigrationCompleteData {
        val did = AtprotoDid.require(current.did)
        sessionStore.update(account.id, current.migrationId) {
            it.copy(phase = BlueskyMigrationPhase.UPDATING_DIRECTORY)
        }
        val signedOp =
            sourcePds.signPlcOperation(
                pdsUrl = current.sourcePdsUrl,
                accessJwt = accessJwt,
                plcToken = plcToken,
                rotationKeys = planned.rotationKeys,
                alsoKnownAs = planned.alsoKnownAs,
                verificationMethods = planned.verificationMethods,
                services = planned.services,
            )
        plcDirectoryClient
            .submit(did, signedOp)
            .getOrElse { throw MigrationUpstreamException("PLC directory rejected the signed operation", it) }
        verifyPlcCutover(did, planned)
        finalizeLogDateIdentity(account, current, did)
        val (sourceDeactivated, deactivationNote) = deactivateSourceBestEffort(current.sourcePdsUrl, accessJwt)
        cleanupSourceSession(current.sourcePdsUrl, refreshJwt)
        sessionStore.update(account.id, current.migrationId) {
            it.copy(
                phase = BlueskyMigrationPhase.COMPLETE,
                encryptedAccessJwt = null,
                encryptedRefreshJwt = null,
                passkeyChallenge = null,
                sourceDeactivated = sourceDeactivated,
                sourceDeactivationNote = deactivationNote,
            )
        }
        return BlueskyMigrationCompleteData(
            migrationId = current.migrationId,
            did = current.did,
            handle = current.handle,
            mode = current.mode,
            phase = BlueskyMigrationPhase.COMPLETE,
            logdatePdsActivated = true,
            sourceDeactivated = sourceDeactivated,
            sourceDeactivationNote = deactivationNote,
            rotationKeys = planned.rotationKeys,
            importedRecords = current.importedRecords,
            importedBlobs = current.importedBlobs,
            importedCollectionCounts = current.importedCollectionCounts,
        )
    }

    private suspend fun finalizeLogDateIdentity(
        account: Account,
        current: BlueskyMigrationSessionStore.StoredMigrationSession,
        did: AtprotoDid,
    ) {
        sessionStore.update(account.id, current.migrationId) {
            it.copy(phase = BlueskyMigrationPhase.ACTIVATING)
        }
        val activeKey = signingKeyService.ensureActiveKey(account.id)
        val storedAccount =
            accountRepository.findById(account.id)
                ?: throw MigrationConflictException("Account no longer exists")
        ensureDidNotClaimedByOtherAccount(storedAccount, did)
        val updated =
            accountRepository.updateIdentityIfUnchanged(
                expected = storedAccount,
                updated =
                    storedAccount.copy(
                        did = did.toString(),
                        handle = current.handle,
                        signingKeyPublic = activeKey.publicKeyMultibase,
                    ),
            ) ?: throw MigrationConflictException("Account identity changed concurrently during migration")
        accountRepository.recordPublicIdentity(updated.id, did.toString())
        migrationStateStore.activate(updated.id)
    }

    fun status(
        account: Account,
        migrationId: String? = null,
    ): BlueskyMigrationStatusData? {
        val record =
            if (migrationId.isNullOrBlank()) {
                sessionStore.findLatestForAccount(account.id)
            } else {
                sessionStore.findForAccount(account.id, migrationId.trim())
            } ?: return null
        return BlueskyMigrationStatusData(
            migrationId = record.migrationId,
            did = record.did,
            handle = record.handle,
            sourcePdsUrl = record.sourcePdsUrl,
            mode = record.mode,
            phase = record.phase,
            estimatedRepoBytes = record.estimatedRepoBytes,
            blobCount = record.blobCount,
            importedRecords = record.importedRecords,
            importedBlobs = record.importedBlobs,
            importedCollectionCounts = record.importedCollectionCounts,
            reservedSigningKey = record.reservedSigningKeyDidKey,
            sourceDeactivated = record.sourceDeactivated,
            sourceDeactivationNote = record.sourceDeactivationNote,
            failureReason = record.failureReason,
            updatedAt = record.updatedAt.toString(),
        )
    }

    private data class ImportedRepoSummary(
        val records: Int,
        val blobs: Int,
        val collectionCounts: Map<String, Int>,
    )

    private suspend fun importFullRepo(
        session: BlueskyMigrationSessionStore.StoredMigrationSession,
        did: AtprotoDid,
        accessJwt: String,
    ): ImportedRepoSummary {
        val importer =
            repoImportService
                ?: throw MigrationConflictException("Repository import is not configured on this server")
        if (session.estimatedRepoBytes != null && session.estimatedRepoBytes > config.maxRepoBytes) {
            throw MigrationQuotaExceededException(
                "Source repository (${session.estimatedRepoBytes} bytes) exceeds the ${config.maxRepoBytes}-byte migration limit",
            )
        }
        val carBytes = sourcePds.downloadRepoCar(session.sourcePdsUrl, accessJwt, did, config.maxRepoBytes)
        val sourceDoc =
            identityResolver
                .resolveDocument(did)
                .getOrElse { throw MigrationUpstreamException("Could not resolve source DID document to verify repo archive", it) }
        val sourceKey =
            sourceDoc.verificationMethod
                .firstOrNull { it.id == "$did#atproto" || it.id == "#atproto" }
                ?.publicKeyMultibase
                ?.let { runCatching { EcPublicKey.fromMultikey(it) }.getOrNull() }
                ?: throw MigrationValidationException("Source DID document does not publish a valid #atproto signing key")
        val sourceImporter = importer.withSigner(ReadOnlySourceRepoVerifier(did, sourceKey))
        sourceImporter
            .importCar(did, carBytes)
            .getOrElse { throw MigrationValidationException("Source repository CAR failed validation: ${it.message}", it) }
        val counts = sourceImporter.statusCounts(did)
        val referenced = sourceImporter.referencedBlobs(did)
        var usedBytes = carBytes.size.toLong()
        var importedBlobs = 0
        val blobs = blobService
        if (blobs != null) {
            for (ref in referenced) {
                val remaining = config.maxRepoBytes - usedBytes
                if (remaining <= 0L) {
                    throw MigrationQuotaExceededException("Source repository blobs exceed the ${config.maxRepoBytes}-byte migration limit")
                }
                val payload = sourcePds.downloadBlob(session.sourcePdsUrl, did, ref.cid.toString(), remaining)
                usedBytes += payload.bytes.size.toLong()
                blobs
                    .uploadBlob(UploadBlobRequest(repo = did, contentType = payload.contentType, bytes = payload.bytes))
                    .getOrElse { throw MigrationUpstreamException("Failed to store migrated blob ${ref.cid}", it) }
                importedBlobs += 1
            }
        }
        return ImportedRepoSummary(counts.indexedRecords, importedBlobs, counts.collectionCounts)
    }

    private suspend fun verifyPlcCutover(
        did: AtprotoDid,
        planned: PlannedDidCredentials,
    ) {
        val expectedEndpoint = planned.services["atproto_pds"]?.endpoint ?: return
        val expectedKey = planned.verificationMethods["atproto"]?.removePrefix("did:key:")
        val document =
            plcDirectoryClient
                .getDocument(did)
                .getOrElse { throw MigrationUpstreamException("Could not verify updated PLC document for $did", it) }
        val actualEndpoint = extractPdsEndpoint(document)?.removeSuffix("/")
        if (actualEndpoint != expectedEndpoint.removeSuffix("/")) {
            throw MigrationUpstreamException("PLC document does not yet advertise this server as the PDS endpoint")
        }
        if (expectedKey != null) {
            val actualKey =
                document.verificationMethod
                    .firstOrNull { it.id == "$did#atproto" || it.id == "#atproto" }
                    ?.publicKeyMultibase
            if (actualKey != expectedKey) {
                throw MigrationUpstreamException("PLC document does not yet advertise the reserved signing key")
            }
        }
    }

    private suspend fun deactivateSourceBestEffort(
        sourcePdsUrl: String,
        accessJwt: String,
    ): Pair<Boolean, String?> =
        try {
            sourcePds.deactivateAccount(sourcePdsUrl, accessJwt)
            true to null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Napier.w("Source PDS deactivation failed after PLC cutover")
            false to "Your identity moved to LogDate, but the previous server could not be deactivated automatically."
        }

    private suspend fun cleanupSourceSession(
        sourcePdsUrl: String,
        refreshJwt: String?,
    ) {
        if (refreshJwt.isNullOrBlank()) return
        try {
            sourcePds.deleteSession(sourcePdsUrl, refreshJwt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Napier.w("Could not revoke transient source PDS session after migration")
        }
    }

    private suspend fun ensureDidNotClaimedByOtherAccount(
        account: Account,
        did: AtprotoDid,
    ) {
        val existing = accountRepository.findByDid(did.toString())
        if (existing != null && existing.id != account.id) {
            throw MigrationConflictException("That AT Protocol DID is already linked to another LogDate account")
        }
    }

    private fun markFailed(
        accountId: kotlin.uuid.Uuid,
        migrationId: String,
        reason: String,
    ) {
        sessionStore.update(accountId, migrationId) {
            it.copy(phase = BlueskyMigrationPhase.FAILED, failureReason = reason)
        }
    }

    private fun extractPdsEndpoint(document: DidDocument): String? =
        document.service
            .firstOrNull { it.id == "#atproto_pds" || it.id.endsWith("#atproto_pds") || it.type == "AtprotoPersonalDataServer" }
            ?.serviceEndpoint
}

private class ReadOnlySourceRepoVerifier(
    private val expectedDid: AtprotoDid,
    private val publicKey: EcPublicKey,
) : RepoCommitSigner {
    override suspend fun sign(
        commit: RepoCommit,
        payload: ByteArray,
    ): String = error("Source repo verifier cannot sign commits")

    override suspend fun verify(
        commit: RepoCommit,
        payload: ByteArray,
        signature: String,
    ): Boolean {
        if (commit.repo != expectedDid) return false
        val padded =
            when (signature.length % 4) {
                0 -> signature
                2 -> "$signature=="
                3 -> "$signature="
                else -> return false
            }
        val bytes = runCatching { Base64.getUrlDecoder().decode(padded) }.getOrNull() ?: return false
        return publicKey.verifySha256(payload, bytes)
    }
}
