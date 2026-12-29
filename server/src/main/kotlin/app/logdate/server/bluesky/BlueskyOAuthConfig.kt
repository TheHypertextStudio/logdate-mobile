package app.logdate.server.bluesky

import kotlinx.serialization.json.Json
import studio.hypertext.atproto.crypto.EcCurve
import studio.hypertext.atproto.crypto.EcKeySupport
import studio.hypertext.atproto.oauth.client.JsonWebKeySet
import studio.hypertext.atproto.oauth.client.JvmOAuthCrypto
import studio.hypertext.atproto.oauth.client.OAuthClientConfig
import studio.hypertext.atproto.oauth.client.OAuthClientKey
import java.net.URI
import java.util.Base64

/** Explicit server-owned client configuration; disabled until provisioned for its environment. */
internal object BlueskyOAuthConfig {
    const val DEFAULT_SCOPE: String = "atproto"
    const val SCOPES_ENV: String = "BLUESKY_OAUTH_SCOPES"
    const val EXTERNAL_PDS_ENABLED_ENV: String = "LOGDATE_EXTERNAL_PDS_ENABLED"
    const val LOGDATE_AUTH_FULL_SCOPE: String = "include:app.logdate.authFull"

    private val DNS_HOSTNAME =
        Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$")

    private val READ_ONLY_APPVIEW_RPC =
        Regex(
            "^rpc:app\\.bsky\\.[a-z][a-z0-9]*\\.(?:get|list|search)[A-Z][A-Za-z0-9]*" +
                "\\?aud=(?:\\*|did:[a-z]+:[A-Za-z0-9._:%-]+(?:#[A-Za-z0-9._-]+)?)$",
        )

    private val SITE_STANDARD_REPO =
        Regex("^repo:site\\.standard\\.(?:\\*|[a-z][a-zA-Z0-9]*)$")

    fun fromEnvironment(readEnv: (String) -> String? = System::getenv): OAuthClientConfig? {
        when (readEnv("LOGDATE_BLUESKY_SIGN_IN_ENABLED")?.trim()?.lowercase()) {
            null, "", "false" -> return null
            "true" -> Unit
            else -> throw IllegalArgumentException("LOGDATE_BLUESKY_SIGN_IN_ENABLED must be true or false")
        }
        requirePrivateJournalServices(readEnv)
        val databaseUrl = readEnv("DATABASE_URL").orEmpty()
        require(
            listOf("jdbc:postgresql://", "postgresql://", "postgres://").any(databaseUrl::startsWith) ||
                !readEnv("INSTANCE_CONNECTION_NAME").isNullOrBlank(),
        ) {
            "Bluesky sign-in requires shared PostgreSQL storage"
        }
        val encryptionKey = readEnv("ATPROTO_SIGNING_KEY_KEK")
        require(!encryptionKey.isNullOrBlank() && encryptionKey.length >= 32) {
            "Bluesky sign-in requires an explicit encryption key of at least 32 characters"
        }
        val origin = requirePublicOrigin(readEnv)
        val externalPdsEnabled = readBooleanFlag(readEnv, EXTERNAL_PDS_ENABLED_ENV)
        val scope = resolveScopes(readEnv(SCOPES_ENV), externalPdsEnabled)
        val keys = parseClientKeys(readEnv)
        return OAuthClientConfig(
            clientId = "$origin/oauth/client-metadata.json",
            redirectUris = listOf("$origin/oauth/bluesky/callback"),
            keys = keys,
            scope = scope,
            clientName = "LogDate",
            clientUri = origin,
        )
    }

