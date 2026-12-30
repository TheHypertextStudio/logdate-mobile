package app.logdate.client.data.account

import app.logdate.client.datastore.SessionStorage
import app.logdate.client.networking.AppPasswordCreateRequestDto
import app.logdate.client.networking.AtmosphereConfirmOutcome
import app.logdate.client.networking.AtmosphereHttpOutcome
import app.logdate.client.networking.AtmosphereIdentityApiClientContract
import app.logdate.client.networking.PlcPublicationConfirmRequestDto
import app.logdate.client.permissions.PasskeyManager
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
import app.logdate.shared.model.PasskeyAssertionResponse
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

/**
 * Default authenticated repository for opt-in public Atmosphere identity (`did:plc`), connected
 * third-party OAuth apps, and one-time app passwords.
 */
class DefaultAtmosphereIdentityRepository(
    private val apiClient: AtmosphereIdentityApiClientContract,
    private val sessionStorage: SessionStorage,
) : AtmosphereIdentityRepository {
    override suspend fun getPublicationStatus(): Result<PublicationStatusResult> =
        withToken("load identity publication status") { token ->
            apiClient.getPublicationStatus(token).map { outcome ->
                when (outcome) {
                    AtmosphereHttpOutcome.Unavailable -> {
                        PublicationStatusResult.Unavailable
                    }

                    is AtmosphereHttpOutcome.Available -> {
                        PublicationStatusResult.Available(
                            PublicationStatus(
                                username = outcome.value.username,
                                state = PublicationState.fromWireValue(outcome.value.state),
                            ),
                        )
                    }
                }
            }
        }

    override suspend fun beginPublicationReview(): Result<PublicationReviewResult> =
        withToken("start identity publication review") { token ->
            apiClient.beginPublicationReview(token).map { outcome ->
                when (outcome) {
                    AtmosphereHttpOutcome.Unavailable -> {
                        PublicationReviewResult.Unavailable
                    }

                    is AtmosphereHttpOutcome.Available -> {
                        val dto = outcome.value
                        PublicationReviewResult.Ready(
                            PublicationReviewPrompt(
                                reviewId = dto.reviewId,
                                username = dto.username,
                                history =
                                    PublicationHistory(
                                        updates = dto.history.updates,
                                        signingChanges = dto.history.signingChanges,
                                        recoveryChanges = dto.history.recoveryChanges,
                                        previousUsernames = dto.history.previousUsernames,
                                    ),
                                passkey = dto.passkey,
                            ),
                        )
                    }
                }
            }
        }

    override suspend fun confirmPublication(
        reviewId: String,
        challenge: String,
        credential: PasskeyAuthenticationResponse,
    ): Result<PublicationConfirmResult> =
        withToken("confirm identity publication") { token ->
            apiClient
                .confirmPublication(
                    accessToken = token,
                    request = PlcPublicationConfirmRequestDto(reviewId = reviewId, challenge = challenge, credential = credential),
                ).map { outcome ->
                    when (outcome) {
                        AtmosphereConfirmOutcome.Pending -> PublicationConfirmResult.Pending
                        AtmosphereConfirmOutcome.ConfirmationFailed -> PublicationConfirmResult.ConfirmationFailed
                        AtmosphereConfirmOutcome.Unavailable -> PublicationConfirmResult.Unavailable
                    }
                }
        }

    override suspend fun listConnectedApps(): Result<ConnectedAppsResult> =
        withToken("load connected apps") { token ->
            apiClient.listConnectedApps(token).map { outcome ->
                when (outcome) {
                    AtmosphereHttpOutcome.Unavailable -> {
                        ConnectedAppsResult.Unavailable
                    }

                    is AtmosphereHttpOutcome.Available -> {
                        ConnectedAppsResult.Available(
                            outcome.value.map { dto ->
                                ConnectedApp(
                                    clientId = dto.clientId,
                                    clientName = dto.clientName,
                                    scope = dto.scope,
                                    grantedAt = dto.grantedAt,
                                    expiresAt = dto.expiresAt,
                                    sessionCount = dto.sessionCount,
                                    clientLogoUri = dto.clientLogoUri,
                                )
                            },
                        )
                    }
                }
            }
        }

    override suspend fun revokeConnectedApp(clientId: String): Result<RevokeConnectedAppResult> =
        withToken("disconnect app") { token ->
            apiClient.revokeConnectedApp(token, clientId).map { dto ->
                RevokeConnectedAppResult(clientId = dto.clientId, revokedCount = dto.revokedCount)
            }
        }

    override suspend fun revokeAllConnectedApps(): Result<RevokeAllConnectedAppsResult> =
        withToken("disconnect all apps") { token ->
            apiClient.revokeAllConnectedApps(token).map { dto ->
                RevokeAllConnectedAppsResult(revokedCount = dto.revokedCount)
            }
        }

    override suspend fun listAppPasswords(): Result<AppPasswordsResult> =
        withToken("load app passwords") { token ->
            apiClient.listAppPasswords(token).map { outcome ->
                when (outcome) {
                    AtmosphereHttpOutcome.Unavailable -> {
                        AppPasswordsResult.Unavailable
                    }

                    is AtmosphereHttpOutcome.Available -> {
                        AppPasswordsResult.Available(
                            outcome.value.map { dto ->
                                AppPasswordSummary(id = dto.id, name = dto.name, createdAt = dto.createdAt)
                            },
                        )
                    }
                }
            }
        }

    override suspend fun beginAppPasswordReview(name: String): Result<AppPasswordReviewResult> =
        withToken("start app password review") { token ->
            apiClient.beginAppPasswordReview(token, name).map { outcome ->
                when (outcome) {
                    AtmosphereHttpOutcome.Unavailable -> AppPasswordReviewResult.Unavailable
                    is AtmosphereHttpOutcome.Available -> AppPasswordReviewResult.Ready(outcome.value)
                }
            }
        }

    override suspend fun createAppPassword(
        name: String,
        challenge: String,
        credential: PasskeyAuthenticationResponse,
    ): Result<AppPasswordCreateResult> =
        withToken("create app password") { token ->
            apiClient
                .createAppPassword(
                    accessToken = token,
                    request = AppPasswordCreateRequestDto(name = name, challenge = challenge, credential = credential),
                ).map { outcome ->
                    when (outcome) {
                        AtmosphereHttpOutcome.Unavailable -> AppPasswordCreateResult.Unavailable
                        is AtmosphereHttpOutcome.Available -> AppPasswordCreateResult.Created(CreatedAppPassword(outcome.value.password))
                    }
                }
        }

    override suspend fun revokeAppPassword(id: String): Result<Unit> =
        withToken("revoke app password") { token ->
            apiClient.revokeAppPassword(token, id)
        }

    private suspend fun <T> withToken(
        operationName: String,
        block: suspend (String) -> Result<T>,
    ): Result<T> {
        val token =
            sessionStorage.getSession()?.accessToken
                ?: return Result.failure(IllegalStateException("No active session"))
        return try {
            block(token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Napier.w("Failed to $operationName")
            Result.failure(error)
        }
    }
}

/** Runs the platform passkey assertion prompt and converts its JSON response for Atmosphere APIs. */
internal class PasskeyAtmosphereConfirmer(
    private val passkeyManager: PasskeyManager,
    private val credentialCodec: PasskeyCredentialCodec,
) : AtmospherePasskeyConfirmer {
    override suspend fun confirm(options: PasskeyAuthenticationOptions): Result<PasskeyAuthenticationResponse> =
        passkeyManager
            .authenticateWithPasskey(options)
            .mapCatching { json -> credentialCodec.parseAssertionResponse(json).toAuthenticationResponse() }
}

private fun PasskeyAssertionResponse.toAuthenticationResponse(): PasskeyAuthenticationResponse =
    PasskeyAuthenticationResponse(
        id = id,
        rawId = rawId,
        response =
            AuthenticatorAssertionResponse(
                clientDataJSON = response.clientDataJSON,
                authenticatorData = response.authenticatorData,
                signature = response.signature,
                userHandle = response.userHandle,
            ),
        type = type,
    )
