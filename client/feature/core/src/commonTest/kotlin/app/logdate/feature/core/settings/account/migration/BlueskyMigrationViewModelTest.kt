package app.logdate.feature.core.settings.account.migration

import app.logdate.client.repository.account.BlueskyMigrationAvailability
import app.logdate.client.repository.account.BlueskyMigrationCompletion
import app.logdate.client.repository.account.BlueskyMigrationException
import app.logdate.client.repository.account.BlueskyMigrationFailure
import app.logdate.client.repository.account.BlueskyMigrationInspection
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.client.repository.account.BlueskyMigrationPhase
import app.logdate.client.repository.account.BlueskyMigrationRepository
import app.logdate.client.repository.account.BlueskyMigrationServiceEndpoint
import app.logdate.client.repository.account.BlueskyMigrationStageResult
import app.logdate.client.repository.account.BlueskyMigrationStatus
import app.logdate.client.repository.account.PlannedDidCredentials
import app.logdate.shared.model.PasskeyAuthenticationOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BlueskyMigrationViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `availability Unavailable hides flow in Unavailable state`() =
        runTest(dispatcher) {
            val vm =
                BlueskyMigrationViewModel(
                    FakeBlueskyMigrationRepository(
                        availabilityResult = Result.success(BlueskyMigrationAvailability.Unavailable),
                    ),
                )
            advanceUntilIdle()

            assertIs<BlueskyMigrationUiState.Unavailable>(vm.state.value)
        }

    @Test
    fun `inspect validates required fields and https custom pds url`() =
        runTest(dispatcher) {
            val vm = BlueskyMigrationViewModel(FakeBlueskyMigrationRepository())
            advanceUntilIdle()

            vm.inspectAccount()
            assertEquals(BlueskyMigrationError.FIELDS_REQUIRED, assertIs<BlueskyMigrationUiState.SignIn>(vm.state.value).error)

            vm.updateHandle("alice.bsky.social")
            vm.updatePassword("app-secret")
            vm.toggleAdvanced()
            vm.updateSourcePdsUrl("http://insecure.example.com")
            vm.inspectAccount()
            assertEquals(BlueskyMigrationError.INVALID_SOURCE_PDS, assertIs<BlueskyMigrationUiState.SignIn>(vm.state.value).error)
        }

    @Test
    fun `inspect success clears password and defaults to identity only`() =
        runTest(dispatcher) {
            val repo = FakeBlueskyMigrationRepository()
            val vm = BlueskyMigrationViewModel(repo)
            advanceUntilIdle()

            vm.updateHandle("alice.bsky.social")
            vm.updateIdentifier("alice@example.com")
            vm.updatePassword("super-secret-password")
            assertFalse(
                vm.state.value
                    .toString()
                    .contains("super-secret-password"),
            )

            vm.inspectAccount()
            advanceUntilIdle()

            val review = assertIs<BlueskyMigrationUiState.ReviewMode>(vm.state.value)
            assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, review.selectedMode)
            assertEquals("did:plc:alice123", review.inspection.did)
            assertEquals("bsky.social", review.sourceHost)

            // Navigating back returns a fresh SignIn state with an empty password.
            vm.back()
            val signIn = assertIs<BlueskyMigrationUiState.SignIn>(vm.state.value)
            assertEquals("", signIn.password)
        }

    @Test
    fun `over quota repo prevents selecting full repo`() =
        runTest(dispatcher) {
            val overQuotaInspection =
                sampleInspection.copy(
                    maxRepoBytes = 10_000_000L,
                    estimatedRepoBytes = 25_000_000L,
                )
            val vm =
                BlueskyMigrationViewModel(
                    FakeBlueskyMigrationRepository(inspectResult = Result.success(overQuotaInspection)),
                )
            advanceUntilIdle()

            vm.updateHandle("alice.bsky.social")
            vm.updateIdentifier("alice@example.com")
            vm.updatePassword("secret")
            vm.inspectAccount()
            advanceUntilIdle()

            val review = assertIs<BlueskyMigrationUiState.ReviewMode>(vm.state.value)
            assertTrue(review.isFullRepoOverQuota)
            assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, review.selectedMode)

            vm.selectMode(BlueskyMigrationMode.FULL_REPO)
            val after = assertIs<BlueskyMigrationUiState.ReviewMode>(vm.state.value)
            assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, after.selectedMode)
            assertEquals(BlueskyMigrationError.QUOTA_EXCEEDED, after.error)
        }

    @Test
    fun `stage quota exceeded returns to review mode with identity only selected`() =
        runTest(dispatcher) {
            val repo =
                FakeBlueskyMigrationRepository(
                    stageResult = Result.failure(BlueskyMigrationException(BlueskyMigrationFailure.QUOTA_EXCEEDED, "Too big")),
                )
            val vm = BlueskyMigrationViewModel(repo)
            advanceUntilIdle()

            vm.updateHandle("alice.bsky.social")
            vm.updateIdentifier("alice@example.com")
            vm.updatePassword("secret")
            vm.inspectAccount()
            advanceUntilIdle()

            vm.selectMode(BlueskyMigrationMode.FULL_REPO)
            vm.stageMigration()
            advanceUntilIdle()

            val review = assertIs<BlueskyMigrationUiState.ReviewMode>(vm.state.value)
            assertEquals(BlueskyMigrationMode.IDENTITY_ONLY, review.selectedMode)
            assertEquals(BlueskyMigrationError.QUOTA_EXCEEDED, review.error)
        }

    @Test
    fun `stage and complete finish migration and preserve deactivation note`() =
        runTest(dispatcher) {
            val repo =
                FakeBlueskyMigrationRepository(
                    completeResult =
                        Result.success(
                            sampleCompletion.copy(
                                sourceDeactivated = false,
                                sourceDeactivationNote = "Source PDS timed out during deactivation; retry later.",
                            ),
                        ),
                )
            val vm = BlueskyMigrationViewModel(repo)
            advanceUntilIdle()

            vm.updateHandle("alice.bsky.social")
            vm.updateIdentifier("alice@example.com")
            vm.updatePassword("secret")
            vm.inspectAccount()
            advanceUntilIdle()

            vm.stageMigration()
            advanceUntilIdle()
            val confirm = assertIs<BlueskyMigrationUiState.ConfirmDirectory>(vm.state.value)
            assertEquals("bsky.social", confirm.sourceHost)

            vm.updatePlcToken("999-888")
            assertFalse(
                vm.state.value
                    .toString()
                    .contains("999-888"),
            )

            vm.confirmDirectoryUpdate()
            advanceUntilIdle()

            val complete = assertIs<BlueskyMigrationUiState.Complete>(vm.state.value)
            assertFalse(complete.completion.sourceDeactivated)
            assertEquals("Source PDS timed out during deactivation; retry later.", complete.completion.sourceDeactivationNote)
        }

    @Test
    fun `confirmation failure keeps staged step and clears plc token`() =
        runTest(dispatcher) {
            val repo =
                FakeBlueskyMigrationRepository(
                    completeResult = Result.failure(BlueskyMigrationException(BlueskyMigrationFailure.CONFIRMATION_FAILED, "Bad code")),
                )
            val vm = BlueskyMigrationViewModel(repo)
            advanceUntilIdle()

            vm.updateHandle("alice.bsky.social")
            vm.updateIdentifier("alice@example.com")
            vm.updatePassword("secret")
            vm.inspectAccount()
            advanceUntilIdle()

            vm.stageMigration()
            advanceUntilIdle()

            vm.updatePlcToken("wrong-code")
            vm.confirmDirectoryUpdate()
            advanceUntilIdle()

            val confirm = assertIs<BlueskyMigrationUiState.ConfirmDirectory>(vm.state.value)
            assertEquals("", confirm.plcToken)
            assertEquals(BlueskyMigrationError.CONFIRMATION_FAILED, confirm.error)
        }

    @Test
    fun `cancelFlow clears transient password and plc token`() =
        runTest(dispatcher) {
            val vm = BlueskyMigrationViewModel(FakeBlueskyMigrationRepository())
            advanceUntilIdle()

            vm.updateHandle("alice.bsky.social")
            vm.updateIdentifier("alice@example.com")
            vm.updatePassword("pw-to-clear")
            vm.cancelFlow()

            assertEquals("", assertIs<BlueskyMigrationUiState.SignIn>(vm.state.value).password)

            vm.updatePassword("pw-2")
            vm.inspectAccount()
            advanceUntilIdle()
            vm.stageMigration()
            advanceUntilIdle()
            vm.updatePlcToken("token-to-clear")
            vm.cancelFlow()

            assertEquals("", assertIs<BlueskyMigrationUiState.ConfirmDirectory>(vm.state.value).plcToken)
        }

    @Test
    fun `active awaiting_confirmation status opens restart notice`() =
        runTest(dispatcher) {
            val status =
                BlueskyMigrationStatus(
                    migrationId = "mig-old",
                    did = "did:plc:alice123",
                    handle = "alice.bsky.social",
                    sourcePdsUrl = "https://bsky.social",
                    mode = BlueskyMigrationMode.IDENTITY_ONLY,
                    phase = BlueskyMigrationPhase.AWAITING_CONFIRMATION,
                    estimatedRepoBytes = null,
                    blobCount = 0,
                    importedRecords = 0,
                    importedBlobs = 0,
                    reservedSigningKey = "did:key:zReserved",
                    sourceDeactivated = null,
                    sourceDeactivationNote = null,
                    failureReason = null,
                    updatedAt = "2026-12-29T12:00:00Z",
                )
            val vm =
                BlueskyMigrationViewModel(
                    FakeBlueskyMigrationRepository(
                        availabilityResult = Result.success(BlueskyMigrationAvailability.Available(status)),
                    ),
                )
            advanceUntilIdle()

            assertIs<BlueskyMigrationUiState.NeedsRestart>(vm.state.value)
            vm.startOver()
            val signIn = assertIs<BlueskyMigrationUiState.SignIn>(vm.state.value)
            assertNull(signIn.error)
        }

    @Test
    fun `formatMigrationBytes formats readable units`() {
        assertEquals("0 B", formatMigrationBytes(0))
        assertEquals("512 B", formatMigrationBytes(512))
        assertEquals("2 KB", formatMigrationBytes(2_048))
        assertEquals("12.5 MB", formatMigrationBytes((12.5 * 1024 * 1024).toLong()))
        assertEquals("1.5 GB", formatMigrationBytes((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun `summarizeMovedContent groups Atmosphere collections and media cleanly`() {
        val summary =
            summarizeMovedContent(
                collectionCounts =
                    mapOf(
                        "app.bsky.feed.post" to 80,
                        "blue.flashes.post" to 2,
                        "social.grain.gallery" to 12,
                        "site.standard.document" to 3,
                        "app.bsky.graph.follow" to 50,
                        "app.bsky.actor.profile" to 1,
                        "app.bsky.feed.like" to 3,
                        "com.example.custom" to 4,
                    ),
                importedRecords = 155,
                importedBlobs = 14,
            )

        assertEquals(
            listOf(
                MovedCategorySummary(MovedCategoryKind.POSTS, count = 82),
                MovedCategorySummary(MovedCategoryKind.PHOTOS_AND_GALLERIES, count = 12, mediaCount = 14),
                MovedCategorySummary(MovedCategoryKind.ARTICLES_AND_WRITING, count = 3),
                MovedCategorySummary(MovedCategoryKind.PROFILE_AND_CONNECTIONS, count = 54),
                MovedCategorySummary(MovedCategoryKind.OTHER_ATMOSPHERE, count = 4),
            ),
            summary,
        )
    }

    @Test
    fun `summarizeMovedContent falls back to generic items and media when counts are empty`() {
        val summary = summarizeMovedContent(collectionCounts = emptyMap(), importedRecords = 20, importedBlobs = 5)
        assertEquals(
            listOf(
                MovedCategorySummary(MovedCategoryKind.MEDIA_ONLY, count = 5),
                MovedCategorySummary(MovedCategoryKind.OTHER_ATMOSPHERE, count = 20),
            ),
            summary,
        )
    }

    @Test
    fun `checkCompletionStatus refreshes deactivation state`() =
        runTest(dispatcher) {
            val resolvedStatus =
                BlueskyMigrationStatus(
                    migrationId = "mig-1",
                    did = "did:plc:alice123",
                    handle = "alice.bsky.social",
                    sourcePdsUrl = "https://bsky.social",
                    mode = BlueskyMigrationMode.FULL_REPO,
                    phase = BlueskyMigrationPhase.COMPLETE,
                    estimatedRepoBytes = null,
                    blobCount = 14,
                    importedRecords = 148,
                    importedBlobs = 14,
                    importedCollectionCounts = mapOf("app.bsky.feed.post" to 82),
                    reservedSigningKey = "did:key:zRecoveryFirst",
                    sourceDeactivated = true,
                    sourceDeactivationNote = null,
                    failureReason = null,
                    updatedAt = "2026-12-29T12:05:00Z",
                )
            val repo =
                FakeBlueskyMigrationRepository(
                    completeResult =
                        Result.success(
                            sampleCompletion.copy(
                                sourceDeactivated = false,
                                sourceDeactivationNote = "Deactivation pending",
                            ),
                        ),
                    statusResult = Result.success(resolvedStatus),
                )
            val vm = BlueskyMigrationViewModel(repo)
            advanceUntilIdle()
            vm.updateHandle("alice.bsky.social")
            vm.updatePassword("secret")
            vm.inspectAccount()
            advanceUntilIdle()
            vm.stageMigration()
            advanceUntilIdle()
            vm.updatePlcToken("code")
            vm.confirmDirectoryUpdate()
            advanceUntilIdle()

            val pending = assertIs<BlueskyMigrationUiState.Complete>(vm.state.value)
            assertFalse(pending.completion.sourceDeactivated)

            vm.checkCompletionStatus()
            advanceUntilIdle()

            val resolved = assertIs<BlueskyMigrationUiState.Complete>(vm.state.value)
            assertTrue(resolved.completion.sourceDeactivated)
            assertNull(resolved.statusCheckNote)
        }

    private companion object {
        val sampleInspection =
            BlueskyMigrationInspection(
                migrationId = "mig-1",
                did = "did:plc:alice123",
                handle = "alice.bsky.social",
                sourcePdsUrl = "https://bsky.social",
                recommendedMode = BlueskyMigrationMode.IDENTITY_ONLY,
                maxRepoBytes = 52_428_800L,
                estimatedRepoBytes = 12_582_912L,
                blobCount = 14,
                repoActive = true,
                repoRev = "rev1",
                currentRotationKeys = listOf("did:key:zOld"),
                currentPdsEndpoint = "https://bsky.social",
                phase = BlueskyMigrationPhase.INSPECTED,
            )

        val sampleStage =
            BlueskyMigrationStageResult(
                migrationId = "mig-1",
                did = "did:plc:alice123",
                handle = "alice.bsky.social",
                mode = BlueskyMigrationMode.IDENTITY_ONLY,
                phase = BlueskyMigrationPhase.AWAITING_CONFIRMATION,
                reservedSigningKey = "did:key:zReserved",
                importedRecords = 0,
                importedBlobs = 0,
                plcTokenRequested = true,
                plannedCredentials =
                    PlannedDidCredentials(
                        rotationKeys = listOf("did:key:zRecoveryFirst", "did:key:zServerSecond"),
                        alsoKnownAs = listOf("at://alice.bsky.social"),
                        verificationMethods = mapOf("atproto" to "did:key:zReserved"),
                        services =
                            mapOf(
                                "atproto_pds" to
                                    BlueskyMigrationServiceEndpoint(
                                        type = "AtprotoPersonalDataServer",
                                        endpoint = "https://cloud.logdate.app",
                                    ),
                            ),
                    ),
                passkey = PasskeyAuthenticationOptions("chal-1", "cloud.logdate.app"),
            )

        val sampleCompletion =
            BlueskyMigrationCompletion(
                migrationId = "mig-1",
                did = "did:plc:alice123",
                handle = "alice.bsky.social",
                mode = BlueskyMigrationMode.IDENTITY_ONLY,
                phase = BlueskyMigrationPhase.COMPLETE,
                logdatePdsActivated = true,
                sourceDeactivated = true,
                sourceDeactivationNote = null,
                rotationKeys = listOf("did:key:zRecoveryFirst", "did:key:zServerSecond"),
                importedRecords = 0,
                importedBlobs = 0,
            )
    }

    private class FakeBlueskyMigrationRepository(
        private val availabilityResult: Result<BlueskyMigrationAvailability> =
            Result.success(BlueskyMigrationAvailability.Available(null)),
        private val statusResult: Result<BlueskyMigrationStatus> =
            Result.failure(BlueskyMigrationException(BlueskyMigrationFailure.NOT_FOUND, "None")),
        private val inspectResult: Result<BlueskyMigrationInspection> = Result.success(sampleInspection),
        private val stageResult: Result<BlueskyMigrationStageResult> = Result.success(sampleStage),
        private val completeResult: Result<BlueskyMigrationCompletion> = Result.success(sampleCompletion),
    ) : BlueskyMigrationRepository {
        override suspend fun checkAvailability(): Result<BlueskyMigrationAvailability> = availabilityResult

        override suspend fun getStatus(migrationId: String?): Result<BlueskyMigrationStatus> = statusResult

        override suspend fun inspect(
            handle: String,
            sourcePdsUrl: String?,
            identifier: String?,
            password: String,
        ): Result<BlueskyMigrationInspection> = inspectResult

        override suspend fun stage(
            migrationId: String,
            mode: BlueskyMigrationMode,
        ): Result<BlueskyMigrationStageResult> = stageResult

        override suspend fun complete(
            migrationId: String,
            plcToken: String,
            passkey: PasskeyAuthenticationOptions,
        ): Result<BlueskyMigrationCompletion> = completeResult
    }
}
