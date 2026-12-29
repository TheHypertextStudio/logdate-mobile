package app.logdate.server.oauth

import app.logdate.server.bluesky.forbiddenDomain
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.identity.DidDocument
import studio.hypertext.atproto.lexicon.LexiconParser
import studio.hypertext.atproto.lexicon.LexiconPermissionSet
import studio.hypertext.atproto.lexicon.LexiconType
import studio.hypertext.atproto.oauth.client.JvmOAuthHttp
import studio.hypertext.atproto.oauth.client.bodyAsTextCapped
import studio.hypertext.atproto.oauth.client.protocolHttpClient
import studio.hypertext.atproto.syntax.Handle
import studio.hypertext.atproto.syntax.Nsid
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Hashtable
import java.util.concurrent.ConcurrentHashMap
import javax.naming.Context
import javax.naming.directory.DirContext
import javax.naming.directory.InitialDirContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Looks up DNS TXT records for `_lexicon.<authority>` resolution.
 */
fun interface LexiconTxtLookup {
    suspend fun records(name: String): List<String>
}

/**
 * JNDI-backed `_lexicon.<authority>` TXT lookup with strict timeouts and bounded answer sizes.
 */
class JndiLexiconTxtLookup(
    private val timeoutMillis: Long = DEFAULT_DNS_TIMEOUT_MILLIS,
    private val contexts: () -> DirContext = ::defaultLexiconDnsContext,
) : LexiconTxtLookup {
    init {
        require(timeoutMillis in 1..MAX_DNS_TIMEOUT_MILLIS)
    }

    override suspend fun records(name: String): List<String> {
        require(name.startsWith(LEXICON_TXT_PREFIX) && name.length <= MAX_DNS_NAME_LENGTH)
        val authority = name.removePrefix(LEXICON_TXT_PREFIX)
        require(Handle.parse(authority).isSuccess && !forbiddenDomain(authority))
        return withTimeoutOrNull(timeoutMillis) {
            runInterruptible(Dispatchers.IO) {
                val context = contexts()
                try {
                    val attribute =
                        context.getAttributes("$name.", arrayOf("TXT")).get("TXT")
                            ?: return@runInterruptible emptyList()
                    require(attribute.size() <= MAX_TXT_RECORDS)
                    val values = attribute.all
                    try {
                        buildList {
                            var totalBytes = 0
                            while (values.hasMore()) {
                                val value = values.next() as? String ?: throw IllegalArgumentException("Invalid TXT record")
                                totalBytes += value.length
                                require(value.length <= MAX_TXT_VALUE_LENGTH && totalBytes <= MAX_TXT_TOTAL_BYTES)
                                add(decodeTxtValue(value))
                            }
                        }
                    } finally {
                        values.close()
                    }
                } finally {
                    context.close()
                }
            }
        } ?: emptyList()
    }

    private fun decodeTxtValue(value: String): String =
        buildString {
            var offset = 0
            while (offset < value.length) {
                when {
                    value[offset] == ' ' -> {
                        offset++
                    }

                    value[offset] == '"' -> {
                        offset++
                        var closed = false
                        while (offset < value.length) {
                            when (val next = value[offset++]) {
                                '"' -> {
                                    closed = true
                                    break
                                }

                                '\\' -> {
                                    require(offset < value.length && value[offset] in "\\\"")
                                    append(value[offset++])
                                }

                                else -> {
                                    append(next)
                                }
                            }
                        }
                        require(closed && (offset == value.length || value[offset] == ' '))
                    }

                    else -> {
                        while (offset < value.length && value[offset] != ' ') {
                            require(value[offset] !in "\\\"")
                            append(value[offset++])
                        }
                    }
                }
            }
        }

    private companion object {
        const val DEFAULT_DNS_TIMEOUT_MILLIS = 3_000L
        const val MAX_DNS_TIMEOUT_MILLIS = 5_000L
        const val MAX_DNS_NAME_LENGTH = 253
        const val MAX_TXT_RECORDS = 32
        const val MAX_TXT_VALUE_LENGTH = 1_024
        const val MAX_TXT_TOTAL_BYTES = 16_384
        const val LEXICON_TXT_PREFIX = "_lexicon."
    }
}

