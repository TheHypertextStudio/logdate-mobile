@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto.migration

import app.logdate.server.atproto.InMemoryAtprotoMigrationStateStore
import app.logdate.server.atproto.RepoImportService
import app.logdate.server.auth.Account
import app.logdate.server.auth.InMemoryAccountRepository
import app.logdate.server.auth.JwtTokenService
import app.logdate.server.beta.AccountBetaAccessService
import app.logdate.server.beta.AccountBetaFeature
import app.logdate.server.beta.InMemoryAccountBetaGrantRepository
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.FakePlcDirectory
import app.logdate.server.identity.InMemorySigningKeyRepository
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.identity.didKeyFor
import app.logdate.server.passkeys.PasskeyStepUp
import app.logdate.server.routes.blueskyMigrationRoutes
import app.logdate.shared.model.PasskeyAuthenticationOptions
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcPrivateKey
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.identity.DidDocument
import studio.hypertext.atproto.identity.IdentityResolver
import studio.hypertext.atproto.identity.Service
import studio.hypertext.atproto.identity.VerificationMethod
import studio.hypertext.atproto.pds.BlobDownload
import studio.hypertext.atproto.pds.BlobRef
import studio.hypertext.atproto.pds.CidLink
import studio.hypertext.atproto.pds.GetBlobRequest
import studio.hypertext.atproto.pds.PdsBlobService
import studio.hypertext.atproto.pds.UploadBlobRequest
import studio.hypertext.atproto.pds.UploadBlobResponse
import studio.hypertext.atproto.plc.PlcDirectoryClient
import studio.hypertext.atproto.plc.PlcEncoding
import studio.hypertext.atproto.plc.PlcOperation
import studio.hypertext.atproto.plc.PlcOperations
import studio.hypertext.atproto.plc.PlcService
import studio.hypertext.atproto.repo.CarCodec
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.repo.DefaultRepoEngine
import studio.hypertext.atproto.repo.InMemoryRepoBlockStore
import studio.hypertext.atproto.repo.RepoCommit
import studio.hypertext.atproto.repo.RepoCommitSigner
import studio.hypertext.atproto.syntax.Handle
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.RecordKey
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

internal val migrationTestJson =
    Json {
        encodeDefaults = true
        explicitNulls = true
        ignoreUnknownKeys = true
    }

internal fun ApplicationTestBuilder.configureMigrationApp(h: BlueskyMigrationHarness) {
    application {
        install(ContentNegotiation) { json(migrationTestJson) }
        routing {
            route("/api/v1") {
                blueskyMigrationRoutes(
                    accounts = h.accounts,
                    tokens = h.tokens,
                    migrationService = h.service,
                    betaAccess = h.betaAccess,
                )
            }
        }
    }
}

internal fun migrationCompleteJson(
    migrationId: String,
    plcToken: String,
    challenge: String,
): String =
    """
    {
      "migrationId": "$migrationId",
      "plcToken": "$plcToken",
      "challenge": "$challenge",
      "credential": {
        "id": "cred-1",
        "rawId": "cred-1",
        "response": {
          "clientDataJSON": "e30",
          "authenticatorData": "AQ",
          "signature": "AQ",
          "userHandle": null
        }
      }
    }
    """.trimIndent()

internal fun migrationErrorCode(body: String): String? =
    migrationTestJson
        .parseToJsonElement(body)
        .jsonObject["error"]
        ?.jsonObject
        ?.get("code")
        ?.jsonPrimitive
        ?.content

