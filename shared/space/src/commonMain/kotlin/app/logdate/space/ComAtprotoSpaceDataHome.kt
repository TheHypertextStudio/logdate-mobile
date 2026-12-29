package app.logdate.space

import app.logdate.lexicon.app.logdate.crypto.Sealed
import app.logdate.lexicon.app.logdate.space.UploadBlobOutput
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.readBuffer
import io.ktor.utils.io.writeFully
import kotlinx.io.Buffer
import kotlinx.io.RawSink
import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.readByteArray
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.hypertext.atproto.syntax.Nsid
import studio.hypertext.atproto.xrpc.BearerToken
import studio.hypertext.atproto.xrpc.XrpcAuth
import studio.hypertext.atproto.xrpc.XrpcClient
import studio.hypertext.atproto.xrpc.XrpcException
import studio.hypertext.atproto.xrpc.XrpcProtocolException
import studio.hypertext.atproto.xrpc.XrpcSerializationException
import studio.hypertext.atproto.xrpc.XrpcTransportException
import studio.hypertext.atproto.xrpc.procedure
import studio.hypertext.atproto.xrpc.query
import studio.hypertext.atproto.xrpc.retryAfterSeconds
import kotlin.coroutines.cancellation.CancellationException

/** Server protocol feature identifier advertising standard `com.atproto.space.*` v2 support. */
public const val ATPROTO_SPACES_V2_FEATURE: String = "atprotoSpacesV2"

/**
 * Selects [ComAtprotoSpaceDataHome] when account-level beta access is enabled and the server
 * advertises [ATPROTO_SPACES_V2_FEATURE]; otherwise falls back to [XrpcDataHome].
 */
public fun selectDataHome(
    client: XrpcClient,
    httpClient: HttpClient,
    baseUrl: String,
    advertisedFeatures: Set<String>,
    betaAccessEnabled: Boolean = false,
    auth: suspend () -> XrpcAuth,
): DataHome =
    if (betaAccessEnabled && ATPROTO_SPACES_V2_FEATURE in advertisedFeatures) {
        ComAtprotoSpaceDataHome(client, httpClient, baseUrl, auth)
    } else {
        XrpcDataHome(client, httpClient, baseUrl, auth)
    }

@Serializable
internal data class ComAtprotoSpaceCreateRecordInput(
    val space: String,
    val collection: String,
    val rkey: String,
    val record: Sealed,
    val blobs: List<String>? = null,
)

@Serializable
internal data class ComAtprotoSpaceCreateRecordOutput(
    val uri: String,
    val cid: String,
    val seq: Long,
)

@Serializable
internal data class ComAtprotoSpaceApplyWrite(
    // No default so KtorXrpcClient's default Json config always serializes $type.
    @SerialName("\$type")
    val type: String,
    val collection: String,
    val rkey: String,
    val value: Sealed? = null,
    val blobs: List<String>? = null,
    val swapRecord: String? = null,
)

@Serializable
internal data class ComAtprotoSpaceApplyWritesInput(
    val space: String,
    val writes: List<ComAtprotoSpaceApplyWrite>,
)

@Serializable
internal data class ComAtprotoSpaceApplyWriteResult(
    @SerialName("\$type")
    val type: String = "",
    val uri: String? = null,
    val cid: String? = null,
    val seq: Long,
)

@Serializable
internal data class ComAtprotoSpaceApplyWritesOutput(
    val results: List<ComAtprotoSpaceApplyWriteResult>,
    val seq: Long,
)

@Serializable
internal data class ComAtprotoSpaceGetRecordOutput(
    val uri: String,
    val cid: String,
    val seq: Long,
    val value: Sealed,
)

@Serializable
internal data class ComAtprotoSpaceListOp(
    val rkey: String,
    val seq: Long,
    val deleted: Boolean,
    val cid: String? = null,
    val value: Sealed? = null,
)

