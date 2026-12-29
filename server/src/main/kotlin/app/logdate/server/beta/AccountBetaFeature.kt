package app.logdate.server.beta

/**
 * Registered account-level beta feature keys stored in `account_beta_grants`.
 * All beta features default to OFF unless explicitly granted to an account.
 */
object AccountBetaFeature {
    const val ATPROTO_PLC_PUBLICATION = "atproto_plc_publication"
    const val ATPROTO_EXTERNAL_PDS = "atproto_external_pds"
    const val ATPROTO_SPACES_V2 = "atproto_spaces_v2"
    const val ATPROTO_ACCOUNT_MIGRATION = "atproto_account_migration"

    val WELL_KNOWN: Set<String> =
        setOf(
            ATPROTO_PLC_PUBLICATION,
            ATPROTO_EXTERNAL_PDS,
            ATPROTO_SPACES_V2,
            ATPROTO_ACCOUNT_MIGRATION,
        )

    private val KEY_PATTERN = Regex("^[a-z][a-z0-9_]{0,63}$")

    fun normalize(featureKey: String): String {
        val normalized = featureKey.trim().lowercase()
        require(KEY_PATTERN.matches(normalized)) { "Invalid beta feature key: $featureKey" }
        return normalized
    }
}
