package app.logdate.server.oauth

import app.logdate.server.crypto.sha256
import java.net.URLEncoder
import java.security.SecureRandom
import java.util.Base64
import kotlin.time.Clock

private const val OAUTH_TOKEN_BYTES = 32

internal fun AuthenticatedOAuthClient.requireBinding(
    keyId: String?,
    keyThumbprint: String?,
) {
    if (clientKeyId != keyId || clientKeyThumbprint != keyThumbprint) {
        throw OAuthInvalidGrantException("Client authentication did not match the original grant")
    }
}

internal suspend fun OAuthRuntimeStateRepository.requireValidRequest(
    requestUri: String,
    clock: Clock,
): StoredAuthorizationRequest {
    val stored = findAuthorizationRequest(requestUri) ?: throw OAuthInvalidRequestException("request_uri is invalid or expired")
    if (clock.now() >= stored.expiresAt) {
        deleteAuthorizationRequest(requestUri)
        throw OAuthInvalidRequestException("request_uri is invalid or expired")
    }
    return stored
}

/**
 * Removes [requestUri] so it can be decided once. Two decisions racing for the same request
 * cannot both succeed: only the one that actually removed it continues.
 */
internal suspend fun OAuthRuntimeStateRepository.claimAuthorizationRequest(requestUri: String) {
    if (!deleteAuthorizationRequest(requestUri)) {
        throw OAuthInvalidRequestException("request_uri is invalid or expired")
    }
}

internal fun pkceChallenge(codeVerifier: String): String {
    if (codeVerifier.isBlank()) {
        throw OAuthInvalidGrantException("code_verifier is required")
    }
    val digest = sha256(codeVerifier)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
}

/**
 * The key a code or refresh token is stored under: its SHA-256, base64url-encoded. The value
 * itself is only ever given to the client, so a copy of the database holds nothing that can be
 * redeemed.
 */
internal fun oauthStorageKey(secret: String): String =
    Base64
        .getUrlEncoder()
        .withoutPadding()
        .encodeToString(sha256(secret))

internal fun randomOAuthToken(secureRandom: SecureRandom): String {
    val bytes = ByteArray(OAUTH_TOKEN_BYTES)
    secureRandom.nextBytes(bytes)
    return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

/**
 * Revokes the OAuth grants an account has given to apps. Removing a passkey and deleting the
 * account call it, so apps lose access when the account's own sign-in changes.
 */
fun interface OAuthGrantRevoker {
    suspend fun revokeAllForSubject(subjectDid: String): Int
}

/**
 * Returns `true` when an authorization request's [loginHint] names the account with
 * [subjectDid] and [subjectHandle], or when there is no hint.
 */
internal fun loginHintMatches(
    loginHint: String?,
    subjectDid: String,
    subjectHandle: String,
): Boolean {
    val hint = loginHint?.trim()?.removePrefix("@")?.lowercase() ?: return true
    return hint == subjectHandle.lowercase() || hint == subjectDid.lowercase()
}

internal fun appendQuery(
    redirectUri: String,
    parameters: Map<String, String>,
): String {
    val separator = if ('?' in redirectUri) '&' else '?'
    return buildString {
        append(redirectUri)
        append(separator)
        append(parameters.entries.joinToString("&") { (key, value) -> "${key.urlEncode()}=${value.urlEncode()}" })
    }
}

private fun String.urlEncode(): String = URLEncoder.encode(this, Charsets.UTF_8.name())
