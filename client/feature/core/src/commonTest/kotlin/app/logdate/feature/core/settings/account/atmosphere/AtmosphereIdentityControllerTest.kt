package app.logdate.feature.core.settings.account.atmosphere

import app.logdate.client.repository.account.AppPasswordCreateResult
import app.logdate.client.repository.account.AppPasswordReviewResult
import app.logdate.client.repository.account.AppPasswordSummary
import app.logdate.client.repository.account.AppPasswordsResult
import app.logdate.client.repository.account.AtmosphereIdentityRepository
import app.logdate.client.repository.account.AtmospherePasskeyConfirmer
import app.logdate.client.repository.account.ConnectedApp
import app.logdate.client.repository.account.ConnectedAppsResult
import app.logdate.client.repository.account.CreatedAppPassword
import app.logdate.client.repository.account.PublicationConfirmResult
import app.logdate.client.repository.account.PublicationHistory
import app.logdate.client.repository.account.PublicationReviewPrompt
import app.logdate.client.repository.account.PublicationReviewResult
import app.logdate.client.repository.account.PublicationState
import app.logdate.client.repository.account.PublicationStatus
import app.logdate.client.repository.account.PublicationStatusResult
import app.logdate.client.repository.account.RevokeAllConnectedAppsResult
import app.logdate.client.repository.account.RevokeConnectedAppResult
import app.logdate.shared.model.AuthenticatorAssertionResponse
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AtmosphereIdentityControllerTest {
    private val sampleApp =
        ConnectedApp(
            clientId = "https://bsky.app/client-metadata.json",
            clientName = "Bluesky Web",
            scope = "atproto transition:generic",
            grantedAt = "2026-12-01T10:00:00Z",
            expiresAt = "2027-01-01T10:00:00Z",
            sessionCount = 2,
        )
    private val samplePassword = AppPasswordSummary(id = "pw-1", name = "Laptop reader", createdAt = "2026-12-10T12:00:00Z")
    private val assertion =
        PasskeyAuthenticationResponse(
            id = "cred-1",
            rawId = "cred-1",
            response = AuthenticatorAssertionResponse("c", "a", "s", "u"),
        )
    private val options = PasskeyAuthenticationOptions(challenge = "ch-1", rpId = "logdate.app", allowCredentials = emptyList())

    @Test
    fun `hides entry summary and sections when server reports unavailable`() =
        runTest(StandardTestDispatcher()) {
            val repo =
                FakeAtmosphereIdentityRepository(
                    publicationResult = PublicationStatusResult.Unavailable,
                    connectedAppsResult = ConnectedAppsResult.Unavailable,
                    appPasswordsResult = AppPasswordsResult.Unavailable,
                )
            assertNull(loadAtmosphereEntrySummary(repo))

            val controller = AtmosphereIdentityController(repo, AtmospherePasskeyConfirmer { Result.success(assertion) }, this)
            controller.refresh()
            advanceUntilIdle()

            assertTrue(controller.state.value.hasLoaded)
            assertFalse(controller.state.value.isAvailable)
            assertEquals(PublicationSectionState.Hidden, controller.state.value.publication)
            assertEquals(ConnectedAppsSectionState.Hidden, controller.state.value.connectedApps)
            assertEquals(AppPasswordsSectionState.Hidden, controller.state.value.appPasswords)
        }

    @Test
    fun `private identity opt-in runs review passkey confirmation and moves to pending`() =
        runTest(StandardTestDispatcher()) {
            val repo =
                FakeAtmosphereIdentityRepository(
                    publicationResult = PublicationStatusResult.Available(PublicationStatus("alice.logdate.app", PublicationState.PRIVATE)),
                    connectedAppsResult = ConnectedAppsResult.Available(emptyList()),
                    reviewResult =
                        PublicationReviewResult.Ready(
                            PublicationReviewPrompt(
                                reviewId = "rev-42",
                                username = "alice.logdate.app",
                                history =
                                    PublicationHistory(
                                        updates = 1,
                                        signingChanges = 0,
                                        recoveryChanges = 0,
                                        previousUsernames = emptyList(),
                                    ),
                                passkey = options,
                            ),
                        ),
                )
            val controller = AtmosphereIdentityController(repo, AtmospherePasskeyConfirmer { Result.success(assertion) }, this)
            controller.refresh()
            advanceUntilIdle()

            assertEquals(AppPasswordsSectionState.Hidden, controller.state.value.appPasswords)

            controller.beginPublicationReview()
            advanceUntilIdle()
            assertEquals(
                "rev-42",
                controller.state.value.pendingPublicationReview
                    ?.reviewId,
            )

            controller.confirmPublication()
            advanceUntilIdle()
            val loaded = assertIs<PublicationSectionState.Loaded>(controller.state.value.publication)
            assertEquals(PublicationState.PENDING, loaded.state)
            assertNull(controller.state.value.pendingPublicationReview)
            assertEquals(AtmosphereFeedback.PublicationPending, controller.state.value.feedback)
            assertEquals("rev-42", repo.lastConfirmedReviewId)
        }

    @Test
    fun `a review that fails waits for the person to try again`() =
        runTest(StandardTestDispatcher()) {
            val repo =
                FakeAtmosphereIdentityRepository(
                    publicationResult = PublicationStatusResult.Available(PublicationStatus("alice.logdate.app", PublicationState.PRIVATE)),
                    connectedAppsResult = ConnectedAppsResult.Available(emptyList()),
                    reviewFailure = IllegalStateException("offline"),
                )
            val controller = AtmosphereIdentityController(repo, AtmospherePasskeyConfirmer { Result.success(assertion) }, this)
            assertFalse(controller.state.value.shouldBeginPublicationReview, "Nothing has loaded yet")
            controller.refresh()
            advanceUntilIdle()
            assertTrue(controller.state.value.shouldBeginPublicationReview)

            controller.beginPublicationReview()
            advanceUntilIdle()

            assertEquals(AtmosphereFeedback.ActionFailed, controller.state.value.feedback)
            assertFalse(controller.state.value.isBusy)
            assertFalse(controller.state.value.shouldBeginPublicationReview)
        }

    @Test
    fun `public identity loads connected apps and app passwords and revokes individually and in bulk`() =
        runTest(StandardTestDispatcher()) {
            val repo =
                FakeAtmosphereIdentityRepository(
                    publicationResult = PublicationStatusResult.Available(PublicationStatus("alice.logdate.app", PublicationState.PUBLIC)),
                    connectedAppsResult =
                        ConnectedAppsResult.Available(
                            listOf(
                                sampleApp,
                                sampleApp.copy(clientId = "c2", clientName = "Tangled"),
                            ),
                        ),
                    appPasswordsResult = AppPasswordsResult.Available(listOf(samplePassword)),
                )
            val controller = AtmosphereIdentityController(repo, AtmospherePasskeyConfirmer { Result.success(assertion) }, this)
            controller.refresh()
            advanceUntilIdle()

            assertTrue(controller.state.value.canCreateAppPassword)
            assertEquals(2, assertIs<ConnectedAppsSectionState.Loaded>(controller.state.value.connectedApps).apps.size)

            controller.revokeApp(sampleApp)
            advanceUntilIdle()
            assertEquals(1, assertIs<ConnectedAppsSectionState.Loaded>(controller.state.value.connectedApps).apps.size)
            assertEquals(AtmosphereFeedback.AppDisconnected("Bluesky Web"), controller.state.value.feedback)

            controller.revokeAllApps()
            advanceUntilIdle()
            assertTrue(assertIs<ConnectedAppsSectionState.Loaded>(controller.state.value.connectedApps).apps.isEmpty())
            assertEquals(AtmosphereFeedback.AllAppsDisconnected, controller.state.value.feedback)
        }

    @Test
    fun `creating app password shows redacted one-time secret and clears on dismiss or clear`() =
        runTest(StandardTestDispatcher()) {
            val repo =
                FakeAtmosphereIdentityRepository(
                    publicationResult = PublicationStatusResult.Available(PublicationStatus("alice.logdate.app", PublicationState.PUBLIC)),
                    connectedAppsResult = ConnectedAppsResult.Available(emptyList()),
                    appPasswordsResult = AppPasswordsResult.Available(listOf(samplePassword)),
                    createdPassword = "abcd-efgh-ijkl-mnop",
                )
            val controller = AtmosphereIdentityController(repo, AtmospherePasskeyConfirmer { Result.success(assertion) }, this)
            controller.refresh()
            advanceUntilIdle()

            controller.createAppPassword("   ")
            assertEquals(AtmosphereFeedback.AppPasswordNameRequired, controller.state.value.feedback)

            controller.createAppPassword("Phone reader")
            advanceUntilIdle()
            val shown = controller.state.value.oneTimeAppPassword
            assertEquals("abcd-efgh-ijkl-mnop", shown?.password)
            assertFalse(shown.toString().contains("abcd-efgh-ijkl-mnop"))

            controller.dismissOneTimePassword()
            assertNull(controller.state.value.oneTimeAppPassword)

            controller.revokeAppPassword(samplePassword)
            advanceUntilIdle()
            val remaining = assertIs<AppPasswordsSectionState.Loaded>(controller.state.value.appPasswords).passwords
            assertEquals(listOf("Phone reader"), remaining.map(AppPasswordSummary::name))
            assertEquals(AtmosphereFeedback.AppPasswordRevoked("Laptop reader"), controller.state.value.feedback)

            controller.clearSensitiveState()
            assertNull(controller.state.value.oneTimeAppPassword)
            assertNull(controller.state.value.pendingPublicationReview)
        }

    @Test
    fun `failed passkey assertion keeps state unchanged and surfaces feedback`() =
        runTest(StandardTestDispatcher()) {
            val repo =
                FakeAtmosphereIdentityRepository(
                    publicationResult = PublicationStatusResult.Available(PublicationStatus("alice.logdate.app", PublicationState.PUBLIC)),
                    connectedAppsResult = ConnectedAppsResult.Available(emptyList()),
                    appPasswordsResult = AppPasswordsResult.Available(emptyList()),
                )
            val controller =
                AtmosphereIdentityController(
                    repository = repo,
                    passkeyConfirmer = AtmospherePasskeyConfirmer { Result.failure(IllegalStateException("cancelled")) },
                    scope = this,
                )
            controller.refresh()
            advanceUntilIdle()

            controller.createAppPassword("Blocked app")
            advanceUntilIdle()
            assertNull(controller.state.value.oneTimeAppPassword)
            assertEquals(AtmosphereFeedback.PasskeyFailed, controller.state.value.feedback)
        }

    private class FakeAtmosphereIdentityRepository(
        private val publicationResult: PublicationStatusResult,
        private val connectedAppsResult: ConnectedAppsResult,
        private val appPasswordsResult: AppPasswordsResult = AppPasswordsResult.Unavailable,
        private val reviewResult: PublicationReviewResult = PublicationReviewResult.Unavailable,
        private val reviewFailure: Throwable? = null,
        private val createdPassword: String = "secret-one-time",
    ) : AtmosphereIdentityRepository {
        var lastConfirmedReviewId: String? = null
        private val storedPasswords =
            ((appPasswordsResult as? AppPasswordsResult.Available)?.passwords ?: emptyList()).toMutableList()

        override suspend fun getPublicationStatus(): Result<PublicationStatusResult> = Result.success(publicationResult)

        override suspend fun beginPublicationReview(): Result<PublicationReviewResult> =
            reviewFailure?.let { Result.failure(it) } ?: Result.success(reviewResult)

        override suspend fun confirmPublication(
            reviewId: String,
            challenge: String,
            credential: PasskeyAuthenticationResponse,
        ): Result<PublicationConfirmResult> {
            lastConfirmedReviewId = reviewId
            return Result.success(PublicationConfirmResult.Pending)
        }

        override suspend fun listConnectedApps(): Result<ConnectedAppsResult> = Result.success(connectedAppsResult)

        override suspend fun revokeConnectedApp(clientId: String): Result<RevokeConnectedAppResult> =
            Result.success(RevokeConnectedAppResult(clientId = clientId, revokedCount = 1))

        override suspend fun revokeAllConnectedApps(): Result<RevokeAllConnectedAppsResult> =
            Result.success(RevokeAllConnectedAppsResult(revokedCount = 2))

        override suspend fun listAppPasswords(): Result<AppPasswordsResult> =
            Result.success(
                if (appPasswordsResult is AppPasswordsResult.Unavailable) {
                    AppPasswordsResult.Unavailable
                } else {
                    AppPasswordsResult.Available(storedPasswords.toList())
                },
            )

        override suspend fun beginAppPasswordReview(name: String): Result<AppPasswordReviewResult> =
            Result.success(
                AppPasswordReviewResult.Ready(
                    PasskeyAuthenticationOptions(
                        challenge = "pw-ch",
                        rpId = "logdate.app",
                        allowCredentials = emptyList(),
                    ),
                ),
            )

        override suspend fun createAppPassword(
            name: String,
            challenge: String,
            credential: PasskeyAuthenticationResponse,
        ): Result<AppPasswordCreateResult> {
            storedPasswords += AppPasswordSummary(id = "pw-new", name = name, createdAt = "2026-12-29T12:00:00Z")
            return Result.success(AppPasswordCreateResult.Created(CreatedAppPassword(createdPassword)))
        }

        override suspend fun revokeAppPassword(id: String): Result<Unit> {
            storedPasswords.removeAll { it.id == id }
            return Result.success(Unit)
        }
    }
}
