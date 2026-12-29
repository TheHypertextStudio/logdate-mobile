package app.logdate.server.oauth

import app.logdate.lexicon.LogDateLexicons
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.lexicon.LexiconPermission
import studio.hypertext.atproto.lexicon.LexiconPermissionSet
import studio.hypertext.atproto.lexicon.LexiconRegistry
import studio.hypertext.atproto.syntax.Nsid
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Actions allowed by AT Protocol `repo:` OAuth permissions.
 */
enum class OAuthRepoAction(
    val wireValue: String,
) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    ;

    companion object {
        val all: Set<OAuthRepoAction> = setOf(CREATE, UPDATE, DELETE)

        fun parse(raw: String): OAuthRepoAction? = entries.firstOrNull { it.wireValue == raw.trim().lowercase() }
    }
}

/**
 * Resolves `include:<nsid>` scopes against AT Protocol `permission-set` Lexicon documents.
 */
fun interface OAuthPermissionSetResolver {
    suspend fun resolve(nsid: Nsid): LexiconPermissionSet?

    companion object {
        /**
         * Resolves permission sets bundled in [registry], including `app.logdate.authFull` and
         * `app.logdate.authShare`.
         */
        fun bundled(registry: LexiconRegistry = LogDateLexicons.registry): OAuthPermissionSetResolver =
            OAuthPermissionSetResolver { nsid ->
                registry
                    .document(nsid)
                    ?.definitions
                    ?.get("main")
                    ?.permissionSet
            }

        internal fun bundledSync(
            nsid: Nsid,
            registry: LexiconRegistry = LogDateLexicons.registry,
        ): LexiconPermissionSet? =
            registry
                .document(nsid)
                ?.definitions
                ?.get("main")
                ?.permissionSet
    }
}

/**
 * Parsed AT Protocol OAuth scope permission.
 */
sealed interface OAuthPermission {
    /** Canonical serialized representation of this permission. */
    val canonical: String

    data object Atproto : OAuthPermission {
        override val canonical: String = OAuthScopes.ATPROTO
    }

    data object TransitionGeneric : OAuthPermission {
        override val canonical: String = OAuthScopes.TRANSITION_GENERIC
    }

    data object TransitionChatBsky : OAuthPermission {
        override val canonical: String = OAuthScopes.TRANSITION_CHAT_BSKY
    }

    data class Repo(
        val collection: String,
        val actions: Set<OAuthRepoAction>,
    ) : OAuthPermission {
        override val canonical: String
            get() =
                if (actions == OAuthRepoAction.all) {
                    "repo:$collection"
                } else {
                    val query =
                        OAuthRepoAction.entries
                            .filter { it in actions }
                            .joinToString("&") { "action=${it.wireValue}" }
                    "repo:$collection?$query"
                }
    }

    data class Rpc(
        val lxm: String,
        val audience: String,
    ) : OAuthPermission {
        override val canonical: String
            get() = "rpc:$lxm?aud=${encodeScopeQuery(audience)}"
    }

    data class Blob(
        val accept: String,
    ) : OAuthPermission {
        override val canonical: String
            get() = "blob:$accept"
    }

    data class Account(
        val attr: String,
        val action: String? = null,
    ) : OAuthPermission {
        override val canonical: String
            get() = if (action == null) "account:$attr" else "account:$attr?action=$action"
    }

    data class Include(
        val nsid: Nsid,
        val audience: String? = null,
    ) : OAuthPermission {
        override val canonical: String
            get() = if (audience == null) "include:${nsid.value}" else "include:${nsid.value}?aud=${encodeScopeQuery(audience)}"
    }
}

