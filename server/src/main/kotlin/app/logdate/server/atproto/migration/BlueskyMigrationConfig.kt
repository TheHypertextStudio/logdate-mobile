package app.logdate.server.atproto.migration

import app.logdate.server.config.RuntimeProfile

/**
 * Runtime switches and conservative quotas for inbound AT Protocol PDS account migration.
 *
 * Disabled globally by default so end users never see migration or external PDS flows until an
 * operator enables the switch and explicitly grants `atproto_account_migration` beta access.
 */
data class BlueskyMigrationConfig(
    val enabled: Boolean = false,
    val maxRepoBytes: Long = DEFAULT_MAX_REPO_BYTES,
    val allowLoopbackSourcePds: Boolean = false,
    val maxSessions: Int = DEFAULT_MAX_SESSIONS,
) {
    init {
        require(maxRepoBytes > 0L) { "maxRepoBytes must be positive" }
        require(maxSessions > 0) { "maxSessions must be positive" }
    }

    companion object {
        const val ENABLED_ENV_VAR: String = "LOGDATE_ATPROTO_MIGRATION_ENABLED"
        const val MAX_REPO_BYTES_ENV_VAR: String = "LOGDATE_MIGRATION_MAX_REPO_BYTES"
        const val ALLOW_LOOPBACK_ENV_VAR: String = "LOGDATE_MIGRATION_ALLOW_LOOPBACK_SOURCE_PDS"
        const val DEFAULT_MAX_REPO_BYTES: Long = 50L * 1024L * 1024L
        const val DEFAULT_MAX_SESSIONS: Int = 1_024

        fun fromEnvironment(
            readEnv: (String) -> String? = System::getenv,
            profile: RuntimeProfile = RuntimeProfile.fromEnvironment(readEnv),
        ): BlueskyMigrationConfig {
            val enabled = readEnv(ENABLED_ENV_VAR)?.trim()?.equals("true", ignoreCase = true) == true
            val maxRepoBytes =
                readEnv(MAX_REPO_BYTES_ENV_VAR)
                    ?.trim()
                    ?.takeIf(String::isNotEmpty)
                    ?.toLongOrNull()
                    ?.also { require(it > 0L) { "$MAX_REPO_BYTES_ENV_VAR must be positive" } }
                    ?: DEFAULT_MAX_REPO_BYTES
            val allowLoopback =
                !profile.isProduction &&
                    readEnv(ALLOW_LOOPBACK_ENV_VAR)?.trim()?.equals("true", ignoreCase = true) == true
            return BlueskyMigrationConfig(
                enabled = enabled,
                maxRepoBytes = maxRepoBytes,
                allowLoopbackSourcePds = allowLoopback,
            )
        }
    }
}
