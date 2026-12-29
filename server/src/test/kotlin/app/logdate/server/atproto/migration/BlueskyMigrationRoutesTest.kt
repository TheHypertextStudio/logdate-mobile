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
import app.logdate.server.config.RuntimeProfile
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.FakePlcDirectory
import app.logdate.server.identity.InMemorySigningKeyRepository
import app.logdate.server.identity.SigningKeyService
import app.logdate.server.identity.didKeyFor
import app.logdate.server.passkeys.PasskeyStepUp
import app.logdate.server.routes.blueskyMigrationRoutes
import app.logdate.shared.model.PasskeyAuthenticationOptions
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
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class BlueskyMigrationRoutesTest {
    private val json =
        Json {
            encodeDefaults = true
            explicitNulls = true
            ignoreUnknownKeys = true
        }

    @Test
    fun `config defaults are disabled and loopback is blocked in production`() {
        val defaults = BlueskyMigrationConfig.fromEnvironment(readEnv = { null })
        assertFalse(defaults.enabled)
        assertEquals(50L * 1024L * 1024L, defaults.maxRepoBytes)
        assertFalse(defaults.allowLoopbackSourcePds)
        assertTrue(AccountBetaFeature.ATPROTO_ACCOUNT_MIGRATION in AccountBetaFeature.WELL_KNOWN)

        val prod =
            BlueskyMigrationConfig.fromEnvironment(
                readEnv = { key ->
                    when (key) {
                        BlueskyMigrationConfig.ENABLED_ENV_VAR -> "true"
                        BlueskyMigrationConfig.ALLOW_LOOPBACK_ENV_VAR -> "true"
                        BlueskyMigrationConfig.MAX_REPO_BYTES_ENV_VAR -> "1024"
                        else -> null
                    }
                },
                profile = RuntimeProfile.PRODUCTION,
            )
        assertTrue(prod.enabled)
        assertEquals(1024L, prod.maxRepoBytes)
        assertFalse(prod.allowLoopbackSourcePds)

        assertFailsWith<IllegalArgumentException> {
            BlueskyMigrationConfig.fromEnvironment(readEnv = { if (it == BlueskyMigrationConfig.MAX_REPO_BYTES_ENV_VAR) "0" else null })
        }
    }

    @Test
    fun `source pds url validator rejects ssrf targets and accepts public https origins`() {
        assertEquals("https://bsky.social", validateSourcePdsUrl("https://bsky.social/"))
        assertEquals("https://pds.alice.org", validateSourcePdsUrl("https://pds.alice.org"))
        assertEquals("http://127.0.0.1:2583", validateSourcePdsUrl("http://127.0.0.1:2583", allowLoopback = true))

        listOf(
            "http://bsky.social",
            "https://127.0.0.1",
            "http://localhost:8080",
            "https://[::1]",
            "https://169.254.169.254",
            "https://10.0.0.1",
            "https://192.168.1.1",
            "https://172.16.0.5",
            "https://internal.service.local",
            "https://user:pass@bsky.social",
            "https://bsky.social?foo=bar",
            "https://bsky.social/extra/path",
        ).forEach { bad ->
            assertFailsWith<MigrationValidationException>("Should reject $bad") {
                validateSourcePdsUrl(bad, allowLoopback = false)
            }
        }
    }

    @Test
    fun `routes enforce owner auth global flag and beta grant`() =
        testApplication {
            val hOff = Harness(enabled = false)
            val user = hOff.createAccount("noflag", grantBeta = true)
            val token = hOff.tokenFor(user.id)
            configure(hOff)

            val noAuth = client.get("/api/v1/identity/migration/status")
            assertEquals(HttpStatusCode.Unauthorized, noAuth.status)

            val disabled =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"alice.bsky.social","identifier":"alice.bsky.social","password":"pw"}""")
                }
            assertEquals(HttpStatusCode.NotImplemented, disabled.status)
            assertEquals("MIGRATION_UNAVAILABLE", errorCode(disabled.bodyAsText()))
        }

    @Test
    fun `routes reject non-beta account when global flag is enabled`() =
        testApplication {
            val h = Harness(enabled = true)
            val user = h.createAccount("nobeta", grantBeta = false)
            val token = h.tokenFor(user.id)
            configure(h)

            val forbidden =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"alice.bsky.social","identifier":"alice.bsky.social","password":"pw"}""")
                }
            assertEquals(HttpStatusCode.Forbidden, forbidden.status)
            assertEquals("MIGRATION_UNAVAILABLE", errorCode(forbidden.bodyAsText()))
        }

    @Test
    fun `identity_only migration moves did puts recovery key first activates logdate and never stores secrets`() =
        testApplication {
            val h = Harness(enabled = true)
            val recoveryKey = "did:key:${EcPrivateKey.generate(EcCurve.K256).publicKey.toMultikey()}"
            val account = h.createAccount("migrator", recoveryDidKey = recoveryKey, grantBeta = true)
            val otherAccount = h.createAccount("stranger", grantBeta = true)
            val token = h.tokenFor(account.id)
            val otherToken = h.tokenFor(otherAccount.id)
            val sourcePassword = "super-secret-app-password-999"
            val plcEmailToken = "SECRET-PLC-EMAIL-TOKEN-777"
            configure(h)

            val inspectResp =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(
                        """
                        {
                          "handle": "${h.sourceHandle}",
                          "password": "$sourcePassword"
                        }
                        """.trimIndent(),
                    )
                }
            assertEquals(HttpStatusCode.OK, inspectResp.status, inspectResp.bodyAsText())
            assertEquals(h.sourceHandle, h.sourcePds.lastIdentifier)
            assertEquals("no-store", inspectResp.headers[HttpHeaders.CacheControl])
            val inspectData =
                json
                    .parseToJsonElement(inspectResp.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject
            val migrationId = inspectData["migrationId"]!!.jsonPrimitive.content
            assertEquals("identity_only", inspectData["recommendedMode"]!!.jsonPrimitive.content)
            assertEquals(h.sourceDid.toString(), inspectData["did"]!!.jsonPrimitive.content)
            assertEquals(1, inspectData["blobCount"]!!.jsonPrimitive.int)
            assertFalse(inspectResp.bodyAsText().contains(sourcePassword))

            // Another account cannot read this migration session.
            val strangerRead =
                client.get("/api/v1/identity/migration/$migrationId") {
                    header(HttpHeaders.Authorization, "Bearer $otherToken")
                }
            assertEquals(HttpStatusCode.NotFound, strangerRead.status)

            // Stored session never contains the source password.
            val storedAfterInspect = assertNotNull(h.sessionStore.findForAccount(account.id, migrationId))
            assertFalse(storedAfterInspect.toString().contains(sourcePassword))
            assertFalse(storedAfterInspect.toString().contains("source-access-jwt"))

            // Stage in default identity_only mode: no CAR/blob copy occurs, recovery key is FIRST.
            val stageResp =
                client.post("/api/v1/identity/migration/stage") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"migrationId":"$migrationId"}""")
                }
            assertEquals(HttpStatusCode.OK, stageResp.status, stageResp.bodyAsText())
            val stageData =
                json
                    .parseToJsonElement(stageResp.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject
            assertEquals("awaiting_confirmation", stageData["phase"]!!.jsonPrimitive.content)
            assertEquals("identity_only", stageData["mode"]!!.jsonPrimitive.content)
            assertEquals(0, stageData["importedRecords"]!!.jsonPrimitive.int)
            assertEquals(0, stageData["importedBlobs"]!!.jsonPrimitive.int)
            assertEquals(0, h.sourcePds.repoDownloadCalls)
            assertEquals(0, h.sourcePds.blobDownloadCalls)
            assertEquals(1, h.sourcePds.plcTokenRequests)
            val plannedRotationKeys =
                stageData["plannedCredentials"]!!
                    .jsonObject["rotationKeys"]!!
                    .jsonArray
                    .map { it.jsonPrimitive.content }
            assertEquals(recoveryKey, plannedRotationKeys.first())
            val reservedKey = stageData["reservedSigningKey"]!!.jsonPrimitive.content
            assertEquals(reservedKey, plannedRotationKeys[1])
            val challenge =
                stageData["passkey"]!!
                    .jsonObject["challenge"]!!
                    .jsonPrimitive.content

            // Wrong challenge is rejected before PLC signing.
            val wrongChallenge =
                client.post("/api/v1/identity/migration/complete") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(completeJson(migrationId, plcEmailToken, "wrong-challenge"))
                }
            assertEquals(HttpStatusCode.Forbidden, wrongChallenge.status)
            assertEquals(0, h.sourcePds.signPlcCalls)

            // Valid completion updates PLC, account, activates LogDate PDS, deactivates source PDS.
            val completeResp =
                client.post("/api/v1/identity/migration/complete") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(completeJson(migrationId, plcEmailToken, challenge))
                }
            assertEquals(HttpStatusCode.OK, completeResp.status, completeResp.bodyAsText())
            val completeData =
                json
                    .parseToJsonElement(completeResp.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject
            assertEquals("complete", completeData["phase"]!!.jsonPrimitive.content)
            assertTrue(completeData["logdatePdsActivated"]!!.jsonPrimitive.boolean)
            assertTrue(completeData["sourceDeactivated"]!!.jsonPrimitive.boolean)
            assertEquals(recoveryKey, completeData["rotationKeys"]!!.jsonArray[0].jsonPrimitive.content)
            assertFalse(completeResp.bodyAsText().contains(plcEmailToken))

            val updatedAccount = assertNotNull(h.accounts.findById(account.id))
            assertEquals(h.sourceDid.toString(), updatedAccount.did)
            assertEquals(h.sourceHandle, updatedAccount.handle)
            assertEquals(h.sourceDid.toString(), updatedAccount.publicIdentityDid)
            assertTrue(h.migrationStates.get(account.id).activated)
            assertEquals(1, h.sourcePds.deactivateCalls)
            assertEquals(1, h.sourcePds.deleteSessionCalls)

            // Source session tokens are scrubbed after completion.
            val finalSession = assertNotNull(h.sessionStore.findForAccount(account.id, migrationId))
            assertNull(finalSession.encryptedAccessJwt)
            assertNull(finalSession.encryptedRefreshJwt)
            assertNull(finalSession.passkeyChallenge)

            val statusResp =
                client.get("/api/v1/identity/migration/status") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            assertEquals(HttpStatusCode.OK, statusResp.status)
            assertEquals(
                "complete",
                json
                    .parseToJsonElement(statusResp.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject["phase"]!!
                    .jsonPrimitive.content,
            )
            assertFalse(statusResp.bodyAsText().contains(plcEmailToken))
            assertFalse(statusResp.bodyAsText().contains(sourcePassword))

            // Decode every response envelope into its typed DTO and verify all wire fields and redaction.
            val typedInspect = json.decodeFromString<BlueskyMigrationInspectResponse>(inspectResp.bodyAsText())
            assertTrue(typedInspect.success)
            with(typedInspect.data) {
                assertEquals(migrationId, this.migrationId)
                assertEquals(h.sourceDid.toString(), did)
                assertEquals(h.sourceHandle, handle)
                assertEquals("https://bsky.social", sourcePdsUrl)
                assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, recommendedMode)
                assertEquals("identity_only", recommendedMode.wireValue)
                assertEquals(BlueskyMigrationConfig.DEFAULT_MAX_REPO_BYTES, maxRepoBytes)
                assertNotNull(estimatedRepoBytes)
                assertEquals(1, blobCount)
                assertTrue(repoActive)
                assertEquals("3m4k2rev", repoRev)
                assertTrue(currentRotationKeys.isNotEmpty())
                assertEquals("https://bsky.social", currentPdsEndpoint)
                assertEquals(BlueskyMigrationPhase.INSPECTED, phase)
            }

            val typedStage = json.decodeFromString<BlueskyMigrationStageResponse>(stageResp.bodyAsText())
            assertTrue(typedStage.success)
            with(typedStage.data) {
                assertEquals(migrationId, this.migrationId)
                assertEquals(h.sourceDid.toString(), did)
                assertEquals(h.sourceHandle, handle)
                assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, mode)
                assertEquals(BlueskyMigrationPhase.AWAITING_CONFIRMATION, phase)
                assertEquals(reservedKey, reservedSigningKey)
                assertEquals(0, importedRecords)
                assertEquals(0, importedBlobs)
                assertEquals(emptyMap(), importedCollectionCounts)
                assertTrue(plcTokenRequested)
                assertEquals(recoveryKey, plannedCredentials.rotationKeys.first())
                assertEquals(challenge, passkey.challenge)
            }

            val typedComplete = json.decodeFromString<BlueskyMigrationCompleteResponse>(completeResp.bodyAsText())
            assertTrue(typedComplete.success)
            with(typedComplete.data) {
                assertEquals(migrationId, this.migrationId)
                assertEquals(h.sourceDid.toString(), did)
                assertEquals(h.sourceHandle, handle)
                assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, mode)
                assertEquals(BlueskyMigrationPhase.COMPLETE, phase)
                assertTrue(logdatePdsActivated)
                assertTrue(sourceDeactivated)
                assertNull(sourceDeactivationNote)
                assertEquals(recoveryKey, rotationKeys.first())
                assertEquals(0, importedRecords)
                assertEquals(0, importedBlobs)
                assertEquals(emptyMap(), importedCollectionCounts)
            }

            val typedStatus = json.decodeFromString<BlueskyMigrationStatusResponse>(statusResp.bodyAsText())
            assertTrue(typedStatus.success)
            with(typedStatus.data) {
                assertEquals(migrationId, this.migrationId)
                assertEquals(h.sourceDid.toString(), did)
                assertEquals(h.sourceHandle, handle)
                assertEquals("https://bsky.social", sourcePdsUrl)
                assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, mode)
                assertEquals(BlueskyMigrationPhase.COMPLETE, phase)
                assertNotNull(estimatedRepoBytes)
                assertEquals(1, blobCount)
                assertEquals(0, importedRecords)
                assertEquals(0, importedBlobs)
                assertEquals(emptyMap(), importedCollectionCounts)
                assertEquals(reservedKey, reservedSigningKey)
                assertEquals(true, sourceDeactivated)
                assertNull(sourceDeactivationNote)
                assertNull(failureReason)
                assertTrue(updatedAt.isNotBlank())
            }

            // Cover malformed JSON handling, default status() call, config.maxSessions, and request redaction.
            val badJson =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("{not-valid-json")
                }
            assertEquals(HttpStatusCode.BadRequest, badJson.status)
            assertEquals("MIGRATION_INVALID_REQUEST", errorCode(badJson.bodyAsText()))
            assertEquals(migrationId, h.service.status(account)?.migrationId)
            assertEquals(BlueskyMigrationConfig.DEFAULT_MAX_SESSIONS, h.service.config.maxSessions)
            assertFalse(
                BlueskyMigrationInspectRequest("h", null, "id", sourcePassword).toString().contains(sourcePassword),
            )
            assertFalse(
                BlueskyMigrationCompleteRequest(
                    migrationId,
                    plcEmailToken,
                    challenge,
                    app.logdate.shared.model.PasskeyAuthenticationResponse(
                        "c",
                        "c",
                        app.logdate.shared.model
                            .AuthenticatorAssertionResponse("a", "b", "c", null),
                    ),
                ).toString().contains(plcEmailToken),
            )
        }

    @Test
    fun `complete succeeds when source pds deactivation fails transiently after plc cutover`() =
        testApplication {
            val h = Harness(enabled = true)
            h.sourcePds.failDeactivate = true
            val account = h.createAccount("resilient", grantBeta = true)
            val token = h.tokenFor(account.id)
            configure(h)

            val migrationId = inspectAndStage(token, h)
            val challenge = assertNotNull(h.sessionStore.findForAccount(account.id, migrationId)?.passkeyChallenge)
            val completeResp =
                client.post("/api/v1/identity/migration/complete") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(completeJson(migrationId, "valid-plc-token", challenge))
                }
            assertEquals(HttpStatusCode.OK, completeResp.status, completeResp.bodyAsText())
            val data =
                json
                    .parseToJsonElement(completeResp.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject
            assertTrue(data["logdatePdsActivated"]!!.jsonPrimitive.boolean)
            assertFalse(data["sourceDeactivated"]!!.jsonPrimitive.boolean)
            assertNotNull(data["sourceDeactivationNote"]?.jsonPrimitive?.content)
        }

    @Test
    fun `full_repo mode imports repo and blobs under cap and refuses over cap with 413`() =
        testApplication {
            val hOk = Harness(enabled = true, maxRepoBytes = 1024L * 1024L)
            val account = hOk.createAccount("fullrepo", grantBeta = true)
            val token = hOk.tokenFor(account.id)
            configure(hOk)

            val inspect =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"${hOk.sourceHandle}","identifier":"${hOk.sourceHandle}","password":"pw"}""")
                }
            val migrationId =
                json
                    .parseToJsonElement(inspect.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject["migrationId"]!!
                    .jsonPrimitive.content

            val stage =
                client.post("/api/v1/identity/migration/stage") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"migrationId":"$migrationId","mode":"full_repo"}""")
                }
            assertEquals(HttpStatusCode.OK, stage.status, stage.bodyAsText())
            val stageData =
                json
                    .parseToJsonElement(stage.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject
            assertEquals(1, stageData["importedRecords"]!!.jsonPrimitive.int)
            assertEquals(1, stageData["importedBlobs"]!!.jsonPrimitive.int)
            val typedStage = json.decodeFromString<BlueskyMigrationStageResponse>(stage.bodyAsText())
            assertEquals(mapOf("app.bsky.feed.post" to 1), typedStage.data.importedCollectionCounts)
            assertEquals(1, hOk.sourcePds.repoDownloadCalls)
            assertEquals(1, hOk.sourcePds.blobDownloadCalls)
        }

    @Test
    fun `full_repo mode refuses repo exceeding maxRepoBytes with 413`() =
        testApplication {
            val h = Harness(enabled = true, maxRepoBytes = 64L)
            h.sourcePds.estimatedRepoBytes = 128L
            val account = h.createAccount("overcap", grantBeta = true)
            val token = h.tokenFor(account.id)
            configure(h)

            val inspect =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"${h.sourceHandle}","identifier":"${h.sourceHandle}","password":"pw"}""")
                }
            val migrationId =
                json
                    .parseToJsonElement(inspect.bodyAsText())
                    .jsonObject["data"]!!
                    .jsonObject["migrationId"]!!
                    .jsonPrimitive.content

            val stage =
                client.post("/api/v1/identity/migration/stage") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"migrationId":"$migrationId","mode":"full_repo"}""")
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, stage.status, stage.bodyAsText())
            assertEquals("MIGRATION_QUOTA_EXCEEDED", errorCode(stage.bodyAsText()))
            assertEquals(
                "failed",
                h.sessionStore
                    .findForAccount(account.id, migrationId)
                    ?.phase
                    ?.wireValue,
            )
        }

    @Test
    fun `inspect rejects mismatched source credentials and already-claimed did`() =
        testApplication {
            val h = Harness(enabled = true)
            val first = h.createAccount("owner1", grantBeta = true)
            val second = h.createAccount("owner2", grantBeta = true)
            h.accounts.save(first.copy(did = null))
            val existing = h.accounts.findById(first.id)!!
            h.accounts.updateIdentityIfUnchanged(existing, existing.copy(did = h.sourceDid.toString()))
            configure(h)

            val claimed =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer ${h.tokenFor(second.id)}")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"${h.sourceHandle}","identifier":"${h.sourceHandle}","password":"pw"}""")
                }
            assertEquals(HttpStatusCode.Conflict, claimed.status)
            assertEquals("MIGRATION_CONFLICT", errorCode(claimed.bodyAsText()))

            h.sourcePds.failCreateSession = true
            val authFail =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer ${h.tokenFor(first.id)}")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"${h.sourceHandle}","identifier":"${h.sourceHandle}","password":"wrong"}""")
                }
            assertEquals(HttpStatusCode.Unauthorized, authFail.status)
            assertEquals("MIGRATION_SOURCE_AUTH_FAILED", errorCode(authFail.bodyAsText()))
        }

    private suspend fun ApplicationTestBuilder.inspectAndStage(
        token: String,
        h: Harness,
    ): String {
        val inspect =
            client.post("/api/v1/identity/migration/inspect") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody("""{"handle":"${h.sourceHandle}","identifier":"${h.sourceHandle}","password":"pw"}""")
            }
        assertEquals(HttpStatusCode.OK, inspect.status)
        val migrationId =
            json
                .parseToJsonElement(inspect.bodyAsText())
                .jsonObject["data"]!!
                .jsonObject["migrationId"]!!
                .jsonPrimitive.content
        val stage =
            client.post("/api/v1/identity/migration/stage") {
                header(HttpHeaders.Authorization, "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody("""{"migrationId":"$migrationId"}""")
            }
        assertEquals(HttpStatusCode.OK, stage.status)
        return migrationId
    }

    private fun ApplicationTestBuilder.configure(h: Harness) {
        application {
            install(ContentNegotiation) { json(json) }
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

    private fun completeJson(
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

    private fun errorCode(body: String): String? =
        json
            .parseToJsonElement(body)
            .jsonObject["error"]
            ?.jsonObject
            ?.get("code")
            ?.jsonPrimitive
            ?.content

    private class FakeSourcePdsClient(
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

    private class Harness(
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
            kotlinx.coroutines.runBlocking { plcDirectory.submit(sourceDid, genesis).getOrThrow() }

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
                object : studio.hypertext.atproto.plc.PlcDirectoryClient by plcDirectory {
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
            kotlinx.coroutines.runBlocking {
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
                    kotlinx.serialization.json.buildJsonObject {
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
}
