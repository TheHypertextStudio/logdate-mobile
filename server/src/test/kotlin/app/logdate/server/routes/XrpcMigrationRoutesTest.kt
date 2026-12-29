package app.logdate.server.routes

import app.logdate.server.atproto.InMemoryAtprotoMigrationStateStore
import app.logdate.server.atproto.RepoImportService
import app.logdate.server.auth.Account
import app.logdate.server.auth.AuthMetricsRegistry
import app.logdate.server.auth.InMemoryAccountRepository
import app.logdate.server.auth.JwtTokenService
import app.logdate.server.beta.AccountBetaAccessService
import app.logdate.server.beta.AccountBetaFeature
import app.logdate.server.beta.InMemoryAccountBetaGrantRepository
import app.logdate.server.bluesky.connection.AtprotoConnectionService
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.FakePlcDirectory
import app.logdate.server.identity.InMemoryHostedPlcOperationRepository
import app.logdate.server.identity.InMemorySigningKeyRepository
import app.logdate.server.identity.PlcIdentityService
import app.logdate.server.identity.PlcOperationTokenService
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.identity.StoredHostedPlcOperation
import app.logdate.server.identity.didKeyFor
import app.logdate.server.passkeys.PasskeyStepUp
import app.logdate.shared.model.AtprotoConnectionSnapshot
import app.logdate.shared.model.AtprotoConnectionState
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcKeySupport
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.pds.BlobDownload
import studio.hypertext.atproto.pds.BlobRef
import studio.hypertext.atproto.pds.CidLink
import studio.hypertext.atproto.pds.GetBlobRequest
import studio.hypertext.atproto.pds.PdsBlobService
import studio.hypertext.atproto.pds.UploadBlobRequest
import studio.hypertext.atproto.pds.UploadBlobResponse
import studio.hypertext.atproto.plc.PlcEncoding
import studio.hypertext.atproto.plc.PlcOperation
import studio.hypertext.atproto.plc.PlcOperations
import studio.hypertext.atproto.repo.CarCodec
import studio.hypertext.atproto.repo.Cid
import studio.hypertext.atproto.repo.DefaultRepoEngine
import studio.hypertext.atproto.repo.InMemoryRepoBlockStore
import studio.hypertext.atproto.repo.RepoCommit
import studio.hypertext.atproto.repo.RepoCommitSigner
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.syntax.RecordKey
import java.security.interfaces.ECPublicKey
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
class XrpcMigrationRoutesTest {
    private val json =
        Json {
            encodeDefaults = true
            explicitNulls = true
            ignoreUnknownKeys = true
        }

    @Test
    fun `outbound and inbound migration round trip succeeds against fake plc directory`() =
        testApplication {
            val h = MigrationHarness()
            val account = h.createAccount("migrator")
            val did = AtprotoDid.require(requireNotNull(account.did))
            val bearer = h.tokenFor(account.id, did.toString())

            // Seed a public site.standard.document referencing a blob in a source CAR archive.
            val blobBytes = "hello-migration-blob".encodeToByteArray()
            val blobCid = Cid.rawSha256(blobBytes)
            val sourceCar =
                h.buildSignedCar(
                    did = did,
                    accountId = account.id,
                    collection = Nsid.require("site.standard.document"),
                    rkey = RecordKey.require("story1"),
                    value =
                        buildJsonObject {
                            put("\$type", "site.standard.document")
                            put("title", "Moved Story")
                            putJsonObject("cover") {
                                put("\$type", "blob")
                                putJsonObject("ref") { put("\$link", blobCid.toString()) }
                                put("mimeType", "text/plain")
                                put("size", blobBytes.size)
                            }
                        },
                )

            application {
                install(ContentNegotiation) { json(json) }
                routing {
                    route("/xrpc") {
                        xrpcMigrationRoutes(
                            identityService = h.identityService,
                            accountRepository = h.accounts,
                            tokenService = h.tokens,
                            repoImportService = h.repoImportService,
                            blobService = h.blobService,
                            signingKeyService = h.signingKeys,
                            hostedPlcOperationRepository = h.hostedPlcOps,
                            plcDirectoryClient = h.plcDirectory,
                            migrationStateStore = h.migrationStates,
                            plcOperationTokens = h.plcTokens,
                            passkeyStepUp = h.passkeyStepUp,
                        )
                    }
                }
            }

            // 1. reserveSigningKey returns the account's active did:key.
            val reserved =
                client.post("/xrpc/com.atproto.server.reserveSigningKey") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    contentType(ContentType.Application.Json)
                    setBody("""{"did":"$did"}""")
                }
            assertEquals(HttpStatusCode.OK, reserved.status, reserved.bodyAsText())
            val reservedKey =
                json
                    .parseToJsonElement(reserved.bodyAsText())
                    .jsonObject["signingKey"]!!
                    .jsonPrimitive.content
            assertTrue(reservedKey.startsWith("did:key:"))

