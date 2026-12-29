package app.logdate.client.data.account

import app.logdate.client.datastore.SessionStorage
import app.logdate.client.networking.BlueskyMigrationApiClientContract
import app.logdate.client.networking.BlueskyMigrationApiException
import app.logdate.client.networking.BlueskyMigrationCompleteDataDto
import app.logdate.client.networking.BlueskyMigrationCompleteRequestDto
import app.logdate.client.networking.BlueskyMigrationInspectDataDto
import app.logdate.client.networking.BlueskyMigrationInspectRequestDto
import app.logdate.client.networking.BlueskyMigrationModeDto
import app.logdate.client.networking.BlueskyMigrationPhaseDto
import app.logdate.client.networking.BlueskyMigrationStageDataDto
import app.logdate.client.networking.BlueskyMigrationStageRequestDto
import app.logdate.client.networking.BlueskyMigrationStatusDataDto
import app.logdate.client.permissions.PasskeyErrorCodes
import app.logdate.client.permissions.PasskeyException
import app.logdate.client.permissions.PasskeyManager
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
import app.logdate.shared.model.PasskeyAuthenticationResponse
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/**
 * Default authenticated repository for inbound Bluesky-to-LogDate migration.
 *
 * Passwords and PLC confirmation tokens are forwarded once over HTTPS and never persisted or logged.
 */
