package app.logdate.server.database

import app.logdate.server.database.support.withH2Database
import app.logdate.server.oauth.StoredAuthorizationCode
import app.logdate.server.oauth.StoredAuthorizationRequest
import app.logdate.server.oauth.StoredRefreshToken
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/**
 * Integration tests for [PostgreSQLOAuthRuntimeStateRepository] focusing on OAuth 2.0 state persistence.
 *
 * This test suite exercises the storage, lookup, and consumption patterns for:
 * - Temporary OAuth authorization requests.
 * - Short-lived authorization codes (ensuring single-use semantics).
 * - Persistent refresh tokens, including revocation and manual deletion.
 *
 * The tests use an H2 database to simulate the relational storage environment required
 * for securing the OAuth flow.
 */
class PostgreSQLOAuthRuntimeStateRepositoryTest {
    @Test
    fun `oauth runtime repository stores and consumes state`() =
        runTest {
            withH2Database(
                OAuthAuthorizationRequestsTable,
                OAuthAuthorizationCodesTable,
                OAuthRefreshTokensTable,
            ) {
                val repository = PostgreSQLOAuthRuntimeStateRepository()
                val now = Clock.System.now()

                val request =
                    StoredAuthorizationRequest(
                        requestUri = "urn:ietf:params:oauth:request_uri:test",
                        clientId = "https://client.example/metadata.json",
                        clientName = "Client",
                        redirectUri = "https://client.example/callback",
                        scope = "atproto",
                        state = "state-1",
                        loginHint = "alice.example.com",
                        codeChallenge = "challenge-1",
                        dpopKeyThumbprint = "thumbprint-1",
                        clientAuthKeyId = "kid-1",
                        clientAuthKeyThumbprint = "auth-thumbprint-1",
                        expiresAt = now + 5.minutes,
                        clientLogoUri = "https://client.example/logo.png",
                    )
                val code =
                    StoredAuthorizationCode(
                        code = "code-1",
                        clientId = request.clientId,
                        redirectUri = request.redirectUri,
                        subjectDid = "did:plc:alice123",
                        subjectHandle = "alice.example.com",
                        scope = "atproto",
                        codeChallenge = request.codeChallenge,
                        dpopKeyThumbprint = request.dpopKeyThumbprint,
                        clientAuthKeyId = request.clientAuthKeyId,
                        clientAuthKeyThumbprint = request.clientAuthKeyThumbprint,
                        expiresAt = now + 1.minutes,
                        grantedAt = now,
                        clientLogoUri = "https://client.example/logo.png",
                    )
                val refresh =
                    StoredRefreshToken(
                        token = "ref-1",
                        clientId = request.clientId,
                        subjectDid = "did:plc:alice123",
                        scope = "atproto",
                        dpopKeyThumbprint = request.dpopKeyThumbprint,
                        clientAuthKeyId = request.clientAuthKeyId,
                        clientAuthKeyThumbprint = request.clientAuthKeyThumbprint,
                        expiresAt = now + 5.minutes,
                        grantedAt = now,
                        clientLogoUri = "https://client.example/logo.png",
                    )

                kotlinx.coroutines.runBlocking {
                    repository.saveAuthorizationRequest(request)
                    repository.saveAuthorizationCode(code)
                    repository.saveRefreshToken(refresh)

                    val storedRequest = repository.findAuthorizationRequest(request.requestUri)
                    assertNotNull(storedRequest)
                    assertEquals(request.requestUri, storedRequest.requestUri)
                    assertEquals(request.clientId, storedRequest.clientId)
                    assertEquals(request.clientName, storedRequest.clientName)
                    assertEquals(request.clientLogoUri, storedRequest.clientLogoUri)

                    val storedCode = repository.takeAuthorizationCode(code.code)
                    assertNotNull(storedCode)
                    assertEquals(code.code, storedCode.code)
                    assertEquals(code.subjectDid, storedCode.subjectDid)
                    assertEquals(code.clientLogoUri, storedCode.clientLogoUri)
                    assertNull(repository.takeAuthorizationCode(code.code))

                    val storedRefresh = repository.findRefreshToken(refresh.token)
                    assertNotNull(storedRefresh)
                    assertEquals(refresh.subjectDid, storedRefresh.subjectDid)
                    assertEquals(refresh.clientLogoUri, storedRefresh.clientLogoUri)

                    repository.revokeRefreshToken(refresh.token, now)

                    assertEquals(
                        now.toEpochMilliseconds(),
                        repository.findRefreshToken(refresh.token)?.revokedAt?.toEpochMilliseconds(),
                    )

                    repository.deleteAuthorizationRequest(request.requestUri)
                    repository.deleteRefreshToken(refresh.token)

                    assertNull(repository.findAuthorizationRequest(request.requestUri))
                    assertNull(repository.findRefreshToken(refresh.token))
                }
            }
        }