internal class FakeSourcePdsClient(
    private val did: AtprotoDid,
    private val handle: String,
    private val sourceRotationKey: EcPrivateKey,
    private val plcDirectory: FakePlcDirectory,
    private val carBytes: ByteArray,
    private val blobCid: Cid,
    private val blobBytes: ByteArray,
) : BlueskySourcePdsClient {
    var repoDownloadCalls = 0
    var blobDownloadCalls = 0
    var plcTokenRequests = 0
    var signPlcCalls = 0
    var deactivateCalls = 0
    var deleteSessionCalls = 0
    var lastIdentifier: String? = null
    var failDeactivate = false
    var failCreateSession = false
    var estimatedRepoBytes: Long? = carBytes.size.toLong()

    override suspend fun createSession(
        pdsUrl: String,
        identifier: String,
        password: String,
    ): BlueskySourceSession {
        lastIdentifier = identifier
        if (failCreateSession) throw MigrationAuthFailedException("Invalid credentials")
        return BlueskySourceSession("source-access-jwt", "source-refresh-jwt", did, handle)
    }

    override suspend fun getRepoStatus(
        pdsUrl: String,
        accessJwt: String,
        did: AtprotoDid,
    ): BlueskyRepoStatus = BlueskyRepoStatus(active = true, rev = "3m4k2rev", estimatedRepoBytes = estimatedRepoBytes)

    override suspend fun listBlobs(
        pdsUrl: String,
        did: AtprotoDid,
    ): List<String> = listOf(blobCid.toString())

    override suspend fun downloadRepoCar(
        pdsUrl: String,
        accessJwt: String,
        did: AtprotoDid,
        maxBytes: Long,
    ): ByteArray {
        repoDownloadCalls++
        if (carBytes.size.toLong() > maxBytes) throw MigrationQuotaExceededException("CAR too big")
        return carBytes
    }

    override suspend fun downloadBlob(
        pdsUrl: String,
        did: AtprotoDid,
        cid: String,
        maxBytes: Long,
    ): BlueskyBlobPayload {
        blobDownloadCalls++
        if (blobBytes.size.toLong() > maxBytes) throw MigrationQuotaExceededException("Blob too big")
        return BlueskyBlobPayload("text/plain", blobBytes)
    }

    override suspend fun requestPlcOperationSignature(
        pdsUrl: String,
        accessJwt: String,
    ) {
        plcTokenRequests++
    }

    override suspend fun signPlcOperation(
        pdsUrl: String,
        accessJwt: String,
        plcToken: String,
        rotationKeys: List<String>,
        alsoKnownAs: List<String>,
        verificationMethods: Map<String, String>,
        services: Map<String, PlcService>,
    ): PlcOperation {
        signPlcCalls++
        val head =
            plcDirectory
                .getAuditLog(did)
                .getOrThrow()
                .last { !it.nullified }
        val unsigned =
            PlcOperations.atprotoUpdate(
                prevCid = head.cid,
                handle = alsoKnownAs.first().removePrefix("at://"),
                pdsServiceEndpoint = services.getValue("atproto_pds").endpoint,
                signingKeyDidKey = verificationMethods.getValue("atproto"),
                rotationKeys = rotationKeys,
            )
        val sig =
            Base64.getUrlEncoder().withoutPadding().encodeToString(
                sourceRotationKey.signSha256(PlcEncoding.encodeUnsigned(unsigned)),
            )
        return unsigned.signed(sig)
    }

    override suspend fun deactivateAccount(
        pdsUrl: String,
        accessJwt: String,
    ) {
        deactivateCalls++
        if (failDeactivate) throw MigrationUpstreamException("Transient failure")
    }

    override suspend fun deleteSession(
        pdsUrl: String,
        refreshJwt: String,
    ) {
        deleteSessionCalls++
    }
}