@Serializable
internal data class ComAtprotoSpaceListRecordsOutput(
    val ops: List<ComAtprotoSpaceListOp>,
    val cursor: Long,
    val hasMore: Boolean,
)

/**
 * A [DataHome] backed by standard ATProto Spaces Public Beta (`com.atproto.space.*`) endpoints.
 *
 * Uses `at:space/{authority}/{type}/{skey}` URIs on the wire and maps [DataHome] operations to
 * `createRecord`, `applyWrites`, `getRecord`, `listRecords`, `uploadBlob`, and `getBlob`.
 */
public class ComAtprotoSpaceDataHome(
    private val client: XrpcClient,
    private val httpClient: HttpClient,
    private val baseUrl: String,
    private val auth: suspend () -> XrpcAuth,
) : DataHome {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun putRecord(
        space: SpaceRef,
        rkey: String,
        record: Sealed,
        blobs: List<String>,
        swap: RecordSwap,
    ): StoredRecord {
        val credentials = auth()
        val blobList = blobs.ifEmpty { null }
        return when (swap) {
            RecordSwap.Absent -> {
                val input =
                    ComAtprotoSpaceCreateRecordInput(
                        space = space.uri,
                        collection = Sealed.TYPE,
                        rkey = rkey,
                        record = record,
                        blobs = blobList,
                    )
                val output =
                    conflicts {
                        client.procedure<ComAtprotoSpaceCreateRecordInput, ComAtprotoSpaceCreateRecordOutput>(
                            CREATE_RECORD,
                            input,
                        ) { auth = credentials }
                    }
                StoredRecord(rkey, output.cid, output.seq, record)
            }

            RecordSwap.Unconditional, is RecordSwap.Matching -> {
                val write =
                    ComAtprotoSpaceApplyWrite(
                        type = WRITE_UPDATE,
                        collection = Sealed.TYPE,
                        rkey = rkey,
                        value = record,
                        blobs = blobList,
                        swapRecord = (swap as? RecordSwap.Matching)?.cid,
                    )
                val output =
                    conflicts {
                        client.procedure<ComAtprotoSpaceApplyWritesInput, ComAtprotoSpaceApplyWritesOutput>(
                            APPLY_WRITES,
                            ComAtprotoSpaceApplyWritesInput(space = space.uri, writes = listOf(write)),
                        ) { auth = credentials }
                    }
                val result = output.results.singleOrNull() ?: throw XrpcSerializationException("applyWrites returned no result")
                val cid = result.cid ?: throw XrpcSerializationException("applyWrites update returned no CID")
                StoredRecord(rkey, cid, result.seq, record)
            }
        }
    }

    override suspend fun deleteRecord(
        space: SpaceRef,
        rkey: String,
        swap: RecordSwap,
    ): Long {
        require(swap != RecordSwap.Absent) { "A delete can't require the record to be absent" }
        val credentials = auth()
        val write =
            ComAtprotoSpaceApplyWrite(
                type = WRITE_DELETE,
                collection = Sealed.TYPE,
                rkey = rkey,
                swapRecord = (swap as? RecordSwap.Matching)?.cid,
            )
        val output =
            conflicts {
                client.procedure<ComAtprotoSpaceApplyWritesInput, ComAtprotoSpaceApplyWritesOutput>(
                    APPLY_WRITES,
                    ComAtprotoSpaceApplyWritesInput(space = space.uri, writes = listOf(write)),
                ) { auth = credentials }
            }
        return output.results.singleOrNull()?.seq ?: output.seq
    }

    override suspend fun getRecord(
        space: SpaceRef,
        rkey: String,
    ): StoredRecord? {
        val credentials = auth()
        val output =
            try {
                client.query<ComAtprotoSpaceGetRecordOutput>(GET_RECORD) {
                    auth = credentials
                    queryParameter("space", space.uri)
                    queryParameter("collection", Sealed.TYPE)
                    queryParameter("rkey", rkey)
                }
            } catch (e: XrpcProtocolException) {
                if (e.error == RECORD_NOT_FOUND) return null
                throw e.refusal() ?: e
            }
        return StoredRecord(rkey, output.cid, output.seq, output.value)
    }

    override suspend fun listChanges(
        space: SpaceRef,
        since: Long,
        limit: Int,
    ): ChangePage {
        val credentials = auth()
        val output =
            try {
                client.query<ComAtprotoSpaceListRecordsOutput>(LIST_RECORDS) {
                    auth = credentials
                    queryParameter("space", space.uri)
                    queryParameter("collection", Sealed.TYPE)
                    queryParameter("since", since.toString())
                    queryParameter("limit", limit.toString())
                }
            } catch (e: XrpcProtocolException) {
                if (e.error == CURSOR_TOO_OLD) throw DataHomeCursorTooOldException(e.errorMessage ?: "List again from 0")
                throw e.refusal() ?: e
            }
        val changes = output.ops.map { RecordChange(it.rkey, it.seq, it.deleted, it.cid, it.value) }
        return ChangePage(changes, output.cursor, output.hasMore)
    }

    override suspend fun uploadBlob(
        space: SpaceRef,
        bytes: ByteArray,
    ): String {
        val token = bearerToken(auth())
        val body =
            refusals {
                transport {
                    val response =
                        httpClient.post(url(UPLOAD_BLOB)) {
                            parameter("space", space.uri)
                            bearer(token)
                            contentType(ContentType.Application.OctetStream)
                            setBody(bytes)
                        }
                    if (!response.status.isSuccess()) throw response.failure()
                    response.bodyAsText()
                }
            }
        return blobCid(body)
    }

    override suspend fun getBlob(
        space: SpaceRef,
        cid: String,
    ): ByteArray? {
        val token = bearerToken(auth())
        return refusals {
            transport {
                val response =
                    httpClient.get(url(GET_BLOB)) {
                        parameter("space", space.uri)
                        parameter("cid", cid)
                        bearer(token)
                    }
                if (response.status.isSuccess()) return@transport response.readRawBytes()
                val failure = response.failure()
                if (failure.error == BLOB_NOT_FOUND) return@transport null
                throw failure
            }
        }
    }

    override suspend fun uploadBlob(
        space: SpaceRef,
        sizeBytes: Long,
        open: () -> RawSource,
    ): String {
        require(sizeBytes >= 0) { "A blob can't have a negative size" }
        val token = bearerToken(auth())
        val body =
            refusals {
                transport {
                    val response =
                        httpClient.post(url(UPLOAD_BLOB)) {
                            parameter("space", space.uri)
                            bearer(token)
                            setBody(StreamedBlob(sizeBytes, open))
                        }
                    if (!response.status.isSuccess()) throw response.failure()
                    response.bodyAsText()
                }
            }
        return blobCid(body)
    }

    override suspend fun downloadBlob(
        space: SpaceRef,
        cid: String,
        sink: RawSink,
    ): Boolean {
        val token = bearerToken(auth())
        return refusals {
            transport {
                httpClient
                    .prepareGet(url(GET_BLOB)) {
                        parameter("space", space.uri)
                        parameter("cid", cid)
                        bearer(token)
                    }.execute { response ->
                        if (!response.status.isSuccess()) {
                            val failure = response.failure()
                            if (failure.error == BLOB_NOT_FOUND) return@execute false
                            throw failure
                        }
                        val channel = response.bodyAsChannel()
                        val buffer = Buffer()
                        while (!channel.isClosedForRead) {
                            buffer.write(channel.readBuffer(CHUNK_BYTES.toLong()).readByteArray())
                            sink.write(buffer, buffer.size)
                        }
                        sink.flush()
                        true
                    }
            }
        }
    }

    private fun blobCid(body: String): String =
        try {
            json
                .decodeFromString<UploadBlobOutput>(body)
                .blob.ref.cid.value
        } catch (e: IllegalArgumentException) {
            throw XrpcSerializationException("Failed to decode the uploadBlob response", e)
        }

    private fun url(nsid: Nsid): String = "${baseUrl.trimEnd('/')}/xrpc/${nsid.value}"

    private fun bearerToken(credentials: XrpcAuth): String {
        check(credentials is BearerToken) { "The space blob methods need a bearer token" }
        return credentials.token
    }

    private fun HttpRequestBuilder.bearer(token: String) {
        header(HttpHeaders.Authorization, "Bearer $token")
    }

    private inline fun <T> transport(block: () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: XrpcException) {
            throw e
        } catch (e: Exception) {
            throw XrpcTransportException("XRPC request failed", e)
        }

    private suspend fun HttpResponse.failure(): XrpcProtocolException {
        val payload = runCatching { json.parseToJsonElement(bodyAsText()).jsonObject }.getOrNull()
        return XrpcProtocolException(
            statusCode = status.value,
            error = payload?.get("error")?.jsonPrimitive?.contentOrNull,
            errorMessage = payload?.get("message")?.jsonPrimitive?.contentOrNull,
            retryAfterSeconds = retryAfterSeconds(headers[HttpHeaders.RetryAfter]),
        )
    }

    private class StreamedBlob(
        private val sizeBytes: Long,
        private val open: () -> RawSource,
    ) : OutgoingContent.WriteChannelContent() {
        override val contentLength: Long get() = sizeBytes

        override val contentType: ContentType get() = ContentType.Application.OctetStream

        override suspend fun writeTo(channel: ByteWriteChannel) {
            open().buffered().use { source ->
                val chunk = ByteArray(CHUNK_BYTES)
                while (true) {
                    val read = source.readAtMostTo(chunk)
                    if (read == -1) break
                    channel.writeFully(chunk, 0, read)
                }
            }
        }
    }

    private inline fun <T> conflicts(block: () -> T): T =
        try {
            block()
        } catch (e: XrpcProtocolException) {
            if (e.error == INVALID_SWAP) throw DataHomeConflictException(e.errorMessage ?: "The record changed")
            throw e.refusal() ?: e
        }

    private inline fun <T> refusals(block: () -> T): T =
        try {
            block()
        } catch (e: XrpcProtocolException) {
            throw e.refusal() ?: e
        }

    private fun XrpcProtocolException.refusal(): Exception? =
        when (error) {
            RATE_LIMIT_EXCEEDED -> DataHomeRateLimitedException(errorMessage ?: "Too many requests", retryAfterSeconds, cause = this)
            SERVER_BUSY -> DataHomeBusyException(errorMessage ?: "The data home is busy", retryAfterSeconds, cause = this)
            QUOTA_EXCEEDED -> DataHomeQuotaExceededException(cause = this)
            else -> null
        }

    private companion object {
        const val CHUNK_BYTES = 64 * 1024
        const val INVALID_SWAP = "InvalidSwap"
        const val RECORD_NOT_FOUND = "RecordNotFound"
        const val BLOB_NOT_FOUND = "BlobNotFound"
        const val CURSOR_TOO_OLD = "CursorTooOld"
        const val RATE_LIMIT_EXCEEDED = "RateLimitExceeded"
        const val QUOTA_EXCEEDED = "QuotaExceeded"
        const val SERVER_BUSY = "ServerBusy"
        const val WRITE_UPDATE = "com.atproto.space.applyWrites#update"
        const val WRITE_DELETE = "com.atproto.space.applyWrites#delete"
        val CREATE_RECORD = Nsid.require("com.atproto.space.createRecord")
        val APPLY_WRITES = Nsid.require("com.atproto.space.applyWrites")
        val GET_RECORD = Nsid.require("com.atproto.space.getRecord")
        val LIST_RECORDS = Nsid.require("com.atproto.space.listRecords")
        val UPLOAD_BLOB = Nsid.require("com.atproto.space.uploadBlob")
        val GET_BLOB = Nsid.require("com.atproto.space.getBlob")
    }
}