    @Test
    fun `expired requests codes and refresh tokens are purged and live ones stay`() =
        runTest {
            withH2Database(
                OAuthAuthorizationRequestsTable,
                OAuthAuthorizationCodesTable,
                OAuthRefreshTokensTable,
            ) {
                val repository = PostgreSQLOAuthRuntimeStateRepository()
                val now = Clock.System.now()

                fun request(
                    uri: String,
                    expiresAt: kotlin.time.Instant,
                ) = StoredAuthorizationRequest(
                    requestUri = uri,
                    clientId = "https://client.example/metadata.json",
                    clientName = "Client",
                    redirectUri = "https://client.example/callback",
                    scope = "atproto",
                    state = null,
                    loginHint = null,
                    codeChallenge = "challenge-$uri",
                    dpopKeyThumbprint = "thumbprint",
                    clientAuthKeyId = null,
                    clientAuthKeyThumbprint = null,
                    expiresAt = expiresAt,
                )

                fun code(
                    value: String,
                    expiresAt: kotlin.time.Instant,
                ) = StoredAuthorizationCode(
                    code = value,
                    clientId = "https://client.example/metadata.json",
                    redirectUri = "https://client.example/callback",
                    subjectDid = "did:plc:alice123",
                    subjectHandle = "alice.example.com",
                    scope = "atproto",
                    codeChallenge = "challenge",
                    dpopKeyThumbprint = "thumbprint",
                    clientAuthKeyId = null,
                    clientAuthKeyThumbprint = null,
                    expiresAt = expiresAt,
                    grantedAt = now,
                )

                fun refresh(
                    token: String,
                    expiresAt: kotlin.time.Instant,
                ) = StoredRefreshToken(
                    token = token,
                    clientId = "https://client.example/metadata.json",
                    subjectDid = "did:plc:alice123",
                    scope = "atproto",
                    dpopKeyThumbprint = "thumbprint",
                    clientAuthKeyId = null,
                    clientAuthKeyThumbprint = null,
                    expiresAt = expiresAt,
                    grantedAt = now,
                )

                kotlinx.coroutines.runBlocking {
                    repository.saveAuthorizationRequest(request("urn:expired", now - 1.minutes))
                    repository.saveAuthorizationRequest(request("urn:live", now + 5.minutes))
                    repository.saveAuthorizationCode(code("code-expired", now - 1.minutes))
                    repository.saveAuthorizationCode(code("code-live", now + 1.minutes))
                    repository.saveRefreshToken(refresh("refresh-expired", now - 1.minutes))
                    repository.saveRefreshToken(refresh("refresh-live", now + 5.minutes))

                    assertEquals(3, repository.purgeExpired(now))

                    assertNull(repository.findAuthorizationRequest("urn:expired"))
                    assertNotNull(repository.findAuthorizationRequest("urn:live"))
                    assertNull(repository.takeAuthorizationCode("code-expired"))
                    assertNotNull(repository.takeAuthorizationCode("code-live"))
                    assertNull(repository.findRefreshToken("refresh-expired"))
                    assertNotNull(repository.findRefreshToken("refresh-live"))
                }
            }
        }

