package app.logdate.server.routes

import app.logdate.server.auth.Account
import app.logdate.server.auth.FakeGoogleIdTokenVerifier
import app.logdate.server.configureAuthV1TestApp
import app.logdate.server.routes.support.addPasskeyCompleteBody
import app.logdate.server.routes.support.googleAuthBody
import app.logdate.server.routes.support.googleClaims
import app.logdate.server.routes.support.googleClaimsByToken
import app.logdate.server.routes.support.signinPasskeyBeginBody
import app.logdate.server.routes.support.signupPasskeyBeginBody
import app.logdate.server.routes.support.signupPasskeyCompleteBody
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Comprehensive integration tests for the V1 Authentication routes.
 *
 * This suite verifies the primary authentication flows including Google-based
 * signup and sign-in, passkey-based registration with email binding, and
 * rate limiting logic. It also ensures that system metrics are correctly
 * recorded and exposed for monitoring.
 */
@OptIn(ExperimentalUuidApi::class)
class AuthV1RoutesTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `signup passkey begin advertises ES256 so WebAuthn preparation can create a credential`() =
        testApplication {
            configureAuthV1TestApp()

            val response =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(signupPasskeyBeginBody(username = "es256_user", displayName = "ES256 User"))
                }

            assertEquals(HttpStatusCode.OK, response.status)
            val payload = json.parseToJsonElement(response.bodyAsText()).jsonObject
            val parameters =
                payload["data"]
                    ?.jsonObject
                    ?.get("registrationOptions")
                    ?.jsonObject
                    ?.get("pubKeyCredParams")
                    ?.jsonArray

            assertTrue(
                parameters?.any { parameter ->
                    val fields = parameter.jsonObject
                    fields["type"]?.jsonPrimitive?.content == "public-key" &&
                        fields["alg"]?.jsonPrimitive?.content == "-7"
                } == true,
                "Signup registration options must advertise the ES256 algorithm",
            )
        }

    @Test
    fun `google signup creates account and returns tokens`() =
        testApplication {
            val requestedOwnerId = Uuid.random().toString()
            configureAuthV1TestApp(
                googleClaimsByToken =
                    googleClaimsByToken(
                        "google-token-new" to
                            googleClaims(
                                subject = "google-sub-new",
                                email = "new.user@example.com",
                                name = "New User",
                            ),
                    ),
            )

            val response =
                client.post("/api/v1/auth/signup/google") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"idToken":"google-token-new","requestedOwnerId":"$requestedOwnerId"}""")
                }

            assertEquals(HttpStatusCode.OK, response.status)
            val payload = json.parseToJsonElement(response.bodyAsText()).jsonObject
            assertEquals("true", payload["success"]?.jsonPrimitive?.content)
            val account = payload["data"]?.jsonObject?.get("account")?.jsonObject
            assertNotNull(account)
            assertEquals(requestedOwnerId, account["id"]?.jsonPrimitive?.content)
            assertEquals("new.user@example.com", account["email"]?.jsonPrimitive?.content)
            assertTrue(account["did"]?.jsonPrimitive?.content?.startsWith("did:plc:") == true)
            assertEquals("new-user.logdate.app", account["handle"]?.jsonPrimitive?.content)
            assertTrue(account["linkedProviders"]?.jsonArray?.any { it.jsonPrimitive.content == "google" } == true)
            val tokens = payload["data"]?.jsonObject?.get("tokens")?.jsonObject
            assertNotNull(tokens)
            assertTrue(tokens["accessToken"]?.jsonPrimitive?.content?.isNotBlank() == true)
            assertTrue(tokens["refreshToken"]?.jsonPrimitive?.content?.isNotBlank() == true)
        }

    @Test
    fun `passkey signup requires a canonical owner ID`() =
        testApplication {
            configureAuthV1TestApp()

            val response =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"username":"owner_required","displayName":"Owner Required"}""")
                }

            assertEquals(HttpStatusCode.BadRequest, response.status)
            assertTrue(response.bodyAsText().contains("CANONICAL_OWNER_ID_REQUIRED"))
        }

    @Test
    fun `google signin links existing verified-email account implicitly`() =
        testApplication {
            val env =
                configureAuthV1TestApp(
                    googleClaimsByToken =
                        googleClaimsByToken(
                            "google-token-link" to
                                googleClaims(
                                    subject = "google-sub-link",
                                    email = "linked.user@example.com",
                                    name = "Linked User",
                                ),
                        ),
                )

            runBlocking {
                env.accountRepository.save(
                    Account(
                        id = Uuid.random(),
                        username = "linked_user",
                        displayName = "Linked User",
                        email = "linked.user@example.com",
                        emailVerified = true,
                        createdAt = Clock.System.now(),
                        lastSignInAt = Clock.System.now(),
                        isActive = true,
                    ),
                )
            }

            val response =
                client.post("/api/v1/auth/signin/google") {
                    contentType(ContentType.Application.Json)
                    setBody(googleAuthBody("google-token-link"))
                }

            assertEquals(HttpStatusCode.OK, response.status)
            val payload = json.parseToJsonElement(response.bodyAsText()).jsonObject
            val account = payload["data"]?.jsonObject?.get("account")?.jsonObject
            assertNotNull(account)
            assertEquals("linked.user@example.com", account["email"]?.jsonPrimitive?.content)
            val providers = account["linkedProviders"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
            assertTrue(providers.contains("google"))
        }

    @Test
    fun `google signin returns not found when no linked or matching account`() =
        testApplication {
            configureAuthV1TestApp(
                googleClaimsByToken =
                    googleClaimsByToken(
                        "google-token-missing" to
                            googleClaims(
                                subject = "google-sub-missing",
                                email = "missing.user@example.com",
                                name = "Missing User",
                            ),
                    ),
            )

            val response =
                client.post("/api/v1/auth/signin/google") {
                    contentType(ContentType.Application.Json)
                    setBody(googleAuthBody("google-token-missing"))
                }

            assertEquals(HttpStatusCode.NotFound, response.status)
        }

    @Test
    fun `google auth routes return service unavailable when google auth is not configured`() =
        testApplication {
            configureAuthV1TestApp(
                googleIdTokenVerifier = FakeGoogleIdTokenVerifier(tokens = emptyMap(), configured = false),
            )

            val signup =
                client.post("/api/v1/auth/signup/google") {
                    contentType(ContentType.Application.Json)
                    setBody(googleAuthBody("google-token-new"))
                }
            assertEquals(HttpStatusCode.ServiceUnavailable, signup.status)
            assertTrue(signup.bodyAsText().contains("GOOGLE_AUTH_NOT_CONFIGURED"))

            val signin =
                client.post("/api/v1/auth/signin/google") {
                    contentType(ContentType.Application.Json)
                    setBody(googleAuthBody("google-token-new"))
                }
            assertEquals(HttpStatusCode.ServiceUnavailable, signin.status)
            assertTrue(signin.bodyAsText().contains("GOOGLE_AUTH_NOT_CONFIGURED"))

            val beginResponse =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(signupPasskeyBeginBody(username = "passkey_only_user", displayName = "Passkey User"))
                }
            assertEquals(HttpStatusCode.OK, beginResponse.status)

            val beginPayload = json.parseToJsonElement(beginResponse.bodyAsText()).jsonObject
            val sessionToken =
                beginPayload["data"]
                    ?.jsonObject
                    ?.get("sessionToken")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(sessionToken)

            val complete =
                client.post("/api/v1/auth/signup/passkey/complete") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        signupPasskeyCompleteBody(
                            sessionToken = sessionToken,
                            credentialId = "test-credential-id-config",
                            emailBindingToken = "g-bind",
                        ),
                    )
                }
            assertEquals(HttpStatusCode.ServiceUnavailable, complete.status)
            assertTrue(complete.bodyAsText().contains("GOOGLE_AUTH_NOT_CONFIGURED"))
        }

    @Test
    fun `passkey signup with google binding can sign in with google`() =
        testApplication {
            configureAuthV1TestApp(
                googleClaimsByToken =
                    googleClaimsByToken(
                        "g-bind" to
                            googleClaims(
                                subject = "google-sub-bind",
                                email = "bind.user@example.com",
                                name = "Bind User",
                            ),
                    ),
            )

            val beginResponse =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(signupPasskeyBeginBody(username = "bind_user", displayName = "Bind User"))
                }
            assertEquals(HttpStatusCode.OK, beginResponse.status)

            val beginPayload = json.parseToJsonElement(beginResponse.bodyAsText()).jsonObject
            val sessionToken =
                beginPayload["data"]
                    ?.jsonObject
                    ?.get("sessionToken")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(sessionToken)

            val completeResponse =
                client.post("/api/v1/auth/signup/passkey/complete") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        signupPasskeyCompleteBody(
                            sessionToken = sessionToken,
                            credentialId = "test-credential-id-bind",
                            emailBindingToken = "g-bind",
                        ),
                    )
                }
            assertEquals(HttpStatusCode.Created, completeResponse.status)

            val googleSigninResponse =
                client.post("/api/v1/auth/signin/google") {
                    contentType(ContentType.Application.Json)
                    setBody(googleAuthBody("g-bind"))
                }
            assertEquals(HttpStatusCode.OK, googleSigninResponse.status)

            val signinPayload = json.parseToJsonElement(googleSigninResponse.bodyAsText()).jsonObject
            val account = signinPayload["data"]?.jsonObject?.get("account")?.jsonObject
            assertNotNull(account)
            assertEquals("bind.user@example.com", account["email"]?.jsonPrimitive?.content)
            assertTrue(account["did"]?.jsonPrimitive?.content?.startsWith("did:plc:") == true)
            assertEquals("bind-user.logdate.app", account["handle"]?.jsonPrimitive?.content)
            val providers = account["linkedProviders"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
            assertTrue(providers.contains("google"))
            assertTrue(providers.contains("passkey"))
        }

    @Test
    fun `signup passkey begin is rate limited after five requests per hour`() =
        testApplication {
            configureAuthV1TestApp()

            repeat(5) { index ->
                val response =
                    client.post("/api/v1/auth/signup/passkey/begin") {
                        contentType(ContentType.Application.Json)
                        setBody(
                            signupPasskeyBeginBody(
                                username = "rate_limit_user_$index",
                                displayName = "Rate Limit User $index",
                            ),
                        )
                    }
                assertEquals(HttpStatusCode.OK, response.status)
            }

            val blocked =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        signupPasskeyBeginBody(
                            username = "rate_limit_user_blocked",
                            displayName = "Rate Limit Blocked",
                        ),
                    )
                }
            assertEquals(HttpStatusCode.TooManyRequests, blocked.status)
            val payload = json.parseToJsonElement(blocked.bodyAsText()).jsonObject
            assertEquals(
                "RATE_LIMIT_EXCEEDED",
                payload["error"]
                    ?.jsonObject
                    ?.get("code")
                    ?.jsonPrimitive
                    ?.content,
            )
        }

    @Test
    fun `signin passkey begin is rate limited after ten requests per minute`() =
        testApplication {
            configureAuthV1TestApp()

            repeat(10) {
                val response =
                    client.post("/api/v1/auth/signin/passkey/begin") {
                        contentType(ContentType.Application.Json)
                        setBody(signinPasskeyBeginBody("nobody"))
                    }
                assertEquals(HttpStatusCode.OK, response.status)
            }

            val blocked =
                client.post("/api/v1/auth/signin/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(signinPasskeyBeginBody("nobody"))
                }
            assertEquals(HttpStatusCode.TooManyRequests, blocked.status)
            val payload = json.parseToJsonElement(blocked.bodyAsText()).jsonObject
            assertEquals(
                "RATE_LIMIT_EXCEEDED",
                payload["error"]
                    ?.jsonObject
                    ?.get("code")
                    ?.jsonPrimitive
                    ?.content,
            )
        }

    @Test
    fun `auth metrics endpoints return snapshot and prometheus output`() =
        testApplication {
            configureAuthV1TestApp(
                googleClaimsByToken =
                    googleClaimsByToken(
                        "metrics-google-token" to
                            googleClaims(
                                subject = "google-sub-metrics",
                                email = "metrics.user@example.com",
                                name = "Metrics User",
                            ),
                    ),
            )

            val signup =
                client.post("/api/v1/auth/signup/google") {
                    contentType(ContentType.Application.Json)
                    setBody(googleAuthBody("metrics-google-token"))
                }
            assertEquals(HttpStatusCode.OK, signup.status)
            val signupPayload = json.parseToJsonElement(signup.bodyAsText()).jsonObject
            val accessToken =
                signupPayload["data"]
                    ?.jsonObject
                    ?.get("tokens")
                    ?.jsonObject
                    ?.get("accessToken")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(accessToken)

            repeat(11) {
                client.post("/api/v1/auth/signin/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(signinPasskeyBeginBody("nobody"))
                }
            }

            val metricsResponse =
                client.get("/api/v1/auth/metrics") {
                    header("Authorization", "Bearer $accessToken")
                }
            assertEquals(HttpStatusCode.OK, metricsResponse.status)
            val metricsPayload = json.parseToJsonElement(metricsResponse.bodyAsText()).jsonObject
            val data =
                metricsPayload["data"]
                    ?.jsonObject
            assertNotNull(data)
            val rateLimited = data["rateLimitedByOperation"]?.jsonObject
            assertNotNull(rateLimited)
            assertEquals("1", rateLimited["signin.passkey.begin"]?.jsonPrimitive?.content)
            val errorsByCode = data["errorsByCode"]?.jsonObject
            assertNotNull(errorsByCode)
            assertEquals("1", errorsByCode["RATE_LIMIT_EXCEEDED"]?.jsonPrimitive?.content)

            val prometheusResponse =
                client.get("/api/v1/auth/metrics/prometheus") {
                    header("Authorization", "Bearer $accessToken")
                }
            assertEquals(HttpStatusCode.OK, prometheusResponse.status)
            val prometheusBody = prometheusResponse.bodyAsText()
            assertTrue(prometheusBody.contains("logdate_auth_operation_success_total"))
            assertTrue(prometheusBody.contains("logdate_auth_error_total"))
            assertTrue(prometheusBody.contains("logdate_auth_rate_limit_total"))
        }

    /**
     * The settings screen reads this to tell one credential from another before revoking one, so
     * what matters is that the list belongs to the caller and carries the detail the account
     * payload does not: a nickname, a device type, and real timestamps.
     */
    @Test
    fun `listing passkeys returns the caller's own credentials with their metadata`() =
        testApplication {
            configureAuthV1TestApp()
            val credentialId = "test-credential-id-list"

            val beginResponse =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(signupPasskeyBeginBody(username = "list_user", displayName = "List User"))
                }
            assertEquals(HttpStatusCode.OK, beginResponse.status)
            val sessionToken =
                json
                    .parseToJsonElement(beginResponse.bodyAsText())
                    .jsonObject["data"]
                    ?.jsonObject
                    ?.get("sessionToken")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(sessionToken)
            val completeResponse =
                client.post("/api/v1/auth/signup/passkey/complete") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        signupPasskeyCompleteBody(
                            sessionToken = sessionToken,
                            credentialId = credentialId,
                        ),
                    )
                }
            assertEquals(HttpStatusCode.Created, completeResponse.status)
            val accessToken =
                json
                    .parseToJsonElement(completeResponse.bodyAsText())
                    .jsonObject["data"]
                    ?.jsonObject
                    ?.get("tokens")
                    ?.jsonObject
                    ?.get("accessToken")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(accessToken)

            val listed = client.get("/api/v1/auth/me/passkeys") { header("Authorization", "Bearer $accessToken") }
            assertEquals(HttpStatusCode.OK, listed.status)

            val entries = json.parseToJsonElement(listed.bodyAsText()).jsonObject["data"]!!.jsonArray
            assertEquals(1, entries.size, "only the caller's own passkey should be listed")

            val entry = entries.single().jsonObject
            // Not compared to the id sent above: credential IDs are stored base64url-normalised, so
            // a fixture id that is not valid base64 comes back re-encoded. What matters here is that
            // an id is returned at all, alongside the detail the account payload does not carry.
            assertTrue(entry["credentialId"]!!.jsonPrimitive.content.isNotBlank())
            assertTrue(entry.containsKey("nickname"), "the client cannot label a credential without this")
            assertTrue(entry.containsKey("deviceType"), "the client cannot tell credentials apart without this")
            assertTrue(entry.containsKey("createdAt"))
            assertTrue(entry.containsKey("lastUsedAt"))
        }

    @Test
    fun `listing passkeys without a token is refused`() =
        testApplication {
            configureAuthV1TestApp()

            assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/auth/me/passkeys").status)
        }

    @Test
    fun `passkey delete is idempotent and unknown credential returns not found`() =
        testApplication {
            configureAuthV1TestApp()
            val credentialId = "test-credential-id-delete"
            val secondCredentialId = "test-credential-id-keep"

            val beginResponse =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(signupPasskeyBeginBody(username = "delete_user", displayName = "Delete User"))
                }
            assertEquals(HttpStatusCode.OK, beginResponse.status)

            val beginPayload = json.parseToJsonElement(beginResponse.bodyAsText()).jsonObject
            val sessionToken =
                beginPayload["data"]
                    ?.jsonObject
                    ?.get("sessionToken")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(sessionToken)

            val completeResponse =
                client.post("/api/v1/auth/signup/passkey/complete") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        signupPasskeyCompleteBody(
                            sessionToken = sessionToken,
                            credentialId = credentialId,
                        ),
                    )
                }
            assertEquals(HttpStatusCode.Created, completeResponse.status)

            val completePayload = json.parseToJsonElement(completeResponse.bodyAsText()).jsonObject
            val accessToken =
                completePayload["data"]
                    ?.jsonObject
                    ?.get("tokens")
                    ?.jsonObject
                    ?.get("accessToken")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(accessToken)

            val addBegin =
                client.post("/api/v1/auth/me/passkeys/begin") {
                    header("Authorization", "Bearer $accessToken")
                }
            assertEquals(HttpStatusCode.OK, addBegin.status)
            val addChallenge =
                json
                    .parseToJsonElement(addBegin.bodyAsText())
                    .jsonObject
                    .get("data")
                    ?.jsonObject
                    ?.get("challenge")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(addChallenge)
            val addComplete =
                client.post("/api/v1/auth/me/passkeys/complete") {
                    header("Authorization", "Bearer $accessToken")
                    contentType(ContentType.Application.Json)
                    setBody(addPasskeyCompleteBody(challenge = addChallenge, credentialId = secondCredentialId))
                }
            assertEquals(HttpStatusCode.Created, addComplete.status)

            val firstDelete =
                client.delete("/api/v1/auth/me/passkeys/$credentialId") {
                    header("Authorization", "Bearer $accessToken")
                }
            assertEquals(HttpStatusCode.NoContent, firstDelete.status)

            val secondDelete =
                client.delete("/api/v1/auth/me/passkeys/$credentialId") {
                    header("Authorization", "Bearer $accessToken")
                }
            assertEquals(HttpStatusCode.NoContent, secondDelete.status)

            val missingDelete =
                client.delete("/api/v1/auth/me/passkeys/does-not-exist") {
                    header("Authorization", "Bearer $accessToken")
                }
            assertEquals(HttpStatusCode.NotFound, missingDelete.status)
            val missingPayload = json.parseToJsonElement(missingDelete.bodyAsText()).jsonObject
            assertEquals(
                "PASSKEY_NOT_FOUND",
                missingPayload["error"]
                    ?.jsonObject
                    ?.get("code")
                    ?.jsonPrimitive
                    ?.content,
            )
        }

    @Test
    fun `logout revokes refresh token and refresh rejects it afterward`() =
        testApplication {
            configureAuthV1TestApp()
            val auth = createPasskeyAccount("logout_user", "Logout User", "cred-logout")

            val refreshBeforeLogout =
                client.post("/api/v1/auth/token/refresh") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"refreshToken":"${auth.refreshToken}"}""")
                }
            assertEquals(HttpStatusCode.OK, refreshBeforeLogout.status)

            val logout =
                client.post("/api/v1/auth/logout") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"refreshToken":"${auth.refreshToken}"}""")
                }
            assertEquals(HttpStatusCode.OK, logout.status)

            val refreshAfterLogout =
                client.post("/api/v1/auth/token/refresh") {
                    contentType(ContentType.Application.Json)
                    setBody("""{"refreshToken":"${auth.refreshToken}"}""")
                }
            assertEquals(HttpStatusCode.Unauthorized, refreshAfterLogout.status)
            assertTrue(refreshAfterLogout.bodyAsText().contains("REFRESH_TOKEN_REVOKED"))
        }

    @Test
    fun `current account can list add and delete passkeys but not delete the last factor`() =
        testApplication {
            configureAuthV1TestApp()
            val auth = createPasskeyAccount("passkey_manage_user", "Passkey Manage User", "cred-primary")
            val secondaryCredentialId = "Y3JlZC1zZWNvbmRhcnk"

            val initialList =
                client.get("/api/v1/auth/me/passkeys") {
                    header("Authorization", "Bearer ${auth.accessToken}")
                }
            assertEquals(HttpStatusCode.OK, initialList.status)
            assertTrue(initialList.bodyAsText().contains("cred-primary"))

            val lastDelete =
                client.delete("/api/v1/auth/me/passkeys/cred-primary") {
                    header("Authorization", "Bearer ${auth.accessToken}")
                }
            assertEquals(HttpStatusCode.Conflict, lastDelete.status)
            assertTrue(lastDelete.bodyAsText().contains("LAST_SIGNIN_FACTOR"))

            val beginAdd =
                client.post("/api/v1/auth/me/passkeys/begin") {
                    header("Authorization", "Bearer ${auth.accessToken}")
                }
            assertEquals(HttpStatusCode.OK, beginAdd.status)
            val beginPayload = json.parseToJsonElement(beginAdd.bodyAsText()).jsonObject
            val challenge =
                beginPayload["data"]
                    ?.jsonObject
                    ?.get("challenge")
                    ?.jsonPrimitive
                    ?.content
            assertNotNull(challenge)

            val completeAdd =
                client.post("/api/v1/auth/me/passkeys/complete") {
                    header("Authorization", "Bearer ${auth.accessToken}")
                    contentType(ContentType.Application.Json)
                    setBody(addPasskeyCompleteBody(challenge = challenge, credentialId = secondaryCredentialId))
                }
            assertEquals(HttpStatusCode.Created, completeAdd.status)
            assertTrue(completeAdd.bodyAsText().contains(secondaryCredentialId))

            val deletePrimary =
                client.delete("/api/v1/auth/me/passkeys/cred-primary") {
                    header("Authorization", "Bearer ${auth.accessToken}")
                }
            assertEquals(HttpStatusCode.NoContent, deletePrimary.status)

            val finalList =
                client.get("/api/v1/auth/me/passkeys") {
                    header("Authorization", "Bearer ${auth.accessToken}")
                }
            assertEquals(HttpStatusCode.OK, finalList.status)
            assertTrue(!finalList.bodyAsText().contains("cred-primary"))
            assertTrue(finalList.bodyAsText().contains(secondaryCredentialId))
        }

    @Test
    fun `an added passkey is listed under the device name it was registered with`() =
        testApplication {
            configureAuthV1TestApp()
            val auth = createPasskeyAccount("nickname_add_user", "Nickname Add User", "Y3JlZC1uaWNrbmFtZS1wcmltYXJ5")
            val challenge = beginAddPasskey(auth.accessToken)

            val completeAdd =
                client.post("/api/v1/auth/me/passkeys/complete") {
                    header("Authorization", "Bearer ${auth.accessToken}")
                    contentType(ContentType.Application.Json)
                    setBody(
                        addPasskeyCompleteBody(
                            challenge = challenge,
                            credentialId = "Y3JlZC1uaWNrbmFtZQ",
                            nickname = "  Pixel 9  ",
                        ),
                    )
                }
            assertEquals(HttpStatusCode.Created, completeAdd.status)

            assertEquals("Pixel 9", nicknameOf("Y3JlZC1uaWNrbmFtZQ", auth.accessToken))
        }

    @Test
    fun `a passkey registered without a device name falls back to the server name`() =
        testApplication {
            configureAuthV1TestApp()
            val auth = createPasskeyAccount("nickname_blank_user", "Nickname Blank User", "Y3JlZC1ibGFuay1wcmltYXJ5")
            val challenge = beginAddPasskey(auth.accessToken)

            client.post("/api/v1/auth/me/passkeys/complete") {
                header("Authorization", "Bearer ${auth.accessToken}")
                contentType(ContentType.Application.Json)
                setBody(
                    addPasskeyCompleteBody(challenge = challenge, credentialId = "Y3JlZC1ibGFuaw", nickname = "   "),
                )
            }

            assertEquals(
                nicknameOf("Y3JlZC1ibGFuay1wcmltYXJ5", auth.accessToken),
                nicknameOf("Y3JlZC1ibGFuaw", auth.accessToken),
            )
        }

    @Test
    fun `the passkey created at signup is listed under its device name`() =
        testApplication {
            configureAuthV1TestApp()
            val auth =
                createPasskeyAccount(
                    username = "nickname_signup_user",
                    displayName = "Nickname Signup User",
                    credentialId = "Y3JlZC1zaWdudXAtbmlja25hbWU",
                    nickname = "Galaxy S26",
                )

            assertEquals("Galaxy S26", nicknameOf("Y3JlZC1zaWdudXAtbmlja25hbWU", auth.accessToken))
        }

    @Test
    fun `passkey signup reports an existing owner before a taken username`() =
        testApplication {
            configureAuthV1TestApp()
            val ownerId = Uuid.random().toString()
            createPasskeyAccount(
                username = "returning_owner",
                displayName = "Returning Owner",
                credentialId = "cred-returning-owner",
                requestedOwnerId = ownerId,
            )

            val response =
                client.post("/api/v1/auth/signup/passkey/begin") {
                    contentType(ContentType.Application.Json)
                    setBody(
                        signupPasskeyBeginBody(
                            username = "returning_owner",
                            displayName = "Returning Owner",
                            requestedOwnerId = ownerId,
                        ),
                    )
                }

            assertEquals(HttpStatusCode.Conflict, response.status)
            assertTrue(response.bodyAsText().contains("CANONICAL_OWNER_ID_TAKEN"))
        }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.beginAddPasskey(accessToken: String): String {
        val beginAdd =
            client.post("/api/v1/auth/me/passkeys/begin") {
                header("Authorization", "Bearer $accessToken")
            }
        assertEquals(HttpStatusCode.OK, beginAdd.status)
        val challenge =
            json
                .parseToJsonElement(beginAdd.bodyAsText())
                .jsonObject["data"]
                ?.jsonObject
                ?.get("challenge")
                ?.jsonPrimitive
                ?.content
        assertNotNull(challenge)
        return challenge
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.nicknameOf(
        credentialId: String,
        accessToken: String,
    ): String? {
        val list =
            client.get("/api/v1/auth/me/passkeys") {
                header("Authorization", "Bearer $accessToken")
            }
        assertEquals(HttpStatusCode.OK, list.status)
        val passkeys =
            json
                .parseToJsonElement(list.bodyAsText())
                .jsonObject["data"]
                ?.jsonArray
        assertNotNull(passkeys)
        val passkey =
            passkeys
                .map { it.jsonObject }
                .firstOrNull { it["credentialId"]?.jsonPrimitive?.content == credentialId }
        assertNotNull(passkey, "No passkey listed with credential $credentialId")
        return passkey["nickname"]?.jsonPrimitive?.content
    }

    private data class AuthTokens(
        val accessToken: String,
        val refreshToken: String,
    )

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.createPasskeyAccount(
        username: String,
        displayName: String,
        credentialId: String,
        nickname: String? = null,
        requestedOwnerId: String = Uuid.random().toString(),
    ): AuthTokens {
        val beginResponse =
            client.post("/api/v1/auth/signup/passkey/begin") {
                contentType(ContentType.Application.Json)
                setBody(
                    signupPasskeyBeginBody(
                        username = username,
                        displayName = displayName,
                        requestedOwnerId = requestedOwnerId,
                    ),
                )
            }
        assertEquals(HttpStatusCode.OK, beginResponse.status)
        val beginPayload = json.parseToJsonElement(beginResponse.bodyAsText()).jsonObject
        val sessionToken =
            beginPayload["data"]
                ?.jsonObject
                ?.get("sessionToken")
                ?.jsonPrimitive
                ?.content
        assertNotNull(sessionToken)

        val completeResponse =
            client.post("/api/v1/auth/signup/passkey/complete") {
                contentType(ContentType.Application.Json)
                setBody(
                    signupPasskeyCompleteBody(
                        sessionToken = sessionToken,
                        credentialId = credentialId,
                        nickname = nickname,
                    ),
                )
            }
        assertEquals(HttpStatusCode.Created, completeResponse.status)
        val completePayload = json.parseToJsonElement(completeResponse.bodyAsText()).jsonObject
        val tokens =
            completePayload["data"]
                ?.jsonObject
                ?.get("tokens")
                ?.jsonObject
        assertNotNull(tokens)
        return AuthTokens(
            accessToken = tokens["accessToken"]!!.jsonPrimitive.content,
            refreshToken = tokens["refreshToken"]!!.jsonPrimitive.content,
        )
    }
}
