package app.logdate.server.routes

import app.logdate.server.auth.GOOGLE_RISC_WEBHOOK_PATH
import app.logdate.server.auth.GoogleRiscService
import app.logdate.server.auth.GoogleRiscValidationException
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.request.contentType
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import kotlinx.serialization.Serializable

private const val MAX_RISC_BODY_BYTES = 64 * 1024

@Serializable
private data class Rfc8935ErrorBody(
    val err: String,
    val description: String,
)

private fun isAcceptedRiscContentType(contentType: ContentType): Boolean {
    if (contentType == ContentType.Any) return true
    val mime = "${contentType.contentType}/${contentType.contentSubtype}".lowercase()
    return mime == "application/secevent+jwt" || mime == "application/jwt" || mime == "text/plain"
}

/**
 * Mounts the canonical Hypertext Studio Google Cross-Account Protection (RISC)
 * webhook endpoint at `POST /webhooks/google/risc`.
 */
fun Route.googleRiscRoutes(googleRiscService: GoogleRiscService) {
    post(GOOGLE_RISC_WEBHOOK_PATH) {
        if (!googleRiscService.isConfigured()) {
            return@post call.respond(
                HttpStatusCode.ServiceUnavailable,
                Rfc8935ErrorBody("not_configured", "Google RISC receiver is not configured."),
            )
        }

        val contentType = call.request.contentType()
        if (!isAcceptedRiscContentType(contentType)) {
            return@post call.respond(
                HttpStatusCode.UnsupportedMediaType,
                Rfc8935ErrorBody("invalid_request", "Expected Content-Type: application/secevent+jwt."),
            )
        }

        val rawBytes = call.receive<ByteArray>()
        if (rawBytes.isEmpty()) {
            return@post call.respond(
                HttpStatusCode.BadRequest,
                Rfc8935ErrorBody("invalid_request", "Empty SET body."),
            )
        }
        if (rawBytes.size > MAX_RISC_BODY_BYTES) {
            return@post call.respond(
                HttpStatusCode.PayloadTooLarge,
                Rfc8935ErrorBody("invalid_request", "SET body exceeds maximum allowed size."),
            )
        }

        try {
            googleRiscService.handleToken(rawBytes.decodeToString())
            call.respondText("", status = HttpStatusCode.Accepted)
        } catch (e: GoogleRiscValidationException) {
            call.respond(
                HttpStatusCode.BadRequest,
                Rfc8935ErrorBody(e.errorCode, e.message),
            )
        }
    }
}