    @Test
    fun `lists active grants grouped by client and revokes a single client without touching others`() =
        runTest {
            withH2Database(
                OAuthAuthorizationRequestsTable,
                OAuthAuthorizationCodesTable,
                OAuthRefreshTokensTable,
            ) {
                val repository = PostgreSQLOAuthRuntimeStateRepository()
                val now = Clock.System.now()
                val did = "did:plc:alice123"
                val appA = "https://app-a.example/client.json"
                val appB = "https://app-b.example/client.json"

                fun token(
                    id: String,
                    clientId: String,
                    clientName: String?,
                    scope: String,
                    grantedAt: kotlin.time.Instant,
                    expiresAt: kotlin.time.Instant,
                    revokedAt: kotlin.time.Instant? = null,
                    clientLogoUri: String? = null,
                ) = StoredRefreshToken(
                    token = id,
                    clientId = clientId,
                    subjectDid = did,
                    scope = scope,
                    dpopKeyThumbprint = "tp-$id",
                    clientAuthKeyId = null,
                    clientAuthKeyThumbprint = null,
                    expiresAt = expiresAt,
                    grantedAt = grantedAt,
                    revokedAt = revokedAt,
                    clientName = clientName,
                    clientLogoUri = clientLogoUri,
                )

                kotlinx.coroutines.runBlocking {
                    repository.saveRefreshToken(token("a1", appA, null, "atproto", now - 20.minutes, now + 10.minutes))
                    repository.saveRefreshToken(
                        token(
                            "a2",
                            appA,
                            "App Alpha",
                            "atproto repo:app.bsky.feed.post?action=create",
                            now - 10.minutes,
                            now + 30.minutes,
                            clientLogoUri = "https://app-a.example/logo.png",
                        ),
                    )
                    repository.saveRefreshToken(
                        token("a-revoked", appA, "Old Alpha", "atproto", now - 30.minutes, now + 30.minutes, revokedAt = now - 5.minutes),
                    )
                    repository.saveRefreshToken(token("a-expired", appA, "Expired", "atproto", now - 30.minutes, now - 1.minutes))
                    // Legacy row with null clientName falls back to clientId.
                    repository.saveRefreshToken(token("b1", appB, null, "atproto", now - 5.minutes, now + 20.minutes))
                    repository.saveAuthorizationCode(
                        StoredAuthorizationCode(
                            code = "code-a",
                            clientId = appA,
                            redirectUri = "https://app-a.example/cb",
                            subjectDid = did,
                            subjectHandle = "alice.logdate.app",
                            scope = "atproto",
                            codeChallenge = "chal",
                            dpopKeyThumbprint = "tp",
                            clientAuthKeyId = null,
                            clientAuthKeyThumbprint = null,
                            expiresAt = now + 5.minutes,
                            grantedAt = now,
                            clientName = "App Alpha",
                        ),
                    )
                    repository.saveAuthorizationCode(
                        StoredAuthorizationCode(
                            code = "code-b",
                            clientId = appB,
                            redirectUri = "https://app-b.example/cb",
                            subjectDid = did,
                            subjectHandle = "alice.logdate.app",
                            scope = "atproto",
                            codeChallenge = "chal-b",
                            dpopKeyThumbprint = "tp-b",
                            clientAuthKeyId = null,
                            clientAuthKeyThumbprint = null,
                            expiresAt = now + 5.minutes,
                            grantedAt = now,
                            clientName = "App Beta",
                        ),
                    )

                    val grants = repository.listActiveGrantsForSubject(did, now)
                    assertEquals(2, grants.size)
                    // Most recently granted first (appB at -5m before appA min at -20m).
                    assertEquals(appB, grants[0].clientId)
                    assertEquals(appB, grants[0].clientName)
                    assertNull(grants[0].clientLogoUri)
                    assertEquals(1, grants[0].sessionCount)

                    assertEquals(appA, grants[1].clientId)
                    assertEquals("App Alpha", grants[1].clientName)
                    assertEquals("https://app-a.example/logo.png", grants[1].clientLogoUri)
                    assertEquals("atproto repo:app.bsky.feed.post?action=create", grants[1].scope)
                    assertEquals(2, grants[1].sessionCount)

                    // Revokes unrevoked tokens for appA (a1, a2, and expired-but-unrevoked a-expired).
                    assertEquals(3, repository.revokeClientForSubject(did, appA, now))
                    assertNull(repository.takeAuthorizationCode("code-a"))
                    assertNotNull(repository.takeAuthorizationCode("code-b"))
                    assertNotNull(repository.findRefreshToken("a1")?.revokedAt)
                    assertNotNull(repository.findRefreshToken("a2")?.revokedAt)
                    assertNull(repository.findRefreshToken("b1")?.revokedAt)

                    val remaining = repository.listActiveGrantsForSubject(did, now)
                    assertEquals(listOf(appB), remaining.map { it.clientId })
                }
            }
        }
}
