@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.oauth

import app.logdate.server.auth.Account
import app.logdate.server.configureAuthV1TestApp
import app.logdate.server.database.OAuthExternalContentUsageTable
import app.logdate.server.database.support.withH2Database
import app.logdate.shared.model.AccountStorageMode
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

class ExternalContentQuotaTest {
    @Test
    fun `parses LOGDATE_EXTERNAL_CONTENT_MAX_BYTES with conservative 25 MiB default`() {
        assertEquals(25L * 1024L * 1024L, ExternalContentQuota.maxBytesFromEnvironment { null })
        assertEquals(25L * 1024L * 1024L, ExternalContentQuota.maxBytesFromEnvironment { "" })
        assertEquals(25L * 1024L * 1024L, ExternalContentQuota.maxBytesFromEnvironment { "invalid" })
        assertEquals(25L * 1024L * 1024L, ExternalContentQuota.maxBytesFromEnvironment { "-10" })
        assertEquals(4096L, ExternalContentQuota.maxBytesFromEnvironment { "4096" })
        assertEquals(0L, ExternalContentQuota.maxBytesFromEnvironment { "0" })
    }

    @Test
    fun `in-memory and postgres usage stores reserve release and enforce caps atomically`() =
        runTest {
            verifyStore(InMemoryExternalContentUsageStore())
            withH2Database(OAuthExternalContentUsageTable) {
                runBlocking {
                    verifyStore(PostgreSQLExternalContentUsageStore())
                }
            }
        }

    private suspend fun verifyStore(store: ExternalContentUsageStore) {
        val did = "did:plc:cap-${Uuid.random()}"
        assertEquals(0L, store.bytesUsed(did))
        assertTrue(store.tryReserve(did, 60L, 100L))
        assertEquals(60L, store.bytesUsed(did))
        assertFalse(store.tryReserve(did, 50L, 100L))
        assertEquals(60L, store.bytesUsed(did))
        assertTrue(store.tryReserve(did, 40L, 100L))
        assertEquals(100L, store.bytesUsed(did))
        store.release(did, 30L)
        assertEquals(70L, store.bytesUsed(did))
        store.release(did, 500L)
        assertEquals(0L, store.bytesUsed(did))
    }

