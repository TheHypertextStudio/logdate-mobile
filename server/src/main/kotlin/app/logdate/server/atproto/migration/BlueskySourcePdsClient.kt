package app.logdate.server.atproto.migration

import app.logdate.server.bluesky.forbiddenDomain
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.utils.io.readBuffer
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import studio.hypertext.atproto.identity.AtprotoDid
import studio.hypertext.atproto.oauth.client.JvmOAuthHttp
import studio.hypertext.atproto.plc.PlcOperation
import studio.hypertext.atproto.plc.PlcService
import java.net.InetAddress
import java.net.URI

data class BlueskySourceSession(
    val accessJwt: String,
    val refreshJwt: String? = null,
    val did: AtprotoDid,
    val handle: String,
) {
    override fun toString(): String = "BlueskySourceSession(did=$did, handle=$handle, tokens=[REDACTED])"
}

data class BlueskyRepoStatus(
    val active: Boolean = true,
    val status: String? = null,
    val rev: String? = null,
    val estimatedRepoBytes: Long? = null,
)

data class BlueskyBlobPayload(
    val contentType: String,
    val bytes: ByteArray,
)

interface BlueskySourcePdsClient {
    suspend fun createSession(
        pdsUrl: String,
        identifier: String,
        password: String,
    ): BlueskySourceSession

    suspend fun getRepoStatus(
        pdsUrl: String,
        accessJwt: String,
        did: AtprotoDid,
    ): BlueskyRepoStatus

    suspend fun listBlobs(
        pdsUrl: String,
        did: AtprotoDid,
    ): List<String>

    suspend fun downloadRepoCar(
        pdsUrl: String,
        accessJwt: String,
        did: AtprotoDid,
        maxBytes: Long,
    ): ByteArray

    suspend fun downloadBlob(
        pdsUrl: String,
        did: AtprotoDid,
        cid: String,
        maxBytes: Long,
    ): BlueskyBlobPayload

    suspend fun requestPlcOperationSignature(
        pdsUrl: String,
        accessJwt: String,
    )

    suspend fun signPlcOperation(
        pdsUrl: String,
        accessJwt: String,
        plcToken: String,
        rotationKeys: List<String>,
        alsoKnownAs: List<String>,
        verificationMethods: Map<String, String>,
        services: Map<String, PlcService>,
    ): PlcOperation

    suspend fun deactivateAccount(
        pdsUrl: String,
        accessJwt: String,
    )

    suspend fun deleteSession(
        pdsUrl: String,
        refreshJwt: String,
    )
}

/**
 * Validates that a source PDS base URL is HTTPS and free of private, loopback, or forbidden hosts.
 * Loopback HTTP/HTTPS is accepted only when [allowLoopback] is explicitly enabled outside production.
 */
internal fun validateSourcePdsUrl(
    rawUrl: String,
    allowLoopback: Boolean = false,
): String {
    val trimmed = rawUrl.trim().removeSuffix("/")
    val uri =
        runCatching { URI(trimmed) }.getOrNull()
            ?: throw MigrationValidationException("Source PDS URL is not a valid URI")
    val scheme = uri.scheme?.lowercase()
    val host =
        uri.host?.lowercase()?.trim('[', ']')
            ?: throw MigrationValidationException("Source PDS URL must include a host")
    if (uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null) {
        throw MigrationValidationException("Source PDS URL must not include credentials, query parameters, or fragments")
    }
    if (uri.rawPath.orEmpty().isNotEmpty() && uri.rawPath != "/") {
        throw MigrationValidationException("Source PDS URL must be an origin without a path")
    }
    val isLoopback = isLoopbackHost(host)
    if (isLoopback) {
        if (!allowLoopback || scheme !in setOf("http", "https")) {
            throw MigrationValidationException("Source PDS URL must not target a loopback address")
        }
        return trimmed
    }
    if (scheme != "https") {
        throw MigrationValidationException("Source PDS URL must use https")
    }
    if (forbiddenDomain(host)) {
        throw MigrationValidationException("Source PDS host is not allowed")
    }
    if (isIpLiteral(host)) {
        val address = runCatching { InetAddress.getByName(host) }.getOrNull()
        if (address == null || !JvmOAuthHttp.isPublicAddress(address)) {
            throw MigrationValidationException("Source PDS URL must resolve to a public internet address")
        }
    }
    return trimmed
}

private fun isLoopbackHost(host: String): Boolean = host in setOf("localhost", "127.0.0.1", "::1")

private fun isIpLiteral(host: String): Boolean =
    host.contains(':') || host.split('.').let { parts -> parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 } }