    private fun requirePublicOrigin(readEnv: (String) -> String?): String {
        val origin = readEnv("LOGDATE_PUBLIC_ORIGIN").orEmpty().removeSuffix("/")
        val uri =
            try {
                URI(origin)
            } catch (_: Exception) {
                throw IllegalArgumentException("Bluesky sign-in requires a valid public origin")
            }
        val host = uri.host?.lowercase()
        require(
            uri.scheme == "https" &&
                host != null &&
                host.length <= 253 &&
                DNS_HOSTNAME.matches(host) &&
                uri.rawUserInfo == null &&
                uri.port == -1 &&
                uri.rawPath.isNullOrEmpty() &&
                uri.rawQuery == null &&
                uri.rawFragment == null,
        ) { "Bluesky sign-in requires an HTTPS origin with a valid DNS hostname and without credentials, port or path" }
        return origin
    }

    private fun parseClientKeys(readEnv: (String) -> String?): List<OAuthClientKey> =
        try {
            val encoded = requireNotNull(readEnv("BLUESKY_OAUTH_CLIENT_JWKS"))
            require(encoded.length <= 65_536)
            val parsed = Json.decodeFromString<JsonWebKeySet>(encoded)
            require(parsed.keys.size in 1..10)
            parsed.keys.map(::OAuthClientKey).also { keys ->
                require(keys.map { it.kid }.distinct().size == keys.size)
                keys.forEach(::validateKeyPair)
            }
        } catch (_: Exception) {
            // JSON errors may contain the secret value. Do not retain the original exception.
            throw IllegalArgumentException("BLUESKY_OAUTH_CLIENT_JWKS must contain provisioned private ES256 client keys")
        }

    internal fun resolveScopes(
        rawScopes: String?,
        externalPdsEnabled: Boolean,
    ): String {
        val tokens =
            rawScopes
                ?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.split(Regex("\\s+"))
                ?.filter(String::isNotBlank)
                ?: return DEFAULT_SCOPE
        val unique = tokens.distinct()
        require(DEFAULT_SCOPE in unique) { "$SCOPES_ENV must include the atproto scope" }
        for (token in unique) {
            when {
                token == DEFAULT_SCOPE -> {}

                READ_ONLY_APPVIEW_RPC.matches(token) -> {}

                SITE_STANDARD_REPO.matches(token) -> {}

                token == LOGDATE_AUTH_FULL_SCOPE -> {
                    require(externalPdsEnabled) {
                        "$LOGDATE_AUTH_FULL_SCOPE requires $EXTERNAL_PDS_ENABLED_ENV=true"
                    }
                }

                token.startsWith("repo:app.bsky.") -> {
                    throw IllegalArgumentException("Bluesky write scopes ($token) are not permitted")
                }

                else -> {
                    throw IllegalArgumentException("Unsupported OAuth scope: $token")
                }
            }
        }
        return unique.joinToString(" ")
    }

    private fun readBooleanFlag(
        readEnv: (String) -> String?,
        name: String,
    ): Boolean =
        when (readEnv(name)?.trim()?.lowercase()) {
            null, "", "false" -> false
            "true" -> true
            else -> throw IllegalArgumentException("$name must be true or false")
        }

    private fun requirePrivateJournalServices(readEnv: (String) -> String?) {
        require(
            readEnv("LOGDATE_ENCRYPTED_ACCOUNT_KEYS_ENABLED") == "true" &&
                readEnv("LOGDATE_PERSONAL_SPACE_ENABLED") == "true",
        ) {
            "Bluesky sign-in requires encrypted account keys and personal-space storage"
        }
    }

    private fun validateKeyPair(key: OAuthClientKey) {
        val jwk = key.privateJwk

        fun coordinate(encoded: String): ByteArray {
            require(encoded.matches(Regex("[A-Za-z0-9_-]{43}")))
            return Base64.getUrlDecoder().decode(encoded).also { require(it.size == 32) }
        }
        coordinate(requireNotNull(jwk.d))
        val publicKey = EcKeySupport.decodePublicKeyFromJwk(EcCurve.P256, coordinate(jwk.x), coordinate(jwk.y))
        val payload = "logdate:bluesky-client-key-validation".encodeToByteArray()
        val signature = JvmOAuthCrypto.signEs256(jwk, payload)
        require(EcKeySupport.verifySha256(publicKey, EcCurve.P256, payload, signature))
    }
}