class DefaultBlueskyMigrationRepository(
    private val apiClient: BlueskyMigrationApiClientContract,
    private val sessionStorage: SessionStorage,
    private val passkeyManager: PasskeyManager,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : BlueskyMigrationRepository {
    override suspend fun checkAvailability(): Result<BlueskyMigrationAvailability> {
        val statusResult = getStatus(migrationId = null)
        return statusResult.fold(
            onSuccess = { status -> Result.success(BlueskyMigrationAvailability.Available(status)) },
            onFailure = { error ->
                when ((error as? BlueskyMigrationException)?.failure) {
                    BlueskyMigrationFailure.UNAVAILABLE -> Result.success(BlueskyMigrationAvailability.Unavailable)
                    BlueskyMigrationFailure.NOT_FOUND -> Result.success(BlueskyMigrationAvailability.Available(null))
                    else -> Result.failure(error)
                }
            },
        )
    }

    override suspend fun getStatus(migrationId: String?): Result<BlueskyMigrationStatus> =
        runAuthorized("load Bluesky migration status") { token ->
            apiClient.getStatus(token, migrationId).getOrThrow().toDomain()
        }

    override suspend fun inspect(
        handle: String,
        sourcePdsUrl: String?,
        identifier: String?,
        password: String,
    ): Result<BlueskyMigrationInspection> =
        runAuthorized("inspect Atmosphere account") { token ->
            val trimmedHandle = handle.trim()
            val request =
                BlueskyMigrationInspectRequestDto(
                    handle = trimmedHandle,
                    sourcePdsUrl = sourcePdsUrl?.trim()?.takeIf(String::isNotEmpty),
                    // Default the sign-in identifier to the handle so callers only collect it when different.
                    identifier = identifier?.trim()?.takeIf(String::isNotEmpty) ?: trimmedHandle,
                    password = password,
                )
            apiClient.inspect(token, request).getOrThrow().toDomain()
        }

    override suspend fun stage(
        migrationId: String,
        mode: BlueskyMigrationMode,
    ): Result<BlueskyMigrationStageResult> =
        runAuthorized("stage Bluesky migration") { token ->
            val request =
                BlueskyMigrationStageRequestDto(
                    migrationId = migrationId,
                    mode = mode.toDto(),
                )
            apiClient.stage(token, request).getOrThrow().toDomain()
        }

    override suspend fun complete(
        migrationId: String,
        plcToken: String,
        passkey: PasskeyAuthenticationOptions,
    ): Result<BlueskyMigrationCompletion> =
        runAuthorized("complete Bluesky migration") { token ->
            val credentialJson =
                passkeyManager.authenticateWithPasskey(passkey).getOrElse { error ->
                    if (error is CancellationException) throw error
                    throw BlueskyMigrationException(
                        passkeyFailureFor(error),
                        "Passkey confirmation did not finish",
                        error,
                    )
                }
            val credential =
                try {
                    json.decodeFromString(PasskeyAuthenticationResponse.serializer(), credentialJson)
                } catch (error: Exception) {
                    throw BlueskyMigrationException(
                        BlueskyMigrationFailure.PASSKEY_FAILED,
                        "Could not read passkey confirmation response",
                        error,
                    )
                }
            val request =
                BlueskyMigrationCompleteRequestDto(
                    migrationId = migrationId,
                    plcToken = plcToken.trim(),
                    challenge = passkey.challenge,
                    credential = credential,
                )
            apiClient.complete(token, request).getOrThrow().toDomain()
        }

    private suspend fun <T> runAuthorized(
        operation: String,
        block: suspend (accessToken: String) -> T,
    ): Result<T> {
        val token =
            sessionStorage
                .getSession()
                ?.accessToken
                ?.takeIf(String::isNotBlank)
                ?: return Result.failure(BlueskyMigrationException(BlueskyMigrationFailure.SIGNED_OUT, "No active session"))
        return try {
            Result.success(block(token))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: BlueskyMigrationException) {
            Result.failure(error)
        } catch (error: BlueskyMigrationApiException) {
            val failure = mapApiFailure(error)
            if (failure != BlueskyMigrationFailure.UNAVAILABLE && failure != BlueskyMigrationFailure.NOT_FOUND) {
                Napier.w("Could not $operation (${error.errorCode}, status=${error.httpStatus})")
            }
            Result.failure(BlueskyMigrationException(failure, error.message ?: "Could not $operation", error))
        } catch (error: Exception) {
            Napier.w("Could not $operation", error)
            Result.failure(BlueskyMigrationException(BlueskyMigrationFailure.FAILED, "Could not $operation", error))
        }
    }

    private fun mapApiFailure(error: BlueskyMigrationApiException): BlueskyMigrationFailure =
        when {
            error.errorCode == "MIGRATION_UNAVAILABLE" || error.httpStatus == 501 -> {
                BlueskyMigrationFailure.UNAVAILABLE
            }

            error.errorCode == "MIGRATION_NOT_FOUND" || error.httpStatus == 404 -> {
                BlueskyMigrationFailure.NOT_FOUND
            }

            error.errorCode == "MIGRATION_QUOTA_EXCEEDED" || error.httpStatus == 413 -> {
                BlueskyMigrationFailure.QUOTA_EXCEEDED
            }

            error.errorCode == "MIGRATION_SOURCE_AUTH_FAILED" || error.httpStatus == 401 -> {
                BlueskyMigrationFailure.SOURCE_AUTH_FAILED
            }

            error.errorCode == "MIGRATION_CONFIRMATION_FAILED" || error.httpStatus == 403 -> {
                BlueskyMigrationFailure.CONFIRMATION_FAILED
            }

            error.httpStatus == 409 -> {
                BlueskyMigrationFailure.CONFLICT
            }

            error.httpStatus == 400 -> {
                BlueskyMigrationFailure.INVALID_REQUEST
            }

            error.errorCode == "NETWORK_ERROR" -> {
                BlueskyMigrationFailure.UNREACHABLE
            }

            else -> {
                BlueskyMigrationFailure.FAILED
            }
        }

    private fun passkeyFailureFor(error: Throwable): BlueskyMigrationFailure =
        when ((error as? PasskeyException)?.errorCode) {
            PasskeyErrorCodes.USER_CANCELLED -> BlueskyMigrationFailure.PASSKEY_CANCELLED
            PasskeyErrorCodes.NOT_SUPPORTED -> BlueskyMigrationFailure.PASSKEY_UNAVAILABLE
            else -> BlueskyMigrationFailure.PASSKEY_FAILED
        }
}

private fun BlueskyMigrationMode.toDto(): BlueskyMigrationModeDto =
    when (this) {
        BlueskyMigrationMode.IDENTITY_ONLY -> BlueskyMigrationModeDto.IDENTITY_ONLY
        BlueskyMigrationMode.FULL_REPO -> BlueskyMigrationModeDto.FULL_REPO
    }

private fun BlueskyMigrationModeDto.toDomain(): BlueskyMigrationMode =
    when (this) {
        BlueskyMigrationModeDto.IDENTITY_ONLY -> BlueskyMigrationMode.IDENTITY_ONLY
        BlueskyMigrationModeDto.FULL_REPO -> BlueskyMigrationMode.FULL_REPO
    }

private fun BlueskyMigrationPhaseDto.toDomain(): BlueskyMigrationPhase =
    when (this) {
        BlueskyMigrationPhaseDto.INSPECTED -> BlueskyMigrationPhase.INSPECTED
        BlueskyMigrationPhaseDto.STAGING -> BlueskyMigrationPhase.STAGING
        BlueskyMigrationPhaseDto.AWAITING_CONFIRMATION -> BlueskyMigrationPhase.AWAITING_CONFIRMATION
        BlueskyMigrationPhaseDto.UPDATING_DIRECTORY -> BlueskyMigrationPhase.UPDATING_DIRECTORY
        BlueskyMigrationPhaseDto.ACTIVATING -> BlueskyMigrationPhase.ACTIVATING
        BlueskyMigrationPhaseDto.COMPLETE -> BlueskyMigrationPhase.COMPLETE
        BlueskyMigrationPhaseDto.FAILED -> BlueskyMigrationPhase.FAILED
    }

private fun BlueskyMigrationInspectDataDto.toDomain(): BlueskyMigrationInspection =
    BlueskyMigrationInspection(
        migrationId = migrationId,
        did = did,
        handle = handle,
        sourcePdsUrl = sourcePdsUrl,
        recommendedMode = recommendedMode.toDomain(),
        maxRepoBytes = maxRepoBytes,
        estimatedRepoBytes = estimatedRepoBytes,
        blobCount = blobCount,
        repoActive = repoActive,
        repoRev = repoRev,
        currentRotationKeys = currentRotationKeys,
        currentPdsEndpoint = currentPdsEndpoint,
        phase = phase.toDomain(),
    )

private fun BlueskyMigrationStageDataDto.toDomain(): BlueskyMigrationStageResult =
    BlueskyMigrationStageResult(
        migrationId = migrationId,
        did = did,
        handle = handle,
        mode = mode.toDomain(),
        phase = phase.toDomain(),
        reservedSigningKey = reservedSigningKey,
        importedRecords = importedRecords,
        importedBlobs = importedBlobs,
        importedCollectionCounts = importedCollectionCounts,
        plcTokenRequested = plcTokenRequested,
        plannedCredentials =
            PlannedDidCredentials(
                rotationKeys = plannedCredentials.rotationKeys,
                alsoKnownAs = plannedCredentials.alsoKnownAs,
                verificationMethods = plannedCredentials.verificationMethods,
                services =
                    plannedCredentials.services.mapValues { (_, service) ->
                        BlueskyMigrationServiceEndpoint(type = service.type, endpoint = service.endpoint)
                    },
            ),
        passkey = passkey,
    )

private fun BlueskyMigrationCompleteDataDto.toDomain(): BlueskyMigrationCompletion =
    BlueskyMigrationCompletion(
        migrationId = migrationId,
        did = did,
        handle = handle,
        mode = mode.toDomain(),
        phase = phase.toDomain(),
        logdatePdsActivated = logdatePdsActivated,
        sourceDeactivated = sourceDeactivated,
        sourceDeactivationNote = sourceDeactivationNote,
        rotationKeys = rotationKeys,
        importedRecords = importedRecords,
        importedBlobs = importedBlobs,
        importedCollectionCounts = importedCollectionCounts,
    )

private fun BlueskyMigrationStatusDataDto.toDomain(): BlueskyMigrationStatus =
    BlueskyMigrationStatus(
        migrationId = migrationId,
        did = did,
        handle = handle,
        sourcePdsUrl = sourcePdsUrl,
        mode = mode.toDomain(),
        phase = phase.toDomain(),
        estimatedRepoBytes = estimatedRepoBytes,
        blobCount = blobCount,
        importedRecords = importedRecords,
        importedBlobs = importedBlobs,
        importedCollectionCounts = importedCollectionCounts,
        reservedSigningKey = reservedSigningKey,
        sourceDeactivated = sourceDeactivated,
        sourceDeactivationNote = sourceDeactivationNote,
        failureReason = failureReason,
        updatedAt = updatedAt,
    )
