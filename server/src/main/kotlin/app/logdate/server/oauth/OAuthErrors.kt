package app.logdate.server.oauth

import io.ktor.http.HttpStatusCode

/**
 * Base failure for OAuth request handling.
 */
sealed class OAuthException(
    val status: HttpStatusCode,
    val error: String,
    override val message: String,
) : IllegalArgumentException(message)

/**
 * Raised when a caller submits malformed OAuth request parameters.
 */
class OAuthInvalidRequestException(
    message: String,
) : OAuthException(HttpStatusCode.BadRequest, "invalid_request", message)

/**
 * Raised when the remote OAuth client metadata document is invalid.
 */
class OAuthInvalidClientException(
    message: String,
) : OAuthException(HttpStatusCode.BadRequest, "invalid_client", message)

/**
 * Raised when an authorization code or refresh token is invalid.
 */
class OAuthInvalidGrantException(
    message: String,
) : OAuthException(HttpStatusCode.BadRequest, "invalid_grant", message)

/**
 * Raised when a caller uses an unsupported OAuth grant type.
 */
class OAuthUnsupportedGrantTypeException(
    message: String,
) : OAuthException(HttpStatusCode.BadRequest, "unsupported_grant_type", message)

/**
 * Raised when a DPoP proof is malformed or does not match the request.
 */
class OAuthInvalidDpopProofException(
    message: String,
) : OAuthException(HttpStatusCode.BadRequest, "invalid_dpop_proof", message)

/**
 * Raised when the person on the authorization page could not be signed in, or signed in as an
 * account the request was not for. [message] is shown on the page, so it is written for them.
 */
class OAuthAccessDeniedException(
    message: String,
    status: HttpStatusCode = HttpStatusCode.Unauthorized,
) : OAuthException(status, "access_denied", message)

/**
 * Raised when a person tries to authorize a third-party Atmosphere app before opting into a
 * public `did:plc` identity in LogDate Account Settings.
 */
class OAuthIdentityNotPublicException(
    message: String =
        "Your LogDate identity isn't published for other apps yet. Open LogDate Account Settings to opt in to a public " +
            "Atmosphere identity (did:plc). Your handle, DID, and public signing key become publicly visible; your journal " +
            "entries, media, and drafts stay encrypted in your Personal Space.",
    status: HttpStatusCode = HttpStatusCode.Forbidden,
) : OAuthException(status, "identity_not_public", message)

/**
 * Raised when the server requires the client to retry with the current DPoP nonce.
 */
class OAuthUseDpopNonceException(
    val nonce: String,
) : OAuthException(HttpStatusCode.BadRequest, "use_dpop_nonce", "The DPoP proof must include the current server nonce")