private fun encodeScopeQuery(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

/**
 * The OAuth scopes this server parses, validates, grants, and enforces.
 *
 * `atproto` confirms which account signed in and nothing more. Granular AT Protocol scopes
 * (`repo:`, `rpc:`, `blob:`, `account:`, `include:`) and transition scopes (`transition:generic`,
 * `transition:chat.bsky`) are validated and preserved in canonical form. Unknown scopes and
 * unresolvable `include:` scopes are dropped at PAR so a token's `scope` only lists what this
 * server recognizes and enforces.
 *
 * `studio.hypertext.logdate.*` and `app.logdate.*` collections remain permanently blocked from
 * third-party OAuth tokens regardless of scope.
 */
object OAuthScopes {
    const val ATPROTO = "atproto"
    const val TRANSITION_GENERIC = "transition:generic"
    const val TRANSITION_CHAT_BSKY = "transition:chat.bsky"

    /** Static top-level scopes advertised in discovery metadata. */
    val supported: List<String> = listOf(ATPROTO, TRANSITION_GENERIC)

    /** Splits a space-separated scope string into its distinct tokens. */
    fun parse(scope: String): Set<String> =
        scope
            .trim()
            .split(' ')
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()

    /** Parses a single scope token into a structured [OAuthPermission], or `null` if invalid/unsupported. */
    fun parsePermission(token: String): OAuthPermission? {
        val trimmed = token.trim()
        return when {
            trimmed == ATPROTO -> OAuthPermission.Atproto
            trimmed == TRANSITION_GENERIC -> OAuthPermission.TransitionGeneric
            trimmed == TRANSITION_CHAT_BSKY -> OAuthPermission.TransitionChatBsky
            trimmed.startsWith("repo:") -> parseRepo(trimmed.removePrefix("repo:"))
            trimmed.startsWith("rpc:") -> parseRpc(trimmed.removePrefix("rpc:"))
            trimmed.startsWith("blob:") -> parseBlob(trimmed.removePrefix("blob:"))
            trimmed.startsWith("account:") -> parseAccount(trimmed.removePrefix("account:"))
            trimmed.startsWith("include:") -> parseInclude(trimmed.removePrefix("include:"))
            else -> null
        }
    }

    /** Keeps only supported scopes in [requested] using bundled permission sets, in canonical order. */
    fun granted(requested: Set<String>): List<String> = grantedInternal(requested) { nsid -> OAuthPermissionSetResolver.bundledSync(nsid) }

    /** Keeps only supported scopes in [requested], resolving `include:` via [permissionSetResolver]. */
    suspend fun granted(
        requested: Set<String>,
        permissionSetResolver: OAuthPermissionSetResolver,
    ): List<String> {
        val parsed = requested.mapNotNull(::parsePermission)
        val valid = mutableListOf<OAuthPermission>()
        for (permission in parsed) {
            if (permission is OAuthPermission.Include) {
                if (permissionSetResolver.resolve(permission.nsid) != null) {
                    valid += permission
                }
            } else {
                valid += permission
            }
        }
        return orderCanonical(valid)
    }

    /**
     * Expands [scopes] into effective permissions using bundled permission sets.
     */
    fun expand(scopes: Set<String>): List<OAuthPermission> = expandInternal(scopes) { nsid -> OAuthPermissionSetResolver.bundledSync(nsid) }

    /**
     * Expands [scopes] into effective permissions using [permissionSetResolver].
     */
    suspend fun expand(
        scopes: Set<String>,
        permissionSetResolver: OAuthPermissionSetResolver,
    ): List<OAuthPermission> {
        val result = mutableListOf<OAuthPermission>()
        for (raw in scopes) {
            val permission = parsePermission(raw) ?: continue
            result += permission
            if (permission is OAuthPermission.Include) {
                val set = permissionSetResolver.resolve(permission.nsid) ?: continue
                result += expandPermissionSet(set, permission.audience)
            }
        }
        return result
    }

    /**
     * Returns `true` when [scopes] grants read access to the repository in general.
     */
    fun canUseRepository(scopes: Set<String>): Boolean =
        expand(scopes).any { it == OAuthPermission.TransitionGeneric || it is OAuthPermission.Repo }

    /**
     * Returns `true` when [scopes] authorizes reading [collection] (subject to privacy checks).
     */
    fun allowsRepoRead(
        scopes: Set<String>,
        collection: String,
    ): Boolean {
        val canonical = canonical(collection) ?: return false
        if (isNeverOpen(canonical)) return false
        return expand(scopes).any { permission ->
            permission == OAuthPermission.TransitionGeneric ||
                (permission is OAuthPermission.Repo && (permission.collection == "*" || permission.collection == canonical))
        }
    }

    /**
     * Returns `true` when [scopes] authorizes [action] on [collection] (subject to privacy checks).
     */
    fun allowsRepoWrite(
        scopes: Set<String>,
        collection: String,
        action: OAuthRepoAction,
    ): Boolean {
        val canonical = canonical(collection) ?: return false
        if (isNeverOpen(canonical)) return false
        return expand(scopes).any { permission ->
            permission == OAuthPermission.TransitionGeneric ||
                (
                    permission is OAuthPermission.Repo &&
                        (permission.collection == "*" || permission.collection == canonical) &&
                        action in permission.actions
                )
        }
    }

    /**
     * Returns `true` when [scopes] authorizes uploading a blob with [contentType].
     */
    fun allowsBlob(
        scopes: Set<String>,
        contentType: String,
    ): Boolean {
        val normalizedMime =
            contentType
                .substringBefore(';')
                .trim()
                .lowercase()
                .ifBlank { "application/octet-stream" }
        return expand(scopes).any { permission ->
            permission == OAuthPermission.TransitionGeneric ||
                (permission is OAuthPermission.Blob && mimeMatches(permission.accept, normalizedMime))
        }
    }

    /**
     * Returns `true` when [scopes] authorizes invoking remote RPC [lxm] against [audience].
     */
    fun allowsRpc(
        scopes: Set<String>,
        lxm: String,
        audience: String,
    ): Boolean {
        val canonicalLxm = canonical(lxm) ?: return false
        if (isNeverOpen(canonicalLxm)) return false
        val normalizedAud = audience.trim()
        return expand(scopes).any { permission ->
            when (permission) {
                OAuthPermission.TransitionGeneric -> {
                    !canonicalLxm.startsWith("chat.bsky.")
                }

                OAuthPermission.TransitionChatBsky -> {
                    canonicalLxm.startsWith("chat.bsky.")
                }

                is OAuthPermission.Rpc -> {
                    (permission.lxm == "*" || permission.lxm == canonicalLxm) &&
                        (permission.audience == "*" || permission.audience == normalizedAud)
                }

                else -> {
                    false
                }
            }
        }
    }

    /**
     * Returns `true` when [scopes] authorizes accessing account attribute [attr] with optional [action].
     */
    fun allowsAccount(
        scopes: Set<String>,
        attr: String,
        action: String? = null,
    ): Boolean {
        val normalizedAttr = attr.trim().lowercase()
        val normalizedAction = action?.trim()?.lowercase()
        return expand(scopes).any { permission ->
            permission is OAuthPermission.Account &&
                permission.attr == normalizedAttr &&
                (normalizedAction == null || permission.action == "manage" || permission.action == normalizedAction)
        }
    }

    /**
     * Returns `true` when [collection] is reserved LogDate data that third-party OAuth apps may
     * never read or write regardless of scope.
     */
    fun isNeverOpen(collection: String): Boolean {
        val canonical = canonical(collection) ?: return true
        return NEVER_OPEN.any(canonical::startsWith)
    }

    /**
     * Returns plain-language summaries of the granted permissions in [scope] for the consent page.
     */
    fun describeForConsent(scope: String): List<String> {
        val permissions = parse(scope).mapNotNull(::parsePermission)
        val lines = mutableListOf<String>()
        for (permission in permissions) {
            when (permission) {
                OAuthPermission.Atproto -> {
                    // Base identity scope needs no extra consent bullet.
                }

                OAuthPermission.TransitionGeneric -> {
                    lines += "Read and write non-private records in your repository (your private LogDate journal stays locked)."
                }

                OAuthPermission.TransitionChatBsky -> {
                    lines += "Access your Bluesky direct messages."
                }

                is OAuthPermission.Repo -> {
                    val actionText =
                        OAuthRepoAction.entries
                            .filter { it in permission.actions }
                            .joinToString(", ") { it.wireValue }
                    val target = if (permission.collection == "*") "all non-private collections" else permission.collection
                    lines += "Access records in $target ($actionText)."
                }

                is OAuthPermission.Rpc -> {
                    val target = if (permission.lxm == "*") "remote methods" else permission.lxm
                    lines += "Call $target on ${permission.audience}."
                }

                is OAuthPermission.Blob -> {
                    lines += "Upload files (${permission.accept})."
                }

                is OAuthPermission.Account -> {
                    val verb = if (permission.action == "manage") "Manage" else "Read"
                    lines += "$verb your account ${permission.attr}."
                }

                is OAuthPermission.Include -> {
                    val set = OAuthPermissionSetResolver.bundledSync(permission.nsid)
                    val title = set?.title?.takeIf(String::isNotBlank) ?: permission.nsid.value
                    val detail = set?.detail?.takeIf(String::isNotBlank)
                    lines += if (detail != null) "$title: $detail" else "Use permissions from $title."
                }
            }
        }
        return lines.distinct()
    }

    /**
     * Collections, in canonical NSID form, that apps signed in through OAuth may read and write on
     * legacy accounts.
     *
     * None are open on legacy accounts. Accounts in `PERSONAL_SPACE_V1` with a verified public
     * identity (`public_identity_did == did`) may authorize third-party apps for non-private
     * collections. LogDate journal data (`studio.hypertext.logdate.*` and `app.logdate.*`) is
     * permanently blocked regardless of storage mode or scope.
     */
    val collectionsOpenToApps: Set<String> = emptySet()

    /**
     * Returns `true` when [collection] is open to apps signed in through OAuth. The name is
     * compared in canonical NSID form, so a differently cased authority cannot slip past the list.
     */
    fun isOpenToApps(
        collection: String,
        open: Set<String> = collectionsOpenToApps,
    ): Boolean {
        val canonical = canonical(collection) ?: return false
        return canonical in open
    }

    /**
     * Returns [collections] in canonical form after checking that none is LogDate journal data.
     * Opening a `studio.hypertext.logdate` or `app.logdate` collection to apps is refused.
     */
    fun requireOpenable(collections: Set<String>): Set<String> =
        collections
            .map { collection ->
                val canonical = requireNotNull(canonical(collection)) { "$collection is not a valid NSID" }
                require(NEVER_OPEN.none(canonical::startsWith)) { "$canonical holds LogDate journal data and cannot be opened to apps" }
                canonical
            }.toSet()

    private fun grantedInternal(
        requested: Set<String>,
        resolveSet: (Nsid) -> LexiconPermissionSet?,
    ): List<String> {
        val valid =
            requested.mapNotNull(::parsePermission).filter { permission ->
                if (permission is OAuthPermission.Include) resolveSet(permission.nsid) != null else true
            }
        return orderCanonical(valid)
    }

    private fun expandInternal(
        scopes: Set<String>,
        resolveSet: (Nsid) -> LexiconPermissionSet?,
    ): List<OAuthPermission> {
        val result = mutableListOf<OAuthPermission>()
        for (raw in scopes) {
            val permission = parsePermission(raw) ?: continue
            result += permission
            if (permission is OAuthPermission.Include) {
                val set = resolveSet(permission.nsid) ?: continue
                result += expandPermissionSet(set, permission.audience)
            }
        }
        return result
    }

    private fun expandPermissionSet(
        set: LexiconPermissionSet,
        inheritedAudience: String?,
    ): List<OAuthPermission> {
        val permissions = set.permissions ?: return emptyList()
        val expanded = mutableListOf<OAuthPermission>()
        for (entry in permissions) {
            when (entry.resource) {
                "repo" -> expandRepoEntry(entry, expanded)
                "rpc" -> expandRpcEntry(entry, inheritedAudience, expanded)
            }
        }
        return expanded
    }

    private fun expandRepoEntry(
        entry: LexiconPermission,
        into: MutableList<OAuthPermission>,
    ) {
        val actions =
            entry
                .values("action")
                .mapNotNull(OAuthRepoAction::parse)
                .toSet()
                .ifEmpty { OAuthRepoAction.all }
        entry.values("collection").forEach { rawCollection ->
            val target = if (rawCollection == "*") "*" else canonical(rawCollection) ?: return@forEach
            into += OAuthPermission.Repo(collection = target, actions = actions)
        }
    }

    private fun expandRpcEntry(
        entry: LexiconPermission,
        inheritedAudience: String?,
        into: MutableList<OAuthPermission>,
    ) {
        val aud =
            entry.string("aud")
                ?: inheritedAudience.takeIf { entry.boolean("inheritAud") == true }
                ?: return
        entry.values("lxm").forEach { rawLxm ->
            val target = if (rawLxm == "*") "*" else canonical(rawLxm) ?: return@forEach
            into += OAuthPermission.Rpc(lxm = target, audience = aud)
        }
    }

    private fun orderCanonical(permissions: List<OAuthPermission>): List<String> {
        val distinct = permissions.map(OAuthPermission::canonical).distinct()
        val ordered = mutableListOf<String>()
        supported.filterTo(ordered) { it in distinct }
        if (TRANSITION_CHAT_BSKY in distinct && TRANSITION_CHAT_BSKY !in ordered) {
            ordered += TRANSITION_CHAT_BSKY
        }
        distinct.filterNot { it in ordered }.sorted().forEach(ordered::add)
        return ordered
    }

    private fun parseRepo(rest: String): OAuthPermission.Repo? {
        val (target, params) = splitTargetAndQuery(rest) ?: return null
        val collection = if (target == "*") "*" else canonical(target) ?: return null
        val actionValues = params["action"]
        val actions =
            if (actionValues.isNullOrEmpty()) {
                OAuthRepoAction.all
            } else {
                val parsed = actionValues.map { OAuthRepoAction.parse(it) ?: return null }.toSet()
                if (parsed.isEmpty()) return null else parsed
            }
        if (params.keys.any { it != "action" }) return null
        return OAuthPermission.Repo(collection = collection, actions = actions)
    }

    private fun parseRpc(rest: String): OAuthPermission.Rpc? {
        val (target, params) = splitTargetAndQuery(rest) ?: return null
        val lxm = if (target == "*") "*" else canonical(target) ?: return null
        val aud = params["aud"]?.singleOrNull()?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (params.keys.any { it != "aud" }) return null
        if (aud != "*" && !isValidServiceDid(aud)) return null
        if (lxm == "*" && aud == "*") return null
        return OAuthPermission.Rpc(lxm = lxm, audience = aud)
    }

    private fun parseBlob(rest: String): OAuthPermission.Blob? {
        if ('?' in rest) return null
        val normalized = rest.trim().lowercase()
        val accept = if (normalized == "*") "*/*" else normalized
        if (!MIME_PATTERN.matches(accept)) return null
        return OAuthPermission.Blob(accept = accept)
    }

    private fun parseAccount(rest: String): OAuthPermission.Account? {
        val (target, params) = splitTargetAndQuery(rest) ?: return null
        val attr = target.lowercase()
        if (attr !in ALLOWED_ACCOUNT_ATTRS) return null
        if (params.keys.any { it != "action" }) return null
        val action =
            params["action"]?.singleOrNull()?.trim()?.lowercase()?.also {
                if (it != "read" && it != "manage") return null
            }
        if ((params["action"]?.size ?: 0) > 1) return null
        return OAuthPermission.Account(attr = attr, action = action)
    }

    private fun parseInclude(rest: String): OAuthPermission.Include? {
        val (target, params) = splitTargetAndQuery(rest) ?: return null
        val nsid = Nsid.parse(target).getOrNull() ?: return null
        if (params.keys.any { it != "aud" }) return null
        val aud =
            params["aud"]?.singleOrNull()?.trim()?.takeIf(String::isNotEmpty)?.also {
                if (!isValidServiceDid(it)) return null
            }
        if ((params["aud"]?.size ?: 0) > 1) return null
        return OAuthPermission.Include(nsid = nsid, audience = aud)
    }

    private fun splitTargetAndQuery(rest: String): Pair<String, Map<String, List<String>>>? {
        val queryStart = rest.indexOf('?')
        val target = (if (queryStart < 0) rest else rest.substring(0, queryStart)).trim()
        if (target.isEmpty()) return null
        if (queryStart < 0) return target to emptyMap()
        val query = rest.substring(queryStart + 1)
        if (query.isEmpty()) return null
        val params = linkedMapOf<String, MutableList<String>>()
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            if (eq <= 0) return null
            val key = decodeQuery(pair.substring(0, eq))
            val value = decodeQuery(pair.substring(eq + 1))
            if (key.isEmpty() || value.isEmpty()) return null
            params.getOrPut(key) { mutableListOf() }.add(value)
        }
        return target to params
    }

    private fun isValidServiceDid(value: String): Boolean {
        val didPart = value.substringBefore('#')
        return AtprotoDid.parse(didPart).isSuccess
    }

    private fun mimeMatches(
        pattern: String,
        mime: String,
    ): Boolean {
        if (pattern == "*/*" || pattern == mime) return true
        val patternParts = pattern.split('/', limit = 2)
        val mimeParts = mime.split('/', limit = 2)
        if (patternParts.size != 2 || mimeParts.size != 2) return false
        return patternParts[1] == "*" && patternParts[0] == mimeParts[0]
    }

    private fun canonical(collection: String): String? = Nsid.parse(collection.trim()).getOrNull()?.value

    private fun decodeQuery(value: String): String = URLDecoder.decode(value, StandardCharsets.UTF_8.name())

    private fun encodeQuery(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private val ALLOWED_ACCOUNT_ATTRS = setOf("email", "repo", "status")
    private val MIME_PATTERN = Regex("""^(\*|[a-z0-9!#$&^_.+-]+)/(\*|[a-z0-9!#$&^_.+-]+)$""")
    private val NEVER_OPEN = listOf("studio.hypertext.logdate.", "app.logdate.")
}