class KtorBlueskySourcePdsClient(
    private val httpClient: HttpClient,
    private val allowLoopback: Boolean = false,
    private val json: Json =
        Json {
            ignoreUnknownKeys = true
            explicitNulls = true
            encodeDefaults = true
        },
) : BlueskySourcePdsClient {
    override suspend fun createSession(
        pdsUrl: String,
        identifier: String,
        password: String,
    ): BlueskySourceSession {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        val response =
            httpClient.post("$origin/xrpc/com.atproto.server.createSession") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(SourceCreateSessionRequest(identifier = identifier, password = password)))
            }
        val body = response.bodyAsText()
        if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
            throw MigrationAuthFailedException("Source PDS rejected the provided credentials")
        }
        if (response.status.value !in 200..299) {
            throw MigrationUpstreamException("Source PDS sign-in failed with HTTP ${response.status.value}")
        }
        val decoded =
            runCatching { json.decodeFromString<SourceCreateSessionResponse>(body) }
                .getOrElse { throw MigrationUpstreamException("Source PDS returned an invalid session response", it) }
        val did =
            AtprotoDid
                .parse(decoded.did)
                .getOrElse { throw MigrationUpstreamException("Source PDS returned an invalid DID") }
        return BlueskySourceSession(
            accessJwt = decoded.accessJwt,
            refreshJwt = decoded.refreshJwt,
            did = did,
            handle =
                decoded.handle
                    .trim()
                    .trim('.')
                    .lowercase(),
        )
    }

    override suspend fun getRepoStatus(
        pdsUrl: String,
        accessJwt: String,
        did: AtprotoDid,
    ): BlueskyRepoStatus {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        val response =
            httpClient.get("$origin/xrpc/com.atproto.sync.getRepoStatus") {
                header(HttpHeaders.Authorization, "Bearer $accessJwt")
                parameter("did", did.toString())
            }
        if (response.status.value !in 200..299) {
            return BlueskyRepoStatus()
        }
        val decoded =
            runCatching { json.decodeFromString<SourceRepoStatusResponse>(response.bodyAsText()) }
                .getOrNull() ?: return BlueskyRepoStatus()
        return BlueskyRepoStatus(
            active = decoded.active ?: true,
            status = decoded.status,
            rev = decoded.rev,
        )
    }

    override suspend fun listBlobs(
        pdsUrl: String,
        did: AtprotoDid,
    ): List<String> {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        val collected = mutableListOf<String>()
        var cursor: String? = null
        repeat(MAX_LIST_BLOB_PAGES) {
            val response =
                httpClient.get("$origin/xrpc/com.atproto.sync.listBlobs") {
                    parameter("did", did.toString())
                    parameter("limit", BLOB_PAGE_LIMIT)
                    cursor?.let { parameter("cursor", it) }
                }
            if (response.status.value !in 200..299) return collected
            val page =
                runCatching { json.decodeFromString<SourceListBlobsResponse>(response.bodyAsText()) }
                    .getOrNull() ?: return collected
            collected += page.cids
            val next = page.cursor?.takeIf(String::isNotBlank)
            if (next == null || page.cids.isEmpty() || collected.size >= MAX_LISTED_BLOBS) return collected
            cursor = next
        }
        return collected
    }

    override suspend fun downloadRepoCar(
        pdsUrl: String,
        accessJwt: String,
        did: AtprotoDid,
        maxBytes: Long,
    ): ByteArray {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        return httpClient
            .prepareGet("$origin/xrpc/com.atproto.sync.getRepo") {
                header(HttpHeaders.Authorization, "Bearer $accessJwt")
                parameter("did", did.toString())
            }.execute { response ->
                if (response.status.value !in 200..299) {
                    throw MigrationUpstreamException("Source PDS repo export failed with HTTP ${response.status.value}")
                }
                val declared = response.contentLength()
                if (declared != null && declared > maxBytes) {
                    throw MigrationQuotaExceededException("Source repository exceeds the $maxBytes-byte migration limit")
                }
                val bytes = response.bodyAsChannel().readBuffer(maxBytes + 1L).readByteArray()
                if (bytes.size.toLong() > maxBytes) {
                    throw MigrationQuotaExceededException("Source repository exceeds the $maxBytes-byte migration limit")
                }
                bytes
            }
    }

    override suspend fun downloadBlob(
        pdsUrl: String,
        did: AtprotoDid,
        cid: String,
        maxBytes: Long,
    ): BlueskyBlobPayload {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        return httpClient
            .prepareGet("$origin/xrpc/com.atproto.sync.getBlob") {
                parameter("did", did.toString())
                parameter("cid", cid)
            }.execute { response ->
                if (response.status.value !in 200..299) {
                    throw MigrationUpstreamException("Source PDS blob download failed with HTTP ${response.status.value}")
                }
                val declared = response.contentLength()
                if (declared != null && declared > maxBytes) {
                    throw MigrationQuotaExceededException("Source repository blobs exceed the migration storage limit")
                }
                val bytes = response.bodyAsChannel().readBuffer(maxBytes + 1L).readByteArray()
                if (bytes.size.toLong() > maxBytes) {
                    throw MigrationQuotaExceededException("Source repository blobs exceed the migration storage limit")
                }
                val mime = response.contentType()?.withoutParameters()?.toString() ?: "application/octet-stream"
                BlueskyBlobPayload(contentType = mime, bytes = bytes)
            }
    }

    override suspend fun requestPlcOperationSignature(
        pdsUrl: String,
        accessJwt: String,
    ) {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        val response =
            httpClient.post("$origin/xrpc/com.atproto.identity.requestPlcOperationSignature") {
                header(HttpHeaders.Authorization, "Bearer $accessJwt")
            }
        if (response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden) {
            throw MigrationAuthFailedException("Source PDS session is no longer valid")
        }
        if (response.status.value !in 200..299) {
            throw MigrationUpstreamException("Source PDS could not request PLC confirmation token (HTTP ${response.status.value})")
        }
    }

    override suspend fun signPlcOperation(
        pdsUrl: String,
        accessJwt: String,
        plcToken: String,
        rotationKeys: List<String>,
        alsoKnownAs: List<String>,
        verificationMethods: Map<String, String>,
        services: Map<String, PlcService>,
    ): PlcOperation {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        val response =
            httpClient.post("$origin/xrpc/com.atproto.identity.signPlcOperation") {
                header(HttpHeaders.Authorization, "Bearer $accessJwt")
                contentType(ContentType.Application.Json)
                setBody(
                    json.encodeToString(
                        SourceSignPlcOperationRequest(
                            token = plcToken,
                            rotationKeys = rotationKeys,
                            alsoKnownAs = alsoKnownAs,
                            verificationMethods = verificationMethods,
                            services = services,
                        ),
                    ),
                )
            }
        val body = response.bodyAsText()
        if (response.status == HttpStatusCode.Unauthorized) {
            throw MigrationAuthFailedException("Source PDS session is no longer valid")
        }
        if (response.status == HttpStatusCode.Forbidden || response.status == HttpStatusCode.BadRequest) {
            throw MigrationConfirmationFailedException("Source PDS rejected the PLC confirmation token")
        }
        if (response.status.value !in 200..299) {
            throw MigrationUpstreamException("Source PDS failed to sign PLC operation (HTTP ${response.status.value})")
        }
        return runCatching { json.decodeFromString<SourceSignPlcOperationResponse>(body).operation }
            .getOrElse { throw MigrationUpstreamException("Source PDS returned an invalid signed PLC operation", it) }
    }

    override suspend fun deactivateAccount(
        pdsUrl: String,
        accessJwt: String,
    ) {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        val response =
            httpClient.post("$origin/xrpc/com.atproto.server.deactivateAccount") {
                header(HttpHeaders.Authorization, "Bearer $accessJwt")
                contentType(ContentType.Application.Json)
                setBody("{}")
            }
        if (response.status.value !in 200..299) {
            throw MigrationUpstreamException("Source PDS deactivation returned HTTP ${response.status.value}")
        }
    }

    override suspend fun deleteSession(
        pdsUrl: String,
        refreshJwt: String,
    ) {
        val origin = validateSourcePdsUrl(pdsUrl, allowLoopback)
        httpClient.post("$origin/xrpc/com.atproto.server.deleteSession") {
            header(HttpHeaders.Authorization, "Bearer $refreshJwt")
        }
    }

    @Serializable
    private data class SourceCreateSessionRequest(
        val identifier: String,
        val password: String,
    )

    @Serializable
    private data class SourceCreateSessionResponse(
        val accessJwt: String,
        val refreshJwt: String? = null,
        val did: String,
        val handle: String,
    )

    @Serializable
    private data class SourceRepoStatusResponse(
        val active: Boolean? = null,
        val status: String? = null,
        val rev: String? = null,
    )

    @Serializable
    private data class SourceListBlobsResponse(
        val cursor: String? = null,
        val cids: List<String> = emptyList(),
    )

    @Serializable
    private data class SourceSignPlcOperationRequest(
        val token: String,
        val rotationKeys: List<String>,
        val alsoKnownAs: List<String>,
        val verificationMethods: Map<String, String>,
        val services: Map<String, PlcService>,
    )

    @Serializable
    private data class SourceSignPlcOperationResponse(
        val operation: PlcOperation,
    )

    private companion object {
        private const val BLOB_PAGE_LIMIT = 1_000
        private const val MAX_LIST_BLOB_PAGES = 20
        private const val MAX_LISTED_BLOBS = 20_000
    }
}