            // 2. importRepo accepts a valid CAR v1 with public records.
            val imported =
                client.post("/xrpc/com.atproto.repo.importRepo") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    header(HttpHeaders.ContentType, "application/vnd.ipld.car")
                    setBody(sourceCar)
                }
            assertEquals(HttpStatusCode.OK, imported.status, imported.bodyAsText())

            // 3. listMissingBlobs reports the referenced blob before upload.
            val missingBefore =
                client.get("/xrpc/com.atproto.repo.listMissingBlobs") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                }
            assertEquals(HttpStatusCode.OK, missingBefore.status)
            val missingArray =
                json
                    .parseToJsonElement(missingBefore.bodyAsText())
                    .jsonObject["blobs"]!!
                    .jsonArray
            assertEquals(1, missingArray.size)
            assertEquals(blobCid.toString(), missingArray[0].jsonObject["cid"]!!.jsonPrimitive.content)

            // 4. Upload the blob, then verify listMissingBlobs is empty.
            h.blobService.uploadBlob(UploadBlobRequest(did, "text/plain", blobBytes))
            val missingAfter =
                client.get("/xrpc/com.atproto.repo.listMissingBlobs") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                }
            assertEquals(
                0,
                json
                    .parseToJsonElement(missingAfter.bodyAsText())
                    .jsonObject["blobs"]!!
                    .jsonArray.size,
            )

            // 5. getRecommendedDidCredentials exposes the account's handle, PDS, signing key, and rotation key.
            val creds =
                client.get("/xrpc/com.atproto.identity.getRecommendedDidCredentials") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                }
            assertEquals(HttpStatusCode.OK, creds.status, creds.bodyAsText())
            val credsObj = json.parseToJsonElement(creds.bodyAsText()).jsonObject
            assertEquals("at://${account.handle}", credsObj["alsoKnownAs"]!!.jsonArray[0].jsonPrimitive.content)

            // 6. signPlcOperation refuses requests without confirmation token or passkey step-up.
            val unsignedDenied =
                client.post("/xrpc/com.atproto.identity.signPlcOperation") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    contentType(ContentType.Application.Json)
                    setBody("""{}""")
                }
            assertEquals(HttpStatusCode.Forbidden, unsignedDenied.status)

            // 7. requestPlcOperationSignature issues a single-use token, signPlcOperation signs once, replay fails.
            val reqSig =
                client.post("/xrpc/com.atproto.identity.requestPlcOperationSignature") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                }
            assertEquals(HttpStatusCode.OK, reqSig.status)
            val issuedToken = assertNotNull(h.lastIssuedToken[account.id])
            val signedResp =
                client.post("/xrpc/com.atproto.identity.signPlcOperation") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    contentType(ContentType.Application.Json)
                    setBody("""{"token":"$issuedToken"}""")
                }
            assertEquals(HttpStatusCode.OK, signedResp.status, signedResp.bodyAsText())
            val signedOp = json.parseToJsonElement(signedResp.bodyAsText()).jsonObject["operation"]!!

            val replayDenied =
                client.post("/xrpc/com.atproto.identity.signPlcOperation") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    contentType(ContentType.Application.Json)
                    setBody("""{"token":"$issuedToken"}""")
                }
            assertEquals(HttpStatusCode.Forbidden, replayDenied.status)

            // 8. submitPlcOperation sends the signed operation to the PLC directory.
            val submitResp =
                client.post("/xrpc/com.atproto.identity.submitPlcOperation") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    contentType(ContentType.Application.Json)
                    setBody("""{"operation":$signedOp}""")
                }
            assertEquals(HttpStatusCode.OK, submitResp.status, submitResp.bodyAsText())
            assertEquals(2, h.plcDirectory.log(did.toString()).size)

            // 9. signPlcOperation also accepts a verified passkey step-up assertion.
            coEvery { h.passkeyStepUp.verify(account.id, any()) } returns true
            val passkeySigned =
                client.post("/xrpc/com.atproto.identity.signPlcOperation") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    contentType(ContentType.Application.Json)
                    setBody(
                        """
                        {
                          "passkeyChallenge": "chal",
                          "passkeyCredential": {
                            "id": "cred",
                            "rawId": "cred",
                            "response": {
                              "clientDataJSON": "e30",
                              "authenticatorData": "AQ",
                              "signature": "AQ",
                              "userHandle": null
                            }
                          }
                        }
                        """.trimIndent(),
                    )
                }
            assertEquals(HttpStatusCode.OK, passkeySigned.status, passkeySigned.bodyAsText())

            // 10. deactivateAccount / activateAccount toggle migration state without touching Account.isActive.
            val deactivated =
                client.post("/xrpc/com.atproto.server.deactivateAccount") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                    contentType(ContentType.Application.Json)
                    setBody("""{"deleteAfter":"2027-01-15T00:00:00Z"}""")
                }
            assertEquals(HttpStatusCode.OK, deactivated.status)
            assertTrue(assertNotNull(h.accounts.findById(account.id)).isActive)
            val statusDeactivated =
                json
                    .parseToJsonElement(
                        client
                            .get("/xrpc/com.atproto.server.checkAccountStatus") {
                                header(HttpHeaders.Authorization, "Bearer $bearer")
                            }.bodyAsText(),
                    ).jsonObject
            assertFalse(statusDeactivated["activated"]!!.jsonPrimitive.content.toBoolean())
            assertEquals("1", statusDeactivated["indexedRecords"]!!.jsonPrimitive.content)
            assertEquals("1", statusDeactivated["expectedBlobs"]!!.jsonPrimitive.content)
            assertEquals("1", statusDeactivated["importedBlobs"]!!.jsonPrimitive.content)

            val activated =
                client.post("/xrpc/com.atproto.server.activateAccount") {
                    header(HttpHeaders.Authorization, "Bearer $bearer")
                }
            assertEquals(HttpStatusCode.OK, activated.status)
            val statusActivated =
                json
                    .parseToJsonElement(
                        client
                            .get("/xrpc/com.atproto.server.checkAccountStatus") {
                                header(HttpHeaders.Authorization, "Bearer $bearer")
                            }.bodyAsText(),
                    ).jsonObject
            assertTrue(statusActivated["activated"]!!.jsonPrimitive.content.toBoolean())
        }

    @Test
    fun `importRepo rejects private LogDate collections and tampered CAR blocks`() =
        testApplication {
            val h = MigrationHarness()
            val account = h.createAccount("privacy")
            val did = AtprotoDid.require(requireNotNull(account.did))
            val bearer = h.tokenFor(account.id, did.toString())

            val privateCar =
                h.buildSignedCar(
                    did = did,
                    accountId = account.id,
                    collection = Nsid.require("studio.hypertext.logdate.entry"),
                    rkey = RecordKey.require("private1"),
                    value =
                        buildJsonObject {
                            put("\$type", "studio.hypertext.logdate.entry")
                            put("content", "secret journal")
                        },
                )
            val spaceCar =
                h.buildSignedCar(
                    did = did,
                    accountId = account.id,
                    collection = Nsid.require("app.logdate.space.sealed"),
                    rkey = RecordKey.require("sealed1"),
                    value =
                        buildJsonObject {
                            put("\$type", "app.logdate.space.sealed")
                            put("ciphertext", "abc")
                        },
                )
            val tampered = privateCar.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 0xFF).toByte() }

            application {
                install(ContentNegotiation) { json(json) }
                routing {
                    route("/xrpc") {
                        xrpcMigrationRoutes(
                            identityService = h.identityService,
                            accountRepository = h.accounts,
                            tokenService = h.tokens,
                            repoImportService = h.repoImportService,
                        )
                    }
                }
            }

            for (payload in listOf(privateCar, spaceCar, tampered)) {
                val resp =
                    client.post("/xrpc/com.atproto.repo.importRepo") {
                        header(HttpHeaders.Authorization, "Bearer $bearer")
                        header(HttpHeaders.ContentType, "application/vnd.ipld.car")
                        setBody(payload)
                    }
                assertEquals(HttpStatusCode.BadRequest, resp.status, resp.bodyAsText())
            }
            assertEquals(null, h.blockStore.readHead(did).getOrThrow())
        }

    @Test
    fun `atprotoConnectionRoutes gates external PDS access behind beta grant and server flag`() =
        testApplication {
            val h = MigrationHarness()
            val granted = h.createAccount("granted")
            val denied = h.createAccount("denied")
            val betaAccess = AccountBetaAccessService(InMemoryAccountBetaGrantRepository())
            betaAccess.grant(granted.id, AccountBetaFeature.ATPROTO_EXTERNAL_PDS, grantedBy = "ops")
            val service = mockk<AtprotoConnectionService>()
            coEvery { service.status(granted.id) } returns
                AtprotoConnectionSnapshot(AtprotoConnectionState.CONNECTED, 1, "2026-12-29T00:00:00Z", true, true)

            application {
                install(ContentNegotiation) { json(json) }
                routing {
                    route("/on") {
                        atprotoConnectionRoutes(
                            accounts = h.accounts,
                            tokens = h.tokens,
                            service = service,
                            metrics = AuthMetricsRegistry(),
                            betaAccess = betaAccess,
                            externalPdsEnabled = true,
                        )
                    }
                    route("/off") {
                        atprotoConnectionRoutes(
                            accounts = h.accounts,
                            tokens = h.tokens,
                            service = service,
                            metrics = AuthMetricsRegistry(),
                            betaAccess = betaAccess,
                            externalPdsEnabled = false,
                        )
                    }
                }
            }

            val grantedResp =
                client.get("/on/auth/atproto/connection") {
                    header(HttpHeaders.Authorization, "Bearer ${h.tokenFor(granted.id, granted.did)}")
                }
            assertEquals(HttpStatusCode.OK, grantedResp.status, grantedResp.bodyAsText())

            val deniedResp =
                client.get("/on/auth/atproto/connection") {
                    header(HttpHeaders.Authorization, "Bearer ${h.tokenFor(denied.id, denied.did)}")
                }
            assertEquals(HttpStatusCode.Conflict, deniedResp.status)

            val serverOffResp =
                client.get("/off/auth/atproto/connection") {
                    header(HttpHeaders.Authorization, "Bearer ${h.tokenFor(granted.id, granted.did)}")
                }
            assertEquals(HttpStatusCode.Conflict, serverOffResp.status)
        }

    private class MigrationHarness {
        val plcJson = Json { encodeDefaults = true }
        val accounts = InMemoryAccountRepository()
        val signingKeyRepo = InMemorySigningKeyRepository()
        val signingKeys = SigningKeyService(signingKeyRepo, "test-encryption-key-seed-at-least-32-chars")
        val hostedPlcOps = InMemoryHostedPlcOperationRepository()
        val plcDirectory = FakePlcDirectory()
        val identityConfig =
            AtprotoIdentityConfig(
                handleDomain = "logdate.app",
                pdsServiceEndpoint = "https://cloud.logdate.app",
            )
        val plcIdentityService = PlcIdentityService(signingKeys, identityConfig, hostedPlcOperationRepository = hostedPlcOps)
        val identityService = AtprotoIdentityService(accounts, signingKeys, identityConfig, plcIdentityService)
        val tokens = JwtTokenService("test-jwt-secret-value-at-least-32-bytes")
        val blockStore = InMemoryRepoBlockStore()
        val repoImportService = RepoImportService(blockStore, accounts, signingKeys)
        val migrationStates = InMemoryAtprotoMigrationStateStore()
        val lastIssuedToken = ConcurrentHashMap<Uuid, String>()
        val plcTokens =
            PlcOperationTokenService(
                deliverToken = { account, token, _ -> lastIssuedToken[account.id] = token },
            )
        val passkeyStepUp = mockk<PasskeyStepUp>()
        val blobService = InMemoryBlobService()

        suspend fun createAccount(username: String): Account {
            val id = Uuid.random()
            val activeKey = signingKeys.ensureActiveKey(id)
            val signingDidKey = didKeyFor(activeKey.publicKeyMultibase)
            val recoveryKp = EcKeySupport.generateKeyPair(EcCurve.P256)
            val recoveryDidKey =
                "did:key:" + EcKeySupport.encodePublicKeyMultibase(recoveryKp.public as ECPublicKey, EcCurve.P256)
            val handle = "$username.logdate.app"
            val unsignedGenesis =
                PlcOperations.atprotoGenesis(
                    handle = handle,
                    pdsServiceEndpoint = "https://cloud.logdate.app",
                    signingKeyDidKey = signingDidKey,
                    rotationKeys = listOf(recoveryDidKey, signingDidKey),
                )
            val curve = EcCurve.fromSigningKeyAlgorithm(activeKey.algorithm)!!
            val sig =
                Base64.getUrlEncoder().withoutPadding().encodeToString(
                    EcKeySupport.signSha256(signingKeys.decryptPrivateKey(activeKey), curve, PlcEncoding.encodeUnsigned(unsignedGenesis)),
                )
            val genesis = unsignedGenesis.signed(sig)
            val did = PlcEncoding.deriveDid(genesis)
            plcDirectory.submit(did, genesis).getOrThrow()
            val indexedCid = plcDirectory.log(did.toString()).last().cid
            hostedPlcOps.save(
                StoredHostedPlcOperation(
                    id = Uuid.random(),
                    accountId = id,
                    did = did.toString(),
                    cid = indexedCid,
                    operationType = genesis.type,
                    operationJson = plcJson.encodeToString(PlcOperation.serializer(), genesis),
                ),
            )
            return accounts.save(
                Account(
                    id = id,
                    username = username,
                    displayName = username,
                    did = did.toString(),
                    handle = handle,
                    signingKeyPublic = activeKey.publicKeyMultibase,
                    plcRecoveryDidKey = recoveryDidKey,
                    createdAt = Clock.System.now(),
                ),
            )
        }

        fun tokenFor(
            accountId: Uuid,
            did: String?,
        ): String = tokens.generateAccessToken(accountId.toString(), did)

        suspend fun buildSignedCar(
            did: AtprotoDid,
            accountId: Uuid,
            collection: Nsid,
            rkey: RecordKey,
            value: JsonObject,
        ): ByteArray {
            val activeKey = signingKeys.ensureActiveKey(accountId)
            val curve = EcCurve.fromSigningKeyAlgorithm(activeKey.algorithm)!!
            val privateKey = signingKeys.decryptPrivateKey(activeKey)
            val publicKey = EcKeySupport.decodePublicKey(activeKey.publicKeyMultibase).publicKey
            val signer =
                object : RepoCommitSigner {
                    override suspend fun sign(
                        commit: RepoCommit,
                        payload: ByteArray,
                    ): String = Base64.getUrlEncoder().withoutPadding().encodeToString(EcKeySupport.signSha256(privateKey, curve, payload))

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
                        return EcKeySupport.verifySha256(publicKey, curve, payload, Base64.getUrlDecoder().decode(padded))
                    }
                }
            val sourceStore = InMemoryRepoBlockStore()
            val engine = DefaultRepoEngine(sourceStore, signer = signer)
            engine.createRecord(did, collection, value, rkey).getOrThrow()
            return CarCodec.write(engine.export(did).getOrThrow())
        }
    }

    private class InMemoryBlobService : PdsBlobService {
        private val blobs = ConcurrentHashMap<Pair<String, String>, BlobDownload>()

        override suspend fun uploadBlob(request: UploadBlobRequest): Result<UploadBlobResponse> =
            runCatching {
                val cid = Cid.rawSha256(request.bytes)
                blobs[request.repo.toString() to cid.toString()] = BlobDownload(request.contentType, request.bytes)
                UploadBlobResponse(BlobRef(ref = CidLink(cid), mimeType = request.contentType, size = request.bytes.size.toLong()))
            }

        override suspend fun getBlob(request: GetBlobRequest): Result<BlobDownload?> =
            Result.success(blobs[request.did.toString() to request.cid.toString()])
    }
}
