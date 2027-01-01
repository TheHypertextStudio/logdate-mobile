package app.logdate.server.oauth

import kotlinx.serialization.Serializable
import studio.hypertext.atproto.crypto.EcCurve
import java.net.URI

internal const val MAX_CLIENT_LOGO_URI_LENGTH = 2048

/**
 * Minimal AT Protocol OAuth client metadata document.
 */
@Serializable
data class OAuthClientMetadata(
    val client_id: String,
    val redirect_uris: List<String>,
    val grant_types: List<String> = listOf("authorization_code", "refresh_token"),
    val response_types: List<String> = listOf("code"),
    val scope: String? = null,
    val application_type: String? = null,
    val token_endpoint_auth_method: String = "none",
    val token_endpoint_auth_signing_alg: String? = null,
    val dpop_bound_access_tokens: Boolean = true,
    val client_name: String? = null,
    val logo_uri: String? = null,
    val jwks: OAuthClientJwkSet? = null,
    val jwks_uri: String? = null,
) {
    /**
     * Returns `true` when [redirectUri] is listed in this metadata document.
     */
    fun supportsRedirect(redirectUri: String): Boolean = redirect_uris.any { it == redirectUri }

    /**
     * Returns the declared scope tokens in canonical order.
     */
    fun scopeSet(): Set<String> =
        scope
            .orEmpty()
            .split(' ')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()
}

@Serializable
data class OAuthClientJwkSet(
    val keys: List<OAuthClientJwk>,
)

@Serializable
data class OAuthClientJwk(
    val kty: String,
    val crv: String,
    val x: String,
    val y: String,
    val kid: String? = null,
    val alg: String? = null,
    val use: String? = null,
)

data class AuthenticatedOAuthClient(
    val metadata: OAuthClientMetadata,
    val clientKeyId: String?,
    val clientKeyThumbprint: String?,
)

/**
 * Validates an optional OAuth client `logo_uri`.
 *
 * Only HTTPS URLs with a non-blank host, no userinfo, no control or whitespace characters, and
 * length at most [MAX_CLIENT_LOGO_URI_LENGTH] are accepted; everything else degrades to `null` so
 * optional branding metadata never fails an OAuth authorization flow.
 */
internal fun sanitizeClientLogoUri(value: String?): String? {
    val trimmed = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
    if (trimmed.length > MAX_CLIENT_LOGO_URI_LENGTH) return null
    if (trimmed.any { it.isISOControl() || it.isWhitespace() }) return null
    val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    if (uri.host.isNullOrBlank()) return null
    if (uri.rawUserInfo != null || uri.userInfo != null) return null
    return trimmed
}

internal fun OAuthClientMetadata.validated(expectedClientId: String): OAuthClientMetadata {
    if (client_id != expectedClientId) {
        throw OAuthInvalidClientException("Client metadata client_id must match the resolved client_id URL")
    }
    if (redirect_uris.isEmpty()) {
        throw OAuthInvalidClientException("Client metadata must declare at least one redirect_uri")
    }
    if ("code" !in response_types) {
        throw OAuthInvalidClientException("Client metadata must support response_type=code")
    }
    if ("authorization_code" !in grant_types) {
        throw OAuthInvalidClientException("Client metadata must support the authorization_code grant")
    }
    if ("refresh_token" !in grant_types) {
        throw OAuthInvalidClientException("Client metadata must support the refresh_token grant")
    }
    if (!dpop_bound_access_tokens) {
        throw OAuthInvalidClientException("Client metadata must require DPoP-bound access tokens")
    }
    when (token_endpoint_auth_method) {
        "none" -> {
            if (jwks != null || !jwks_uri.isNullOrBlank()) {
                throw OAuthInvalidClientException("Public clients must not declare confidential-client keys")
            }
        }

        "private_key_jwt" -> {
            val hasInlineJwks = jwks != null
            val hasRemoteJwks = !jwks_uri.isNullOrBlank()
            if (hasInlineJwks == hasRemoteJwks) {
                throw OAuthInvalidClientException("Confidential clients must declare exactly one of jwks or jwks_uri")
            }
            if (
                (token_endpoint_auth_signing_alg ?: EcCurve.P256.jwsAlgorithm) !in
                setOf(EcCurve.P256.jwsAlgorithm, EcCurve.K256.jwsAlgorithm)
            ) {
                throw OAuthInvalidClientException("Only token_endpoint_auth_signing_alg=ES256 or ES256K is supported")
            }
        }

        else -> {
            throw OAuthInvalidClientException("Unsupported token_endpoint_auth_method=$token_endpoint_auth_method")
        }
    }
    return copy(
        redirect_uris = redirect_uris.map(String::trim),
        grant_types = grant_types.map(String::trim),
        response_types = response_types.map(String::trim),
        scope = scope?.trim()?.takeIf(String::isNotEmpty),
        application_type = application_type?.trim()?.takeIf(String::isNotEmpty),
        token_endpoint_auth_signing_alg = token_endpoint_auth_signing_alg?.trim()?.takeIf(String::isNotEmpty),
        client_name = client_name?.trim()?.takeIf(String::isNotEmpty),
        logo_uri = sanitizeClientLogoUri(logo_uri),
        jwks_uri = jwks_uri?.trim()?.takeIf(String::isNotEmpty),
    )
}
