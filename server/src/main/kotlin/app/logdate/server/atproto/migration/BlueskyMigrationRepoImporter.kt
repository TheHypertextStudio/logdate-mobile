package app.logdate.server.atproto.migration

import app.logdate.server.atproto.RepoImportService
import studio.hypertext.atproto.crypto.EcPublicKey
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.identity.DidDocument
import studio.hypertext.atproto.identity.IdentityResolver
import studio.hypertext.atproto.pds.PdsBlobService
import studio.hypertext.atproto.pds.UploadBlobRequest
import studio.hypertext.atproto.plc.PlcDirectoryClient
import studio.hypertext.atproto.repo.RepoCommit
import studio.hypertext.atproto.repo.RepoCommitSigner
import java.util.Base64

internal data class ImportedRepoSummary(
    val records: Int,
    val blobs: Int,
    val collectionCounts: Map<String, Int>,
)

/**
 * Verifies and imports a source PDS repository CAR and referenced blobs during `full_repo`
 * staging, and checks the updated PLC document after cutover.
 */
internal class BlueskyMigrationRepoImporter(
    private val config: BlueskyMigrationConfig,
    private val identityResolver: IdentityResolver,
    private val sourcePds: BlueskySourcePdsClient,
    private val plcDirectoryClient: PlcDirectoryClient,
    private val repoImportService: RepoImportService?,
    private val blobService: PdsBlobService?,
) {
    suspend fun importFullRepo(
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

    suspend fun verifyPlcCutover(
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
}

internal fun extractPdsEndpoint(document: DidDocument): String? =
    document.service
        .firstOrNull { it.id == "#atproto_pds" || it.id.endsWith("#atproto_pds") || it.type == "AtprotoPersonalDataServer" }
        ?.serviceEndpoint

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