private fun defaultLexiconDnsContext(): DirContext =
    InitialDirContext(
        Hashtable<String, String>().apply {
            put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory")
            put(Context.PROVIDER_URL, "dns:")
            put(Context.OBJECT_FACTORIES, "")
            put("com.sun.jndi.dns.timeout.initial", "1000")
            put("com.sun.jndi.dns.timeout.retries", "1")
        },
    )

/**
 * Resolves `include:<nsid>` scopes by checking [fallback] first and then performing SSRF-hardened
 * AT Protocol Lexicon discovery:
 *
 * 1. `_lexicon.<authority>` DNS TXT lookup (`did=...`)
 * 2. DID document fetch (`did:plc` via [plcDirectoryUrl], `did:web` via `.well-known/did.json`)
 * 3. `#atproto_pds` service endpoint `com.atproto.repo.getRecord` for `com.atproto.lexicon.schema`
 *
 * Every outbound fetch requires HTTPS, disables redirects, enforces strict timeouts and body size
 * limits, and validates hosts against [hostValidator] (defaulting to [JvmOAuthHttp.isPublicAddress]
 * and [forbiddenDomain]). Results are cached in a bounded TTL cache with shorter negative caching.
 */
class RemoteOAuthPermissionSetResolver(
    httpClient: HttpClient,
    private val txtLookup: LexiconTxtLookup = JndiLexiconTxtLookup(),
    private val fallback: OAuthPermissionSetResolver = OAuthPermissionSetResolver.bundled(),
    private val plcDirectoryUrl: String = DEFAULT_PLC_DIRECTORY_URL,
    private val hostValidator: suspend (String) -> Boolean = ::defaultPublicHostValidator,
    private val clock: Clock = Clock.System,
    private val positiveCacheTtl: Duration = 10.minutes,
    private val negativeCacheTtl: Duration = 1.minutes,
    private val maxCacheEntries: Int = DEFAULT_MAX_CACHE_ENTRIES,
    private val maxCacheBytes: Int = DEFAULT_MAX_CACHE_BYTES,
    private val maxResponseBytes: Long = DEFAULT_MAX_RESPONSE_BYTES,
    private val requestTimeout: Duration = DEFAULT_REQUEST_TIMEOUT,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val lexiconParser: LexiconParser = LexiconParser,
) : OAuthPermissionSetResolver {
    private val client = protocolHttpClient(httpClient)
    private val cacheLock = Any()
    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val normalizedPlcBase = plcDirectoryUrl.trim().removeSuffix("/")

    internal fun cachedEntryCount(): Int = cache.size

    internal fun cachedByteCount(): Int = synchronized(cacheLock) { cache.values.sumOf(CacheEntry::estimatedBytes) }

    override suspend fun resolve(nsid: Nsid): LexiconPermissionSet? {
        fallback.resolve(nsid)?.let { return it }

        val key = nsid.value
        val cached = cache[key]
        if (cached != null && clock.now() < cached.expiresAt) {
            return cached.permissionSet
        }

        val resolved =
            try {
                fetchRemotePermissionSet(nsid)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Napier.w("Failed to resolve remote permission set ${nsid.value}: ${failure.message}")
                null
            }

        remember(key, resolved)
        return resolved
    }

    private suspend fun fetchRemotePermissionSet(nsid: Nsid): LexiconPermissionSet? {
        val authority = lexiconAuthorityDomain(nsid) ?: return null
        if (forbiddenDomain(authority)) return null

        val did = resolveAuthorityDid(authority) ?: return null
        val didDocument = fetchDidDocument(did) ?: return null
        val pdsEndpoint = extractPdsEndpoint(didDocument) ?: return null
        val recordUrl = buildGetRecordUrl(pdsEndpoint, did, nsid) ?: return null
        val recordJson = fetchHttpsJson(recordUrl) ?: return null
        val valueObject =
            runCatching { json.parseToJsonElement(recordJson).jsonObject["value"]?.jsonObject }
                .getOrNull()
                ?: return null
        return parseAndValidatePermissionSet(valueObject, nsid)
    }

    private suspend fun resolveAuthorityDid(authority: String): AtprotoDid? {
        val txtName = "_lexicon.$authority"
        if (txtName.length > MAX_DNS_NAME_LENGTH) return null
        val records = txtLookup.records(txtName)
        val dids =
            records
                .map(String::trim)
                .filter { it.startsWith("did=") }
                .mapNotNull { AtprotoDid.parse(it.removePrefix("did=").trim()).getOrNull() }
                .filter { it.method == "plc" || it.method == "web" }
                .distinct()
        return dids.singleOrNull()
    }

    private suspend fun fetchDidDocument(did: AtprotoDid): DidDocument? {
        val url =
            when (did.method) {
                "plc" -> "$normalizedPlcBase/${encodeSegment(did.toString())}"
                "web" -> didWebDocumentUrl(did) ?: return null
                else -> return null
            }
        val text = fetchHttpsJson(url) ?: return null
        val document = runCatching { json.decodeFromString<DidDocument>(text) }.getOrNull() ?: return null
        return document.takeIf { it.id == did }
    }

    private fun didWebDocumentUrl(did: AtprotoDid): String? {
        val host =
            did
                .toString()
                .removePrefix("did:web:")
                .trim()
                .lowercase()
        if (host.isEmpty() || ':' in host || '/' in host || '?' in host || '#' in host) return null
        if (Handle.parse(host).isFailure || forbiddenDomain(host)) return null
        return "https://$host/.well-known/did.json"
    }

    private fun extractPdsEndpoint(document: DidDocument): String? {
        val service =
            document.service.firstOrNull {
                it.type == "AtprotoPersonalDataServer" && (it.id == "#atproto_pds" || it.id.endsWith("#atproto_pds"))
            } ?: return null
        val raw = service.serviceEndpoint.trim().removeSuffix("/")
        val uri = parseSafeHttpsUri(raw) ?: return null
        if (!uri.rawQuery.isNullOrEmpty() || !uri.rawFragment.isNullOrEmpty()) return null
        val portPart = if (uri.port == -1 || uri.port == DEFAULT_HTTPS_PORT) "" else ":${uri.port}"
        return "https://${uri.host.lowercase()}$portPart"
    }

    private fun buildGetRecordUrl(
        pdsEndpoint: String,
        did: AtprotoDid,
        nsid: Nsid,
    ): String? {
        parseSafeHttpsUri(pdsEndpoint) ?: return null
        val repo = encodeQueryParam(did.toString())
        val collection = encodeQueryParam(LEXICON_SCHEMA_COLLECTION)
        val rkey = encodeQueryParam(nsid.value)
        return "$pdsEndpoint/xrpc/com.atproto.repo.getRecord?repo=$repo&collection=$collection&rkey=$rkey"
    }

    private suspend fun fetchHttpsJson(url: String): String? {
        val uri = parseSafeHttpsUri(url) ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (forbiddenDomain(host)) return null
        if (!hostValidator(host)) return null
        return withTimeoutOrNull(requestTimeout) {
            val response = client.get(url)
            if (response.status != HttpStatusCode.OK) return@withTimeoutOrNull null
            response.bodyAsTextCapped(maxResponseBytes)
        }
    }

    private fun parseSafeHttpsUri(raw: String): URI? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() != "https") return null
        if (uri.rawUserInfo != null) return null
        val host = uri.host?.lowercase()?.takeIf(String::isNotBlank) ?: return null
        if (uri.port != -1 && uri.port != DEFAULT_HTTPS_PORT) return null
        if (isIpLiteral(host)) {
            val parsed = runCatching { InetAddress.getByName(host.removePrefix("[").removeSuffix("]")) }.getOrNull() ?: return null
            if (!JvmOAuthHttp.isPublicAddress(parsed)) return null
        }
        if (forbiddenDomain(host)) return null
        return uri
    }

    private fun parseAndValidatePermissionSet(
        value: JsonObject,
        expectedNsid: Nsid,
    ): LexiconPermissionSet? {
        val document = runCatching { lexiconParser.parse(value) }.getOrNull() ?: return null
        if (document.lexicon != 1) return null
        if (document.id != expectedNsid) return null
        val main = document.definitions["main"] ?: return null
        if (main.type != LexiconType.PERMISSION_SET) return null
        return main.permissionSet
    }

    private fun remember(
        key: String,
        permissionSet: LexiconPermissionSet?,
    ) {
        val now = clock.now()
        val ttl = if (permissionSet != null) positiveCacheTtl else negativeCacheTtl
        val estimatedBytes = key.length * 2 + estimatePermissionSetBytes(permissionSet)
        if (estimatedBytes > maxCacheBytes) return
        val entry = CacheEntry(permissionSet = permissionSet, expiresAt = now + ttl, estimatedBytes = estimatedBytes)
        synchronized(cacheLock) {
            cache.remove(key)
            evictIfNeeded(now, estimatedBytes)
            cache[key] = entry
        }
    }

    private fun evictIfNeeded(
        now: Instant,
        incomingBytes: Int,
    ) {
        cache.entries.removeIf { now >= it.value.expiresAt }
        var totalBytes = cache.values.sumOf(CacheEntry::estimatedBytes)
        while (cache.size >= maxCacheEntries || totalBytes + incomingBytes > maxCacheBytes) {
            val oldest = cache.entries.minByOrNull { it.value.expiresAt } ?: break
            cache.remove(oldest.key, oldest.value)
            totalBytes -= oldest.value.estimatedBytes
        }
    }

    private fun estimatePermissionSetBytes(set: LexiconPermissionSet?): Int {
        if (set == null) return NEGATIVE_ENTRY_BYTES
        val titleBytes = (set.title?.length ?: 0) * 2
        val detailBytes = (set.detail?.length ?: 0) * 2
        val permissionsBytes =
            set.permissions.orEmpty().sumOf { perm ->
                (perm.type?.length ?: 0) * 2 +
                    (perm.resource?.length ?: 0) * 2 +
                    perm.parameters.entries.sumOf { (k, v) -> k.length * 2 + v.toString().length * 2 }
            }
        return BASE_ENTRY_BYTES + titleBytes + detailBytes + permissionsBytes
    }

    private data class CacheEntry(
        val permissionSet: LexiconPermissionSet?,
        val expiresAt: Instant,
        val estimatedBytes: Int,
    )

    companion object {
        const val DEFAULT_PLC_DIRECTORY_URL = "https://plc.directory"
        const val DEFAULT_MAX_CACHE_ENTRIES = 256
        const val DEFAULT_MAX_CACHE_BYTES = 512 * 1024
        const val DEFAULT_MAX_RESPONSE_BYTES = 64L * 1024
        val DEFAULT_REQUEST_TIMEOUT: Duration = 5.seconds

        private const val LEXICON_SCHEMA_COLLECTION = "com.atproto.lexicon.schema"
        private const val DEFAULT_HTTPS_PORT = 443
        private const val MAX_DNS_NAME_LENGTH = 253
        private const val BASE_ENTRY_BYTES = 64
        private const val NEGATIVE_ENTRY_BYTES = 64
    }
}

/**
 * Reverses the authority segments of [nsid] (everything before the final name segment) into the
 * DNS domain queried under `_lexicon.<authority>`.
 */
internal fun lexiconAuthorityDomain(nsid: Nsid): String? {
    val parts = nsid.value.split('.')
    if (parts.size < 3) return null
    val domain =
        parts
            .dropLast(1)
            .asReversed()
            .joinToString(".")
            .lowercase()
    return domain.takeIf { Handle.parse(it).isSuccess }
}

private suspend fun defaultPublicHostValidator(host: String): Boolean {
    if (forbiddenDomain(host)) return false
    val addresses =
        try {
            runInterruptible(Dispatchers.IO) { InetAddress.getAllByName(host) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return false
        }
    return addresses.isNotEmpty() && addresses.all(JvmOAuthHttp::isPublicAddress)
}

private fun isIpLiteral(host: String): Boolean {
    val unbracketed = host.removePrefix("[").removeSuffix("]")
    if (':' in unbracketed) return true
    return unbracketed.all { it.isDigit() || it == '.' }
}

private fun encodeQueryParam(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

private fun encodeSegment(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
