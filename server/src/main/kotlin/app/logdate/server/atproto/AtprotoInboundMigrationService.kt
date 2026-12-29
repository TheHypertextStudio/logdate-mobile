@file:OptIn(ExperimentalUuidApi::class)

package app.logdate.server.atproto

import app.logdate.server.auth.Account
import app.logdate.server.auth.AccountRepository
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.SigningKeyService
import app.logdate.shared.model.AccountIdentityKind
import app.logdate.shared.model.AccountStorageMode
import studio.hypertext.atproto.crypto.Multikey
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.pds.CreateAccountRequest
import studio.hypertext.atproto.pds.SessionResponse
import studio.hypertext.atproto.syntax.Handle
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Handles standard ATProto inbound `com.atproto.server.createAccount` migrations authenticated
 * with a `#atproto`-signed service-auth JWT.
 *
 * Password-only signup is never handled here. Newly imported accounts start in the deactivated
 * PDS migration state (`AtprotoMigrationStateStore.deactivate`) while keeping `Account.isActive`
 * true so owner APIs remain usable during `importRepo` -> `uploadBlob` -> `activateAccount`.
 */
class AtprotoInboundMigrationService(
    private val enabled: Boolean,
    private val serviceAuthVerifier: AtprotoServiceAuthVerifier,
    private val accountRepository: AccountRepository,
    private val identityService: AtprotoIdentityService,
    private val signingKeyService: SigningKeyService,
    private val migrationStateStore: AtprotoMigrationStateStore,
    private val sessionTokenService: AtprotoSessionTokenService,
    private val newAccountStorageMode: AccountStorageMode = AccountStorageMode.LEGACY,
    private val clock: Clock = Clock.System,
) {
    val isEnabled: Boolean get() = enabled

    sealed interface Result {
        data class Created(
            val session: SessionResponse,
        ) : Result

        data class Rejected(
            val statusCode: Int,
            val error: String,
            val message: String,
        ) : Result
    }

    suspend fun createDeactivatedAccount(
        request: CreateAccountRequest,
        bearerToken: String,
    ): Result {
        val validated = validateCreateRequest(request)
        if (validated is Result.Rejected) return validated
        val input = validated as ValidatedCreateInput
        val verification =
            serviceAuthVerifier.verify(
                token = bearerToken,
                expectedIssuer = input.did,
                expectedAudience = identityService.config.serverDid,
                expectedMethod = AtprotoServiceAuthVerifier.CREATE_ACCOUNT_METHOD,
            )
        if (verification.isFailure) {
            return Result.Rejected(
                statusCode = 400,
                error = "InvalidRequest",
                message = verification.exceptionOrNull()?.message ?: "Invalid service-auth token.",
            )
        }
        return provisionDeactivatedAccount(input, request.email)
    }

    private data class ValidatedCreateInput(
        val did: AtprotoDid,
        val handle: String,
        val recoveryDidKey: String?,
    )

    private fun validateCreateRequest(request: CreateAccountRequest): Any {
        val rawDid =
            request.did?.trim()?.takeIf(String::isNotEmpty)
                ?: return Result.Rejected(400, "InvalidRequest", "DID is required for inbound account migration.")
        val did =
            AtprotoDid.parse(rawDid).getOrNull()
                ?: return Result.Rejected(400, "InvalidRequest", "Invalid DID syntax.")
        val handle =
            Handle
                .parse(
                    request.handle
                        .trim()
                        .trim('.')
                        .lowercase(),
                ).getOrNull()
                ?.normalized
                ?: return Result.Rejected(400, "InvalidRequest", "Invalid handle syntax.")
        val recoveryDidKey =
            request.recoveryKey?.trim()?.takeIf(String::isNotEmpty)?.let { raw ->
                canonicalRecoveryDidKey(raw)
                    ?: return Result.Rejected(400, "InvalidRequest", "Invalid recoveryKey did:key.")
            }
        return ValidatedCreateInput(did = did, handle = handle, recoveryDidKey = recoveryDidKey)
    }

    private suspend fun provisionDeactivatedAccount(
        input: ValidatedCreateInput,
        email: String?,
    ): Result {
        if (accountRepository.findByDid(input.did.toString()) != null) {
            return Result.Rejected(409, "InvalidRequest", "An account with that DID already exists.")
        }
        if (accountRepository.findByHandle(input.handle) != null) {
            return Result.Rejected(409, "InvalidRequest", "An account with that handle already exists.")
        }
        val accountId = Uuid.random()
        val preparedKey = signingKeyService.prepareKey(accountId)
        val handleLabel = input.handle.substringBefore('.')
        val account =
            Account(
                id = accountId,
                username = uniqueInternalUsername(handleLabel),
                displayName = handleLabel,
                did = input.did.toString(),
                handle = input.handle,
                signingKeyPublic = preparedKey.publicKeyMultibase,
                plcRecoveryDidKey = input.recoveryDidKey,
                email = email?.trim()?.takeIf(String::isNotEmpty),
                emailVerified = false,
                createdAt = clock.now(),
                isActive = true,
                storageMode = newAccountStorageMode,
                identityKind = AccountIdentityKind.HOSTED,
            )
        if (!accountRepository.create(account)) {
            return Result.Rejected(409, "InvalidRequest", "An account with that DID or handle already exists.")
        }
        signingKeyService.activatePreparedKey(accountId, preparedKey)
        migrationStateStore.deactivate(accountId, now = clock.now())
        val issued = sessionTokenService.createSession(account)
        return Result.Created(
            SessionResponse(
                accessJwt = issued.accessJwt,
                refreshJwt = issued.refreshJwt,
                handle = input.handle,
                did = input.did,
                didDoc = identityService.documentFor(account),
                email = account.email,
                emailConfirmed = false,
                emailAuthFactor = false,
                active = false,
                status = "deactivated",
            ),
        )
    }

    private suspend fun uniqueInternalUsername(baseLabel: String): String {
        val sanitized =
            baseLabel
                .lowercase()
                .replace(NON_USERNAME_CHARS, "-")
                .trim('-')
                .ifBlank { "migrated" }
        if (!accountRepository.usernameExists(sanitized)) return sanitized
        val suffix =
            Uuid
                .random()
                .toString()
                .substring(0, 8)
                .lowercase()
        return "$sanitized-$suffix"
    }

    private fun canonicalRecoveryDidKey(value: String): String? {
        if (!value.startsWith("did:key:")) return null
        val multikey = value.removePrefix("did:key:")
        if (multikey.isBlank()) return null
        return runCatching {
            Multikey.decode(multikey)
            "did:key:$multikey"
        }.getOrNull()
    }

    private companion object {
        private val NON_USERNAME_CHARS = Regex("[^a-z0-9-]")
    }
}
