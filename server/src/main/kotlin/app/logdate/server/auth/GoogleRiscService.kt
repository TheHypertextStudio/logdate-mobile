@file:OptIn(kotlin.uuid.ExperimentalUuidApi::class)

package app.logdate.server.auth

import app.logdate.server.crypto.sha256Hex
import app.logdate.server.devices.DeviceSessionRepository
import app.logdate.server.oauth.OAuthGrantRevoker
import io.github.aakira.napier.Napier
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlin.uuid.toJavaUuid

/**
 * Processes verified Google Cross-Account Protection (RISC) events according to the
 * Hypertext Studio Google RISC standard (`docs/reference/google-risc.md`).
 */
class GoogleRiscService(
    private val tokenVerifier: GoogleRiscTokenVerifier,
    private val riscRepository: GoogleRiscRepository,
    private val accountIdentityRepository: AccountIdentityRepository,
    private val accountRepository: AccountRepository,
    private val deviceSessionRepository: DeviceSessionRepository,
    private val oauthGrantRevoker: OAuthGrantRevoker? = null,
    private val dedupTtl: Duration = 30.days,
    private val clock: () -> Instant = { Clock.System.now() },
) {
    fun isConfigured(): Boolean = tokenVerifier.isConfigured()

    suspend fun handleToken(rawToken: String) {
        val verified = tokenVerifier.verify(rawToken)
        val now = clock()
        val claimed =
            riscRepository.claimEvent(
                jti = verified.jti,
                eventTypes = verified.events.map { it.eventType },
                receivedAt = now,
                expiresAt = now + dedupTtl,
            )
        if (!claimed) {
            return
        }

        for (event in verified.events) {
            when (event) {
                is GoogleRiscEvent.SessionsRevoked -> {
                    revokeAllForGoogleSub(event.googleSub, now)
                }

                is GoogleRiscEvent.TokensRevoked -> {
                    revokeAllForGoogleSub(event.googleSub, now)
                }

                is GoogleRiscEvent.TokenRevoked -> {
                    // LogDate verifies Google ID tokens on sign-in and does not store Google OAuth refresh tokens.
                    Napier.i("Google RISC token-revoked received (jti=${verified.jti}, alg=${event.tokenIdentifierAlg})")
                }

                is GoogleRiscEvent.AccountDisabled -> {
                    riscRepository.setGoogleSignInDisabled(
                        googleSub = event.googleSub,
                        disabled = true,
                        reason = event.reason,
                        now = now,
                    )
                    if (event.reason == "hijacking" || event.reason == null) {
                        revokeAllForGoogleSub(event.googleSub, now)
                    } else {
                        Napier.w(
                            "Google RISC account-disabled received for subjectHash=${sha256Hex(event.googleSub)} reason=${event.reason}",
                        )
                    }
                }

                is GoogleRiscEvent.AccountEnabled -> {
                    riscRepository.setGoogleSignInDisabled(
                        googleSub = event.googleSub,
                        disabled = false,
                        reason = null,
                        now = now,
                    )
                }

                is GoogleRiscEvent.AccountCredentialChangeRequired -> {
                    Napier.w("Google RISC credential-change-required received for subjectHash=${sha256Hex(event.googleSub)}")
                    revokeAllForGoogleSub(event.googleSub, now)
                }

                is GoogleRiscEvent.Verification -> {
                    Napier.i("Google RISC verification received (jti=${verified.jti}, state=${event.state})")
                }

                is GoogleRiscEvent.Unknown -> {
                    Napier.i("Ignoring unsupported Google RISC event type ${event.eventType}")
                }
            }
        }
    }

    private suspend fun revokeAllForGoogleSub(
        googleSub: String,
        now: Instant,
    ) {
        val identity = accountIdentityRepository.findByProviderSubject(IdentityProvider.GOOGLE, googleSub) ?: return
        val accountId = identity.accountId
        riscRepository.revokeSessionsBefore(accountId, now)

        val nowMs = now.toEpochMilliseconds()
        val javaAccountId = accountId.toJavaUuid()
        deviceSessionRepository.listActive(javaAccountId, nowMs).forEach { session ->
            deviceSessionRepository.revoke(javaAccountId, session.id, nowMs)
        }

        val did = accountRepository.findById(accountId)?.did
        if (did != null) {
            oauthGrantRevoker?.revokeAllForSubject(did)
        }
    }
}
