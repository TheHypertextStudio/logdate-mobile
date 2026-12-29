package app.logdate.feature.core.settings.account.recovery

import app.logdate.client.repository.account.AccountDerivedPlcRecoveryKey
import app.logdate.client.repository.account.AccountExportedSigningKey
import app.logdate.client.repository.account.AccountHostedPlcOperation
import app.logdate.client.repository.account.AccountIdentityRepository
import app.logdate.client.repository.account.AccountIdentityStatus
import app.logdate.client.repository.account.AccountImportedSigningKey
import app.logdate.client.repository.account.AccountRegisteredPlcRecoveryKey
import app.logdate.client.repository.account.AccountRotatedSigningKey
import app.logdate.client.repository.account.ExportedIdentitySigningKeyPayload
import app.logdate.client.repository.account.IdentityRecoveryException
import app.logdate.client.repository.account.IdentityRecoveryFailure
import app.logdate.feature.core.settings.account.ConnectedServer
import app.logdate.feature.core.settings.account.ConnectedServerInfo
import app.logdate.feature.core.settings.account.ServerHealth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class IdentityCustodyControllerTest {
    private val testDispatcher = UnconfinedTestDispatcher()
    private val phrase = List(12) { "word${it + 1}" }
    private val exportedPayload =
        ExportedIdentitySigningKeyPayload(
            algorithm = "ES256K",
            publicKeyMultibase = "zNewKey",
            publicKeyDidKey = "did:key:zNewKey",
            encryptedPrivateKey = "ciphertext",
            salt = "salt",
            iv = "iv",
        )
    private val sampleOps =
        listOf(
            AccountHostedPlcOperation(
                did = "did:plc:alice123",
                cid = "bafy1",
                prevCid = null,
                operationType = "create",
                operationJson = "{}",
                createdAt = "2026-09-01T12:00:00Z",
            ),
            AccountHostedPlcOperation(
                did = "did:plc:alice123",
                cid = "bafy2",
                prevCid = "bafy1",
                operationType = "plc_operation",
                operationJson = "{}",
                createdAt = "2026-10-12T08:30:00Z",
            ),
        )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `server without custody flags keeps all controls unavailable and sends no requests`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            val controller = controller(repo, serverInfo(publishes = false, recoveryKeys = false))

            assertEquals(IdentityCustodyUiState.Unavailable, controller.state.value)

            controller.exportKeyBackup("secret-pass")
            controller.rotateKey("secret-pass")
            controller.recoverAccountKey()
            controller.loadChangeHistory()

            assertEquals(0, repo.exportCalls)
            assertEquals(0, repo.rotateCalls)
            assertEquals(0, repo.recoverCalls)
            assertEquals(0, repo.historyCalls)
        }

    @Test
    fun `recovery keys flag alone offers export recovery and history but not rotation`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            val controller = controller(repo, serverInfo(publishes = false, recoveryKeys = true))

            val state = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertTrue(state.capabilities.canExportKey)
            assertFalse(state.capabilities.canRotateKey)
            assertTrue(state.capabilities.canRecoverAccountKey)
            assertTrue(state.capabilities.canViewChangeHistory)

            controller.rotateKey("secret-pass")
            assertEquals(0, repo.rotateCalls)
        }

    @Test
    fun `plc publishing flag alone offers export rotation and history but not recovery`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            val controller = controller(repo, serverInfo(publishes = true, recoveryKeys = false))

            val state = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertTrue(state.capabilities.canExportKey)
            assertTrue(state.capabilities.canRotateKey)
            assertFalse(state.capabilities.canRecoverAccountKey)
            assertTrue(state.capabilities.canViewChangeHistory)

            controller.recoverAccountKey()
            assertEquals(0, repo.recoverCalls)
        }

    @Test
    fun `feature flag disabled hides all custody controls even when server advertises support`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            val featureEnabled = MutableStateFlow(false)
            val controller =
                controller(
                    repo = repo,
                    server = serverInfo(publishes = true, recoveryKeys = true),
                    featureEnabled = featureEnabled,
                )

            assertEquals(IdentityCustodyUiState.Unavailable, controller.state.value)

            featureEnabled.value = true
            val available = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertTrue(available.capabilities.canExportKey)
            assertTrue(available.capabilities.canRotateKey)
            assertTrue(available.capabilities.canRecoverAccountKey)
            assertTrue(available.capabilities.canViewChangeHistory)
        }

    @Test
    fun `exportKeyBackup rejects blank passphrase and returns encrypted JSON on success`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            val controller = controller(repo, serverInfo(publishes = true, recoveryKeys = true))

            controller.exportKeyBackup("   ")
            var state = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertEquals(IdentityCustodyFeedback.PassphraseRequired, state.feedback)
            assertEquals(0, repo.exportCalls)

            controller.exportKeyBackup("my-passphrase")
            state = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertEquals(1, repo.exportCalls)
            assertEquals(IdentityCustodyFeedback.KeyExported, state.feedback)
            assertNotNull(state.exportedKeyJson)

            controller.clearExportedKey()
            state = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertNull(state.exportedKeyJson)
        }

    @Test
    fun `rotateKey saves new backup and refreshes already loaded change history`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            val controller = controller(repo, serverInfo(publishes = true, recoveryKeys = true))

            controller.loadChangeHistory()
            assertEquals(1, repo.historyCalls)

            controller.rotateKey("rotate-pass")
            val state = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertEquals(1, repo.rotateCalls)
            assertEquals(2, repo.historyCalls)
            assertEquals("did:key:zOldKey", state.lastRotationPreviousKey)
            assertEquals(IdentityCustodyFeedback.KeyRotated, state.feedback)
            assertNotNull(state.exportedKeyJson)
        }

    @Test
    fun `recoverAccountKey handles missing phrase failure and success`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            var storedPhrase: List<String>? = null
            val controller =
                controller(
                    repo = repo,
                    server = serverInfo(publishes = false, recoveryKeys = true),
                    loadPhrase = { storedPhrase },
                )

            controller.recoverAccountKey()
            assertEquals(
                IdentityCustodyFeedback.PhraseMissing,
                assertIs<IdentityCustodyUiState.Available>(controller.state.value).feedback,
            )
            assertEquals(0, repo.recoverCalls)

            storedPhrase = phrase
            repo.recoverResult =
                Result.failure(IdentityRecoveryException(IdentityRecoveryFailure.STEP_UP_FAILED, "Passkey refused"))
            controller.recoverAccountKey()
            assertEquals(
                IdentityCustodyFeedback.RecoveryFailed(IdentityRecoveryFailure.STEP_UP_FAILED),
                assertIs<IdentityCustodyUiState.Available>(controller.state.value).feedback,
            )

            repo.recoverResult =
                Result.success(AccountImportedSigningKey("did:plc:alice123", "alice.logdate.app", "did:key:zRecovered"))
            controller.recoverAccountKey()
            val state = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertEquals("did:plc:alice123", state.lastRecoveryDid)
            assertEquals(IdentityCustodyFeedback.KeyRecovered, state.feedback)
        }

    @Test
    fun `loadChangeHistory surfaces entries and failure state cleanly`() =
        runTest(testDispatcher) {
            val repo = FakeCustodyIdentityRepository()
            val controller = controller(repo, serverInfo(publishes = true, recoveryKeys = false))

            controller.loadChangeHistory()
            val loaded = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertEquals(IdentityChangeHistoryState.Loaded(sampleOps), loaded.history)

            repo.historyResult = Result.failure(IllegalStateException("Network down"))
            controller.loadChangeHistory()
            val failed = assertIs<IdentityCustodyUiState.Available>(controller.state.value)
            assertEquals(IdentityChangeHistoryState.Failed, failed.history)
            assertEquals(IdentityCustodyFeedback.OperationFailed(CustodyOperationKind.HISTORY), failed.feedback)
        }

    private fun TestScope.controller(
        repo: FakeCustodyIdentityRepository,
        server: ConnectedServerInfo,
        loadPhrase: suspend () -> List<String>? = { phrase },
        featureEnabled: Flow<Boolean> = MutableStateFlow(true),
    ): IdentityCustodyController =
        IdentityCustodyController(
            identity = repo,
            connectedServer = StaticConnectedServer(server),
            loadRecoveryPhrase = loadPhrase,
            scope = backgroundScope,
            featureEnabled = featureEnabled,
        ).also { it.start() }

    private fun serverInfo(
        publishes: Boolean,
        recoveryKeys: Boolean,
    ) = ConnectedServerInfo(
        origin = "https://cloud.logdate.app",
        displayName = "LogDate Cloud",
        isLogDateCloud = true,
        publishesIdentityChanges = publishes,
        supportsRecoveryKeys = recoveryKeys,
        supportsAtprotoIdentity = publishes || recoveryKeys,
    )

    private class StaticConnectedServer(
        initial: ConnectedServerInfo,
    ) : ConnectedServer {
        override val info: Flow<ConnectedServerInfo> = MutableStateFlow(initial)

        override suspend fun refresh(): ServerHealth = ServerHealth.Reachable("1.4.0")
    }

    private inner class FakeCustodyIdentityRepository : AccountIdentityRepository {
        var exportCalls = 0
        var rotateCalls = 0
        var recoverCalls = 0
        var historyCalls = 0

        var historyResult: Result<List<AccountHostedPlcOperation>> = Result.success(sampleOps)
        var recoverResult: Result<AccountImportedSigningKey> =
            Result.success(AccountImportedSigningKey("did:plc:alice123", "alice.logdate.app", "did:key:zRecovered"))

        override suspend fun getIdentityStatus(): Result<AccountIdentityStatus> =
            Result.success(
                AccountIdentityStatus(
                    did = "did:plc:alice123",
                    handle = "alice.logdate.app",
                    signingKeyPublicMultibase = "zKey",
                    signingKeyDidKey = "did:key:zKey",
                    plcRecoveryDidKey = "did:key:zRecovery",
                    plcOperationCount = sampleOps.size,
                ),
            )

        override suspend fun getHostedPlcOperations(): Result<List<AccountHostedPlcOperation>> {
            historyCalls++
            return historyResult
        }

        override suspend fun exportSigningKey(passphrase: String): Result<AccountExportedSigningKey> {
            exportCalls++
            return Result.success(AccountExportedSigningKey("did:plc:alice123", "alice.logdate.app", exportedPayload))
        }

        override suspend fun rotateSigningKey(passphrase: String): Result<AccountRotatedSigningKey> {
            rotateCalls++
            return Result.success(
                AccountRotatedSigningKey(
                    did = "did:plc:alice123",
                    handle = "alice.logdate.app",
                    previousPublicKeyDidKey = "did:key:zOldKey",
                    exportedKey = exportedPayload,
                ),
            )
        }

        override suspend fun recoverIdentity(recoveryPhrase: List<String>): Result<AccountImportedSigningKey> {
            recoverCalls++
            return recoverResult
        }

        override suspend fun importSigningKey(
            passphrase: String,
            exportedKeyJson: String,
        ): Result<AccountImportedSigningKey> = error("unused")

        override suspend fun importSigningKeyWithRecovery(
            passphrase: String,
            exportedKeyJson: String,
            recoveryPhrase: String,
        ): Result<AccountImportedSigningKey> = error("unused")

        override suspend fun derivePlcRecoveryDidKey(recoveryPhrase: String): Result<AccountDerivedPlcRecoveryKey> = error("unused")

        override suspend fun registerRecoveryKey(
            recoveryPhrase: List<String>,
            askForPasskey: Boolean,
        ): Result<AccountRegisteredPlcRecoveryKey> = error("unused")

        override suspend fun replaceRecoveryKey(recoveryPhrase: List<String>): Result<AccountRegisteredPlcRecoveryKey> = error("unused")
    }
}
