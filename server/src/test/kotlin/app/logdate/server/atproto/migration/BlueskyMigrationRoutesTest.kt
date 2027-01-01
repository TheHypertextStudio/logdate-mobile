@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto.migration

import app.logdate.shared.model.AuthenticatorAssertionResponse
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcPrivateKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.ExperimentalUuidApi

class BlueskyMigrationRoutesTest {
    private val json = migrationTestJson

    @Test
    fun `identity_only migration moves did puts recovery key first activates logdate and never stores secrets`() =
        testApplication {
            val h = BlueskyMigrationHarness(enabled = true)
            val recoveryKey = "did:key:${EcPrivateKey.generate(EcCurve.K256).publicKey.toMultikey()}"
            val account = h.createAccount("migrator", recoveryDidKey = recoveryKey, grantBeta = true)
            val otherAccount = h.createAccount("stranger", grantBeta = true)
            val token = h.tokenFor(account.id)
            val otherToken = h.tokenFor(otherAccount.id)
            val sourcePassword = "super-secret-app-password-999"
            val plcEmailToken = "SECRET-PLC-EMAIL-TOKEN-777"
            configureMigrationApp(h)

            val inspectResp =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"${h.sourceHandle}","password":"$sourcePassword"}""")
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

            val strangerRead =
                client.get("/api/v1/identity/migration/$migrationId") {
                    header(HttpHeaders.Authorization, "Bearer $otherToken")
                }
            assertEquals(HttpStatusCode.NotFound, strangerRead.status)

            val storedAfterInspect = assertNotNull(h.sessionStore.findForAccount(account.id, migrationId))
            assertFalse(storedAfterInspect.toString().contains(sourcePassword))
            assertFalse(storedAfterInspect.toString().contains("source-access-jwt"))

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

            val wrongChallenge =
                client.post("/api/v1/identity/migration/complete") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(migrationCompleteJson(migrationId, plcEmailToken, "wrong-challenge"))
                }
            assertEquals(HttpStatusCode.Forbidden, wrongChallenge.status)
            assertEquals(0, h.sourcePds.signPlcCalls)

            val completeResp =
                client.post("/api/v1/identity/migration/complete") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(migrationCompleteJson(migrationId, plcEmailToken, challenge))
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

            val finalSession = assertNotNull(h.sessionStore.findForAccount(account.id, migrationId))
            assertNull(finalSession.encryptedAccessJwt)
            assertNull(finalSession.encryptedRefreshJwt)
            assertNull(finalSession.passkeyChallenge)

            val statusResp =
                client.get("/api/v1/identity/migration/status") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                }
            assertEquals(HttpStatusCode.OK, statusResp.status)
            assertFalse(statusResp.bodyAsText().contains(plcEmailToken))
            assertFalse(statusResp.bodyAsText().contains(sourcePassword))

            assertTypedResponses(
                h = h,
                account = account,
                migrationId = migrationId,
                recoveryKey = recoveryKey,
                reservedKey = reservedKey,
                challenge = challenge,
                inspectBody = inspectResp.bodyAsText(),
                stageBody = stageResp.bodyAsText(),
                completeBody = completeResp.bodyAsText(),
                statusBody = statusResp.bodyAsText(),
            )

            val badJson =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody("{not-valid-json")
                }
            assertEquals(HttpStatusCode.BadRequest, badJson.status)
            assertEquals("MIGRATION_INVALID_REQUEST", migrationErrorCode(badJson.bodyAsText()))
            assertEquals(BlueskyMigrationConfig.DEFAULT_MAX_SESSIONS, h.service.config.maxSessions)
            assertFalse(BlueskyMigrationInspectRequest("h", null, "id", sourcePassword).toString().contains(sourcePassword))
            assertFalse(
                BlueskyMigrationCompleteRequest(
                    migrationId,
                    plcEmailToken,
                    challenge,
                    PasskeyAuthenticationResponse("c", "c", AuthenticatorAssertionResponse("a", "b", "c", null)),
                ).toString()
                    .contains(plcEmailToken),
            )
        }

    @Test
    fun `complete succeeds when source pds deactivation fails transiently after plc cutover`() =
        testApplication {
            val h = BlueskyMigrationHarness(enabled = true)
            h.sourcePds.failDeactivate = true
            val account = h.createAccount("resilient", grantBeta = true)
            val token = h.tokenFor(account.id)
            configureMigrationApp(h)

            val migrationId = inspectAndStage(token, h)
            val challenge = assertNotNull(h.sessionStore.findForAccount(account.id, migrationId)?.passkeyChallenge)
            val completeResp =
                client.post("/api/v1/identity/migration/complete") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    contentType(ContentType.Application.Json)
                    setBody(migrationCompleteJson(migrationId, "valid-plc-token", challenge))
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
            val hOk = BlueskyMigrationHarness(enabled = true, maxRepoBytes = 1024L * 1024L)
            val account = hOk.createAccount("fullrepo", grantBeta = true)
            val token = hOk.tokenFor(account.id)
            configureMigrationApp(hOk)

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
            val typedStage = json.decodeFromString<BlueskyMigrationStageResponse>(stage.bodyAsText())
            assertEquals(1, typedStage.data.importedRecords)
            assertEquals(1, typedStage.data.importedBlobs)
            assertEquals(mapOf("app.bsky.feed.post" to 1), typedStage.data.importedCollectionCounts)
            assertEquals(1, hOk.sourcePds.repoDownloadCalls)
            assertEquals(1, hOk.sourcePds.blobDownloadCalls)
        }

    @Test
    fun `full_repo mode refuses repo exceeding maxRepoBytes with 413`() =
        testApplication {
            val h = BlueskyMigrationHarness(enabled = true, maxRepoBytes = 64L)
            h.sourcePds.estimatedRepoBytes = 128L
            val account = h.createAccount("overcap", grantBeta = true)
            val token = h.tokenFor(account.id)
            configureMigrationApp(h)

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
            assertEquals("MIGRATION_QUOTA_EXCEEDED", migrationErrorCode(stage.bodyAsText()))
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
            val h = BlueskyMigrationHarness(enabled = true)
            val first = h.createAccount("owner1", grantBeta = true)
            val second = h.createAccount("owner2", grantBeta = true)
            h.accounts.save(first.copy(did = null))
            val existing = h.accounts.findById(first.id)!!
            h.accounts.updateIdentityIfUnchanged(existing, existing.copy(did = h.sourceDid.toString()))
            configureMigrationApp(h)

            val claimed =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer ${h.tokenFor(second.id)}")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"${h.sourceHandle}","identifier":"${h.sourceHandle}","password":"pw"}""")
                }
            assertEquals(HttpStatusCode.Conflict, claimed.status)
            assertEquals("MIGRATION_CONFLICT", migrationErrorCode(claimed.bodyAsText()))

            h.sourcePds.failCreateSession = true
            val authFail =
                client.post("/api/v1/identity/migration/inspect") {
                    header(HttpHeaders.Authorization, "Bearer ${h.tokenFor(first.id)}")
                    contentType(ContentType.Application.Json)
                    setBody("""{"handle":"${h.sourceHandle}","identifier":"${h.sourceHandle}","password":"wrong"}""")
                }
            assertEquals(HttpStatusCode.Unauthorized, authFail.status)
            assertEquals("MIGRATION_SOURCE_AUTH_FAILED", migrationErrorCode(authFail.bodyAsText()))
        }

    private fun assertTypedResponses(
        h: BlueskyMigrationHarness,
        account: app.logdate.server.auth.Account,
        migrationId: String,
        recoveryKey: String,
        reservedKey: String,
        challenge: String,
        inspectBody: String,
        stageBody: String,
        completeBody: String,
        statusBody: String,
    ) {
        val typedInspect = json.decodeFromString<BlueskyMigrationInspectResponse>(inspectBody)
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
        val typedStage = json.decodeFromString<BlueskyMigrationStageResponse>(stageBody)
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
        val typedComplete = json.decodeFromString<BlueskyMigrationCompleteResponse>(completeBody)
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
        val typedStatus = json.decodeFromString<BlueskyMigrationStatusResponse>(statusBody)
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
        assertEquals(migrationId, h.service.status(account)?.migrationId)
    }

    private suspend fun ApplicationTestBuilder.inspectAndStage(
        token: String,
        h: BlueskyMigrationHarness,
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
}
