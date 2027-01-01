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
import kotlin.uuid.toJavaUuid

enum class SecurityEventDispatchResult {
    ACCEPTED,
    UNKNOWN_PROVIDER,
    NOT_CONFIGURED,
}

/**
 * Provider-agnostic RFC 8417/8935 security-event processor implementing
 * `TheHypertextStudio/product-standards` (`docs/reference/security-events.md`).
 */
class SecurityEventService(
    private val verifiersByProvider: Map<String, SecurityEventTokenVerifier>,
    private val securityEventRepository: SecurityEventRepository,
    private val accountIdentityRepository: AccountIdentityRepository,
    private val accountRepository: AccountRepository,
    private val deviceSessionRepository: DeviceSessionRepository,
    private val oauthGrantRevoker: OAuthGrantRevoker? = null,
    private val dedupTtl: Duration = 30.days,
    private val clock: () -> Instant = { Clock.System.now() },
) {
    suspend fun handleToken(
        providerId: String,
        rawToken: String,
    ): SecurityEventDispatchResult {
        val verifier = verifiersByProvider[providerId] ?: return SecurityEventDispatchResult.UNKNOWN_PROVIDER
        if (!verifier.isConfigured()) return SecurityEventDispatchResult.NOT_CONFIGURED

        val verified = verifier.verify(rawToken)
        val now = clock()
        val claimed =
            securityEventRepository.claimEvent(
                providerId = verified.providerId,
                jti = verified.jti,
                eventTypes = verified.events.map { it.eventType },
                receivedAt = now,
                expiresAt = now + dedupTtl,
            )
        if (!claimed) return SecurityEventDispatchResult.ACCEPTED

        val identityProvider = verifier.profile.identityProvider
        for (event in verified.events) {
            dispatchEvent(verified.providerId, identityProvider, verified.jti, event, now)
        }
        return SecurityEventDispatchResult.ACCEPTED
    }

    private suspend fun dispatchEvent(
        providerId: String,
        identityProvider: IdentityProvider?,
        jti: String,
        event: SecurityEvent,
        now: Instant,
    ) {
        when (event) {
            is SecurityEvent.SessionsRevoked -> {
                revokeAllForSubject(identityProvider, event.subject, now)
            }

            is SecurityEvent.TokensRevoked -> {
                revokeAllForSubject(identityProvider, event.subject, now)
            }

            is SecurityEvent.TokenRevoked -> {
                Napier.i("Security event token-revoked received (provider=$providerId, jti=$jti, alg=${event.tokenIdentifierAlg})")
            }

            is SecurityEvent.AccountDisabled -> {
                handleAccountDisabled(providerId, identityProvider, event, now)
            }

            is SecurityEvent.AccountEnabled -> {
                securityEventRepository.setProviderIdentityDisabled(providerId, event.subject, false, null, now)
            }

            is SecurityEvent.CredentialChangeRequired -> {
                Napier.w("Security event credential-change-required (provider=$providerId, subjectHash=${sha256Hex(event.subject)})")
                revokeAllForSubject(identityProvider, event.subject, now)
            }

            is SecurityEvent.Verification -> {
                Napier.i("Security event verification received (provider=$providerId, jti=$jti, state=${event.state})")
            }

            is SecurityEvent.Unknown -> {
                Napier.i("Ignoring unsupported security event type ${event.eventType} for provider=$providerId")
            }
        }
    }

    private suspend fun handleAccountDisabled(
        providerId: String,
        identityProvider: IdentityProvider?,
        event: SecurityEvent.AccountDisabled,
        now: Instant,
    ) {
        securityEventRepository.setProviderIdentityDisabled(providerId, event.subject, true, event.reason, now)
        if (event.reason == "hijacking" || event.reason == null) {
            revokeAllForSubject(identityProvider, event.subject, now)
        } else {
            Napier.w(
                "Security event account-disabled (provider=$providerId, subjectHash=${sha256Hex(event.subject)}, reason=${event.reason})",
            )
        }
    }

    private suspend fun revokeAllForSubject(
        identityProvider: IdentityProvider?,
        providerSubject: String,
        now: Instant,
    ) {
        if (identityProvider == null) return
        val identity = accountIdentityRepository.findByProviderSubject(identityProvider, providerSubject) ?: return
        val accountId = identity.accountId
        securityEventRepository.revokeSessionsBefore(accountId, now)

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
