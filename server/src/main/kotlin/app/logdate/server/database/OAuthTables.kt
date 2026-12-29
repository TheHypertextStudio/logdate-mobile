package app.logdate.server.database

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object OAuthAuthorizationRequestsTable : Table("oauth_authorization_requests") {
    val requestUri = varchar("request_uri", 255)
    val clientId = text("client_id")
    val clientName = varchar("client_name", 255)
    val clientLogoUri = text("client_logo_uri").nullable()
    val redirectUri = text("redirect_uri")
    val scope = text("scope")
    val state = text("state").nullable()
    val loginHint = text("login_hint").nullable()
    val codeChallenge = text("code_challenge")
    val dpopKeyThumbprint = varchar("dpop_key_thumbprint", 255)
    val clientAuthKeyId = text("client_auth_key_id").nullable()
    val clientAuthKeyThumbprint = varchar("client_auth_key_thumbprint", 255).nullable()
    val expiresAt = timestamp("expires_at")

    override val primaryKey = PrimaryKey(requestUri)
}

object OAuthAuthorizationCodesTable : Table("oauth_authorization_codes") {
    val code = varchar("code", 255)
    val clientId = text("client_id")
    val clientName = varchar("client_name", 255).nullable()
    val clientLogoUri = text("client_logo_uri").nullable()
    val redirectUri = text("redirect_uri")
    val subjectDid = varchar("subject_did", 255)
    val subjectHandle = varchar("subject_handle", 255)
    val scope = text("scope")
    val codeChallenge = text("code_challenge")
    val dpopKeyThumbprint = varchar("dpop_key_thumbprint", 255)
    val clientAuthKeyId = text("client_auth_key_id").nullable()
    val clientAuthKeyThumbprint = varchar("client_auth_key_thumbprint", 255).nullable()
    val expiresAt = timestamp("expires_at")
    val grantedAt = timestamp("granted_at")

    override val primaryKey = PrimaryKey(code)
}

object OAuthSigningKeysTable : Table("oauth_signing_keys") {
    val slot = varchar("slot", 32)
    val keyId = varchar("key_id", 255)
    val privateKeyEncrypted = text("private_key_encrypted")
    val publicKeySpki = text("public_key_spki")
    val createdAt = timestamp("created_at")
    val retireAfter = timestamp("retire_after").nullable()

    override val primaryKey = PrimaryKey(slot)
}

/** Single-use OAuth values (DPoP proof IDs, PKCE challenges), by SHA-256, until they could no longer be accepted. */
object OAuthUsedValuesTable : Table("oauth_used_values") {
    val valueHash = varchar("value_hash", 64)
    val expiresAt = timestamp("expires_at")

    override val primaryKey = PrimaryKey(valueHash)

    init {
        index("idx_oauth_used_values_expires_at", false, expiresAt)
    }
}

/** When each account last had all of its OAuth grants revoked; grants approved at or before it are dead. */
object OAuthSubjectRevocationsTable : Table("oauth_subject_revocations") {
    val subjectDid = varchar("subject_did", 255)
    val revokedAt = timestamp("revoked_at")

    override val primaryKey = PrimaryKey(subjectDid)
}

object OAuthRefreshTokensTable : Table("oauth_refresh_tokens") {
    val token = varchar("token", 255)
    val clientId = text("client_id")
    val clientName = varchar("client_name", 255).nullable()
    val clientLogoUri = text("client_logo_uri").nullable()
    val subjectDid = varchar("subject_did", 255)
    val scope = text("scope")
    val dpopKeyThumbprint = varchar("dpop_key_thumbprint", 255)
    val clientAuthKeyId = text("client_auth_key_id").nullable()
    val clientAuthKeyThumbprint = varchar("client_auth_key_thumbprint", 255).nullable()
    val expiresAt = timestamp("expires_at")
    val revokedAt = timestamp("revoked_at").nullable()
    val grantedAt = timestamp("granted_at")

    override val primaryKey = PrimaryKey(token)

    init {
        index("idx_oauth_refresh_tokens_subject", false, subjectDid)
    }
}