internal class BlueskyMigrationHarness(
    enabled: Boolean,
    maxRepoBytes: Long = BlueskyMigrationConfig.DEFAULT_MAX_REPO_BYTES,
) {
    val accounts = InMemoryAccountRepository()
    val betaRepo = InMemoryAccountBetaGrantRepository()
    val betaAccess = AccountBetaAccessService(betaRepo)
    val tokens = JwtTokenService("bluesky-migration-test-jwt-secret-32chars!")
    val signingKeys = SigningKeyService(InMemorySigningKeyRepository(), "bluesky-migration-test-kek")
    val migrationStates = InMemoryAtprotoMigrationStateStore()
    val sessionStore = BlueskyMigrationSessionStore()
    val plcDirectory = FakePlcDirectory()
    val sourceKey = EcPrivateKey.generate(EcCurve.K256)
    val sourceHandle = "alice.bsky.social"
    val sourceDid: AtprotoDid
    val sourcePds: FakeSourcePdsClient
    val identityService =
        AtprotoIdentityService(
            accountRepository = accounts,
            signingKeyService = signingKeys,
            config = AtprotoIdentityConfig(handleDomain = "logdate.app", pdsServiceEndpoint = "https://logdate.app"),
        )
    val passkeyStepUp = mockk<PasskeyStepUp>()
    val service: BlueskyMigrationService

    init {
        val genesisUnsigned =
            PlcOperations.atprotoGenesis(
                handle = sourceHandle,
                pdsServiceEndpoint = "https://bsky.social",
                signingKeyDidKey = didKeyFor(sourceKey.publicKey.toMultikey()),
                rotationKeys = listOf(didKeyFor(sourceKey.publicKey.toMultikey())),
            )
        val genesisSig =
            Base64
                .getUrlEncoder()
                .withoutPadding()
                .encodeToString(sourceKey.signSha256(PlcEncoding.encodeUnsigned(genesisUnsigned)))
        val genesis = genesisUnsigned.signed(genesisSig)
        sourceDid = PlcEncoding.deriveDid(genesis)
        runBlocking { plcDirectory.submit(sourceDid, genesis).getOrThrow() }

        val blobBytes = "hello-bsky-blob".encodeToByteArray()
        val blobCid = Cid.rawSha256(blobBytes)
        val carBytes = buildSampleCar(sourceDid, sourceKey, blobCid, blobBytes.size)
        sourcePds = FakeSourcePdsClient(sourceDid, sourceHandle, sourceKey, plcDirectory, carBytes, blobCid, blobBytes)

        val doc =
            DidDocument(
                id = sourceDid,
                alsoKnownAs = listOf("at://$sourceHandle"),
                verificationMethod =
                    listOf(
                        VerificationMethod(
                            id = "$sourceDid#atproto",
                            type = "Multikey",
                            controller = sourceDid,
                            publicKeyMultibase = sourceKey.publicKey.toMultikey(),
                        ),
                    ),
                service =
                    listOf(
                        Service(
                            id = "#atproto_pds",
                            type = "AtprotoPersonalDataServer",
                            serviceEndpoint = "https://bsky.social",
                        ),
                    ),
            )
        val resolver =
            object : IdentityResolver {
                override suspend fun resolveDid(handle: Handle): Result<AtprotoDid> = Result.success(sourceDid)

                override suspend fun resolveDocument(did: AtprotoDid): Result<DidDocument> = Result.success(doc)

                override suspend fun resolveDocument(handle: Handle): Result<DidDocument> = Result.success(doc)
            }

        val blobStore = InMemoryTestBlobService()
        val blockStore = InMemoryRepoBlockStore()
        val importService = RepoImportService(blockStore, accounts, signingKeys, maxCarBytes = maxRepoBytes.toInt())

        coEvery { passkeyStepUp.credentialsFor(any()) } returns listOf("cred-1")
        coEvery { passkeyStepUp.begin(any()) } returns PasskeyAuthenticationOptions("step-up-chal-1", "logdate.app")
        coEvery { passkeyStepUp.verify(any(), any()) } returns true

        val readableDirectory =
            object : PlcDirectoryClient by plcDirectory {
                override suspend fun getDocument(did: AtprotoDid): Result<DidDocument> =
                    runCatching {
                        val latest =
                            plcDirectory
                                .getAuditLog(did)
                                .getOrThrow()
                                .last { !it.nullified }
                                .operation as PlcOperation
                        DidDocument(
                            id = did,
                            alsoKnownAs = latest.alsoKnownAs,
                            verificationMethod =
                                latest.verificationMethods.map { (id, key) ->
                                    VerificationMethod(
                                        id = "#$id",
                                        type = "Multikey",
                                        controller = did,
                                        publicKeyMultibase = key.removePrefix("did:key:"),
                                    )
                                },
                            service =
                                latest.services.map { (id, svc) ->
                                    Service(id = "#$id", type = svc.type, serviceEndpoint = svc.endpoint)
                                },
                        )
                    }
            }

        service =
            BlueskyMigrationService(
                config = BlueskyMigrationConfig(enabled = enabled, maxRepoBytes = maxRepoBytes),
                identityResolver = resolver,
                sourcePds = sourcePds,
                accountRepository = accounts,
                identityService = identityService,
                signingKeyService = signingKeys,
                migrationStateStore = migrationStates,
                plcDirectoryClient = readableDirectory,
                repoImportService = importService,
                blobService = blobStore,
                passkeyStepUp = passkeyStepUp,
                sessionStore = sessionStore,
            )
    }

    suspend fun createAccount(
        username: String,
        recoveryDidKey: String? = null,
        grantBeta: Boolean,
    ): Account {
        val account =
            accounts.save(
                Account(
                    id = Uuid.random(),
                    username = username,
                    displayName = username,
                    plcRecoveryDidKey = recoveryDidKey,
                    createdAt = Clock.System.now(),
                ),
            )
        val ensured = identityService.ensureIdentity(account)
        if (grantBeta) {
            betaAccess.grant(ensured.id, AccountBetaFeature.ATPROTO_ACCOUNT_MIGRATION)
        }
        return ensured
    }

    fun tokenFor(accountId: Uuid): String = tokens.generateAccessToken(accountId.toString())

    private fun buildSampleCar(
        did: AtprotoDid,
        key: EcPrivateKey,
        blobCid: Cid,
        blobSize: Int,
    ): ByteArray =
        runBlocking {
            val store = InMemoryRepoBlockStore()
            val signer =
                object : RepoCommitSigner {
                    override suspend fun sign(
                        commit: RepoCommit,
                        payload: ByteArray,
                    ): String = Base64.getUrlEncoder().withoutPadding().encodeToString(key.signSha256(payload))

                    override suspend fun verify(
                        commit: RepoCommit,
                        payload: ByteArray,
                        signature: String,
                    ): Boolean {
                        val padded =
                            when (signature.length % 4) {
                                0 -> signature
                                2 -> "$signature=="
                                3 -> "$signature="
                                else -> return false
                            }
                        return key.publicKey.verifySha256(payload, Base64.getUrlDecoder().decode(padded))
                    }
                }
            val engine = DefaultRepoEngine(store, signer = signer)
            val record =
                buildJsonObject {
                    put("\$type", "app.bsky.feed.post")
                    put("text", "Migrated post")
                    putJsonObject("embed") {
                        put("\$type", "blob")
                        putJsonObject("ref") { put("\$link", blobCid.toString()) }
                        put("mimeType", "text/plain")
                        put("size", blobSize)
                    }
                }
            engine.createRecord(did, Nsid.require("app.bsky.feed.post"), record, RecordKey.require("post1")).getOrThrow()
            CarCodec.write(engine.export(did).getOrThrow())
        }
}

private class InMemoryTestBlobService : PdsBlobService {
    private val blobs = ConcurrentHashMap<String, Pair<String, ByteArray>>()

    override suspend fun uploadBlob(request: UploadBlobRequest): Result<UploadBlobResponse> {
        val cid = Cid.rawSha256(request.bytes)
        blobs["${request.repo}:$cid"] = request.contentType to request.bytes
        return Result.success(
            UploadBlobResponse(
                BlobRef(
                    ref = CidLink(cid),
                    mimeType = request.contentType,
                    size = request.bytes.size.toLong(),
                ),
            ),
        )
    }

    override suspend fun getBlob(request: GetBlobRequest): Result<BlobDownload?> {
        val entry = blobs["${request.did}:${request.cid}"] ?: return Result.success(null)
        return Result.success(BlobDownload(entry.first, entry.second))
    }
}
