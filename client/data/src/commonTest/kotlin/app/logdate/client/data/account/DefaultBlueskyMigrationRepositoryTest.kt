package app.logdate.client.data.account

import app.logdate.client.datastore.SessionStorage
import app.logdate.client.datastore.UserSession
import app.logdate.client.networking.BlueskyMigrationApiClientContract
import app.logdate.client.networking.BlueskyMigrationApiException
import app.logdate.client.networking.BlueskyMigrationCompleteDataDto
import app.logdate.client.networking.BlueskyMigrationCompleteRequestDto
import app.logdate.client.networking.BlueskyMigrationInspectDataDto
import app.logdate.client.networking.BlueskyMigrationInspectRequestDto
import app.logdate.client.networking.BlueskyMigrationModeDto
import app.logdate.client.networking.BlueskyMigrationPhaseDto
import app.logdate.client.networking.BlueskyMigrationServiceDto
import app.logdate.client.networking.BlueskyMigrationStageDataDto
import app.logdate.client.networking.BlueskyMigrationStageRequestDto
import app.logdate.client.networking.BlueskyMigrationStatusDataDto
import app.logdate.client.networking.PlannedDidCredentialsDto
import app.logdate.client.permissions.PasskeyErrorCodes
import app.logdate.client.permissions.PasskeyException
import app.logdate.client.permissions.PasskeyManager
import app.logdate.client.repository.account.BlueskyMigrationAvailability
import app.logdate.client.repository.account.BlueskyMigrationException
import app.logdate.client.repository.account.BlueskyMigrationFailure
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.client.repository.account.BlueskyMigrationPhase
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyCapabilities
import app.logdate.shared.model.PasskeyRegistrationOptions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DefaultBlueskyMigrationRepositoryTest {
    @Test
    fun `checkAvailability returns Unavailable on 501 or 403 MIGRATION_UNAVAILABLE`() =
        runTest {
            val api501 =
                FakeBlueskyMigrationApiClient(
                    statusResult = Result.failure(BlueskyMigrationApiException(501, "MIGRATION_UNAVAILABLE", "Off")),
                )
            assertEquals(
                BlueskyMigrationAvailability.Unavailable,
                repo(api501).checkAvailability().getOrThrow(),
            )

            val api403 =
                FakeBlueskyMigrationApiClient(
                    statusResult = Result.failure(BlueskyMigrationApiException(403, "MIGRATION_UNAVAILABLE", "No beta")),
                )
            assertEquals(
                BlueskyMigrationAvailability.Unavailable,
                repo(api403).checkAvailability().getOrThrow(),
            )
        }

    @Test
    fun `checkAvailability returns Available with null session on 404`() =
        runTest {
            val api =
                FakeBlueskyMigrationApiClient(
                    statusResult = Result.failure(BlueskyMigrationApiException(404, "MIGRATION_NOT_FOUND", "None")),
                )
            val availability = repo(api).checkAvailability().getOrThrow()
            val available = assertIs<BlueskyMigrationAvailability.Available>(availability)
            assertNull(available.activeMigration)
        }

    @Test
    fun `checkAvailability returns Available with active session on 200`() =
        runTest {
            val api = FakeBlueskyMigrationApiClient()
            val availability = repo(api).checkAvailability().getOrThrow()
            val available = assertIs<BlueskyMigrationAvailability.Available>(availability)
            assertEquals("mig-1", available.activeMigration?.migrationId)
            assertEquals(BlueskyMigrationPhase.INSPECTED, available.activeMigration?.phase)
        }

    @Test
    fun `returns SIGNED_OUT without calling api when no session exists`() =
        runTest {
            val api = FakeBlueskyMigrationApiClient()
            val result = repo(api, session = null).checkAvailability()

            assertEquals(BlueskyMigrationFailure.SIGNED_OUT, result.failure())
            assertNull(api.lastToken)
        }

    @Test
    fun `inspect trims handle optional fields and defaults identifier to handle`() =
        runTest {
            val api = FakeBlueskyMigrationApiClient()
            val result =
                repo(api).inspect(
                    handle = "  alice.bsky.social  ",
                    sourcePdsUrl = "   ",
                    identifier = "  ",
                    password = "pw",
                )

            assertTrue(result.isSuccess)
            assertEquals("alice.bsky.social", api.lastInspect?.handle)
            assertNull(api.lastInspect?.sourcePdsUrl)
            assertEquals("alice.bsky.social", api.lastInspect?.identifier)
            assertEquals("pw", api.lastInspect?.password)

            repo(api).inspect(
                handle = "alice.bsky.social",
                sourcePdsUrl = "https://pds.example.com",
                identifier = "alice@example.com",
                password = "pw",
            )
            assertEquals("alice@example.com", api.lastInspect?.identifier)
            assertEquals("https://pds.example.com", api.lastInspect?.sourcePdsUrl)
        }

    @Test
    fun `stage maps quota exceeded to QUOTA_EXCEEDED`() =
        runTest {
            val api =
                FakeBlueskyMigrationApiClient(
                    stageResult = Result.failure(BlueskyMigrationApiException(413, "MIGRATION_QUOTA_EXCEEDED", "Too large")),
                )
            val result = repo(api).stage("mig-1", BlueskyMigrationMode.FULL_REPO)

            assertEquals(BlueskyMigrationFailure.QUOTA_EXCEEDED, result.failure())
        }

    @Test
    fun `inspect maps 401 source auth failure`() =
        runTest {
            val api =
                FakeBlueskyMigrationApiClient(
                    inspectResult = Result.failure(BlueskyMigrationApiException(401, "MIGRATION_SOURCE_AUTH_FAILED", "Bad pw")),
                )
            val result = repo(api).inspect("alice.bsky.social", null, "alice.bsky.social", "bad")

            assertEquals(BlueskyMigrationFailure.SOURCE_AUTH_FAILED, result.failure())
        }

    @Test
    fun `complete authenticates passkey and submits token and challenge`() =
        runTest {
            val api = FakeBlueskyMigrationApiClient()
            val passkey =
                PasskeyAuthenticationOptions(
                    challenge = "chal-99",
                    rpId = "cloud.logdate.app",
                    allowCredentials = listOf("cred-1"),
                )
            val result = repo(api).complete("mig-1", " 1234-ABCD ", passkey)

            assertTrue(result.isSuccess)
            assertEquals("1234-ABCD", api.lastComplete?.plcToken)
            assertEquals("chal-99", api.lastComplete?.challenge)
            assertEquals("cred-1", api.lastComplete?.credential?.id)
            assertTrue(result.getOrThrow().logdatePdsActivated)
        }

    @Test
    fun `complete maps passkey cancellation and confirmation failure`() =
        runTest {
            val cancelled =
                repo(
                    FakeBlueskyMigrationApiClient(),
                    passkeyResult = Result.failure(PasskeyException("Cancelled", PasskeyErrorCodes.USER_CANCELLED)),
                ).complete("mig-1", "code", PasskeyAuthenticationOptions("c", "rp"))
            assertEquals(BlueskyMigrationFailure.PASSKEY_CANCELLED, cancelled.failure())

            val apiForbidden =
                FakeBlueskyMigrationApiClient(
                    completeResult = Result.failure(BlueskyMigrationApiException(403, "MIGRATION_CONFIRMATION_FAILED", "Bad code")),
                )
            val rejected = repo(apiForbidden).complete("mig-1", "bad-code", PasskeyAuthenticationOptions("c", "rp"))
            assertEquals(BlueskyMigrationFailure.CONFIRMATION_FAILED, rejected.failure())
        }

    private fun repo(
        api: FakeBlueskyMigrationApiClient,
        session: UserSession? = TEST_MIGRATION_SESSION,
        passkeyResult: Result<String> = Result.success(VALID_ASSERTION_JSON),
    ) = DefaultBlueskyMigrationRepository(
        apiClient = api,
        sessionStorage = FakeMigrationSessionStorage(session),
        passkeyManager = FakeMigrationPasskeyManager(passkeyResult),
    )

    private fun <T> Result<T>.failure(): BlueskyMigrationFailure? = (exceptionOrNull() as? BlueskyMigrationException)?.failure

    private companion object {
        val TEST_MIGRATION_SESSION =
            UserSession(
                accessToken = "tok-abc",
                refreshToken = "ref-abc",
                accountId = "acct-1",
            )
        const val VALID_ASSERTION_JSON =
            """{"id":"cred-1","rawId":"cred-1","type":"public-key","response":{"clientDataJSON":"c","authenticatorData":"a","signature":"s"}}"""
    }
}