    @Test
    fun `third-party OAuth repo writes and blob uploads enforce external cap while LogDate collections stay blocked`() =
        testApplication {
            val quota = ExternalContentQuota(maxBytesPerAccount = 200L)
            val env =
                configureAuthV1TestApp(
                    personalSpaceEnabled = true,
                    externalContentQuota = quota,
                )
            val account =
                runBlocking {
                    val saved =
                        env.accountRepository.save(
                            Account(
                                id = Uuid.random(),
                                username = "quotauser",
                                displayName = "Quota User",
                                createdAt = Clock.System.now(),
                                storageMode = AccountStorageMode.PERSONAL_SPACE_V1,
                            ),
                        )
                    val ensured = env.atprotoIdentityService.ensureIdentity(saved)
                    val did = requireNotNull(ensured.did)
                    env.accountRepository.recordPublicIdentity(ensured.id, did)
                    env.accountRepository.findById(ensured.id) ?: ensured
                }
            val did = requireNotNull(account.did)
            val clientKey = generateP256KeyPair()
            val accessToken =
                env.oauthAccessTokenService
                    .issueAccessToken(
                        subjectDid = did,
                        clientId = "https://thirdparty.example/client.json",
                        scope = "atproto transition:generic",
                        keyThumbprint = env.oauthDpopVerifier.jwkThumbprint(publicJwk(clientKey)),
                    ).token
            var seq = 0

            fun proof(path: String) =
                createDpopProof(
                    keyPair = clientKey,
                    method = "POST",
                    htu = "http://localhost$path",
                    nonce = env.oauthNonceService.currentNonce(),
                    ath = env.oauthDpopVerifier.accessTokenHash(accessToken),
                    jti = "quota-proof-${seq++}",
                )

            // LogDate collections remain permanently blocked from third-party OAuth.
            for (collection in listOf("app.logdate.entry", "studio.hypertext.logdate.journal")) {
                val blocked =
                    client.post("/xrpc/com.atproto.repo.createRecord") {
                        header(HttpHeaders.Authorization, "DPoP $accessToken")
                        header("DPoP", proof("/xrpc/com.atproto.repo.createRecord"))
                        contentType(ContentType.Application.Json)
                        setBody("""{"repo":"$did","collection":"$collection","record":{"text":"nope"}}""")
                    }
                assertEquals(HttpStatusCode.Forbidden, blocked.status, collection)
            }

            // First non-LogDate record succeeds under the 200-byte cap.
            val firstWrite =
                client.post("/xrpc/com.atproto.repo.createRecord") {
                    header(HttpHeaders.Authorization, "DPoP $accessToken")
                    header("DPoP", proof("/xrpc/com.atproto.repo.createRecord"))
                    contentType(ContentType.Application.Json)
                    setBody("""{"repo":"$did","collection":"com.example.note","rkey":"n1","record":{"text":"${"a".repeat(80)}"}}""")
                }
            assertEquals(HttpStatusCode.OK, firstWrite.status, firstWrite.bodyAsText())

            // Oversized second write hits 413 ExternalStorageLimitExceeded.
            val overWrite =
                client.post("/xrpc/com.atproto.repo.createRecord") {
                    header(HttpHeaders.Authorization, "DPoP $accessToken")
                    header("DPoP", proof("/xrpc/com.atproto.repo.createRecord"))
                    contentType(ContentType.Application.Json)
                    setBody("""{"repo":"$did","collection":"com.example.note","rkey":"n2","record":{"text":"${"b".repeat(160)}"}}""")
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, overWrite.status, overWrite.bodyAsText())
            assertEquals(
                "ExternalStorageLimitExceeded",
                Json
                    .parseToJsonElement(overWrite.bodyAsText())
                    .jsonObject["error"]
                    ?.jsonPrimitive
                    ?.content,
            )

            // Oversized blob upload hits 413 ExternalStorageLimitExceeded.
            val overBlob =
                client.post("/xrpc/com.atproto.repo.uploadBlob") {
                    header(HttpHeaders.Authorization, "DPoP $accessToken")
                    header("DPoP", proof("/xrpc/com.atproto.repo.uploadBlob"))
                    contentType(ContentType.Text.Plain)
                    setBody(ByteArray(150) { 65 })
                }
            assertEquals(HttpStatusCode.PayloadTooLarge, overBlob.status, overBlob.bodyAsText())
            assertEquals(
                "ExternalStorageLimitExceeded",
                Json
                    .parseToJsonElement(overBlob.bodyAsText())
                    .jsonObject["error"]
                    ?.jsonPrimitive
                    ?.content,
            )

            // Delete still succeeds even when near/at the cap.
            val deleteRes =
                client.post("/xrpc/com.atproto.repo.deleteRecord") {
                    header(HttpHeaders.Authorization, "DPoP $accessToken")
                    header("DPoP", proof("/xrpc/com.atproto.repo.deleteRecord"))
                    contentType(ContentType.Application.Json)
                    setBody("""{"repo":"$did","collection":"com.example.note","rkey":"n1"}""")
                }
            assertEquals(HttpStatusCode.OK, deleteRes.status, deleteRes.bodyAsText())

            // First-party Bearer write is unaffected by the external-content cap.
            val ownerBearer = env.tokenService.generateAccessToken(account.id.toString())
            val ownerWrite =
                client.post("/xrpc/com.atproto.repo.createRecord") {
                    header(HttpHeaders.Authorization, "Bearer $ownerBearer")
                    contentType(ContentType.Application.Json)
                    setBody("""{"repo":"$did","collection":"com.example.note","rkey":"owner1","record":{"text":"${"z".repeat(400)}"}}""")
                }
            assertEquals(HttpStatusCode.OK, ownerWrite.status, ownerWrite.bodyAsText())
        }
}