private class FakeBlueskyMigrationApiClient(
    private val statusResult: Result<BlueskyMigrationStatusDataDto> =
        Result.success(
            BlueskyMigrationStatusDataDto(
                migrationId = "mig-1",
                did = "did:plc:alice123",
                handle = "alice.bsky.social",
                sourcePdsUrl = "https://bsky.social",
                mode = BlueskyMigrationModeDto.IDENTITY_ONLY,
                phase = BlueskyMigrationPhaseDto.INSPECTED,
                updatedAt = "2026-12-29T12:00:00Z",
            ),
        ),
    private val inspectResult: Result<BlueskyMigrationInspectDataDto> =
        Result.success(
            BlueskyMigrationInspectDataDto(
                migrationId = "mig-1",
                did = "did:plc:alice123",
                handle = "alice.bsky.social",
                sourcePdsUrl = "https://bsky.social",
                maxRepoBytes = 50_000_000L,
                estimatedRepoBytes = 1_000_000L,
                blobCount = 3,
            ),
        ),
    private val stageResult: Result<BlueskyMigrationStageDataDto> =
        Result.success(
            BlueskyMigrationStageDataDto(
                migrationId = "mig-1",
                did = "did:plc:alice123",
                handle = "alice.bsky.social",
                mode = BlueskyMigrationModeDto.IDENTITY_ONLY,
                phase = BlueskyMigrationPhaseDto.AWAITING_CONFIRMATION,
                reservedSigningKey = "did:key:zReserved",
                plannedCredentials =
                    PlannedDidCredentialsDto(
                        rotationKeys = listOf("did:key:zRecovery", "did:key:zServer"),
                        alsoKnownAs = listOf("at://alice.bsky.social"),
                        verificationMethods = mapOf("atproto" to "did:key:zReserved"),
                        services =
                            mapOf(
                                "atproto_pds" to
                                    BlueskyMigrationServiceDto(
                                        type = "AtprotoPersonalDataServer",
                                        endpoint = "https://cloud.logdate.app",
                                    ),
                            ),
                    ),
                passkey = PasskeyAuthenticationOptions(challenge = "chal-1", rpId = "cloud.logdate.app"),
            ),
        ),
    private val completeResult: Result<BlueskyMigrationCompleteDataDto> =
        Result.success(
            BlueskyMigrationCompleteDataDto(
                migrationId = "mig-1",
                did = "did:plc:alice123",
                handle = "alice.bsky.social",
                mode = BlueskyMigrationModeDto.IDENTITY_ONLY,
                phase = BlueskyMigrationPhaseDto.COMPLETE,
                logdatePdsActivated = true,
                sourceDeactivated = true,
                rotationKeys = listOf("did:key:zRecovery"),
            ),
        ),
) : BlueskyMigrationApiClientContract {
    var lastToken: String? = null
    var lastInspect: BlueskyMigrationInspectRequestDto? = null
    var lastStage: BlueskyMigrationStageRequestDto? = null
    var lastComplete: BlueskyMigrationCompleteRequestDto? = null

    override suspend fun getStatus(
        accessToken: String,
        migrationId: String?,
    ): Result<BlueskyMigrationStatusDataDto> {
        lastToken = accessToken
        return statusResult
    }

    override suspend fun inspect(
        accessToken: String,
        request: BlueskyMigrationInspectRequestDto,
    ): Result<BlueskyMigrationInspectDataDto> {
        lastToken = accessToken
        lastInspect = request
        return inspectResult
    }

    override suspend fun stage(
        accessToken: String,
        request: BlueskyMigrationStageRequestDto,
    ): Result<BlueskyMigrationStageDataDto> {
        lastToken = accessToken
        lastStage = request
        return stageResult
    }

    override suspend fun complete(
        accessToken: String,
        request: BlueskyMigrationCompleteRequestDto,
    ): Result<BlueskyMigrationCompleteDataDto> {
        lastToken = accessToken
        lastComplete = request
        return completeResult
    }
}

private class FakeMigrationSessionStorage(
    session: UserSession?,
) : SessionStorage {
    private val state = MutableStateFlow(session)

    override fun getSession(): UserSession? = state.value

    override suspend fun saveSession(session: UserSession) {
        state.value = session
    }

    override suspend fun clearSession() {
        state.value = null
    }

    override suspend fun hasValidSession(): Boolean = state.value != null

    override fun getSessionFlow(): Flow<UserSession?> = state
}

private class FakeMigrationPasskeyManager(
    private val authResult: Result<String>,
) : PasskeyManager {
    private val capabilities = PasskeyCapabilities(isSupported = true, isPlatformAuthenticatorAvailable = true)

    override suspend fun getCapabilities(): PasskeyCapabilities = capabilities

    override suspend fun isPlatformAuthenticatorAvailable(): Boolean = true

    override suspend fun registerPasskey(options: PasskeyRegistrationOptions): Result<String> =
        Result.failure(UnsupportedOperationException())

    override suspend fun authenticateWithPasskey(options: PasskeyAuthenticationOptions): Result<String> = authResult

    override fun getAvailabilityStatus(): Flow<PasskeyCapabilities> = MutableStateFlow(capabilities)
}
