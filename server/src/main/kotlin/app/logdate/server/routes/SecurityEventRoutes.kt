package app.logdate.server.routes

import app.logdate.server.auth.SECURITY_EVENTS_WEBHOOK_BASE_PATH
import app.logdate.server.auth.SecurityEventDispatchResult
import app.logdate.server.auth.SecurityEventService
import app.logdate.server.auth.SecurityEventValidationException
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

private const val MAX_SECURITY_EVENT_BODY_BYTES = 64 * 1024

@Serializable
private data class Rfc8935ErrorBody(
    val err: String,
    val description: String,
)

private fun isAcceptedSecurityEventContentType(contentType: ContentType): Boolean {
    if (contentType == ContentType.Any) return true
    val mime = "${contentType.contentType}/${contentType.contentSubtype}".lowercase()
    return mime == "application/secevent+jwt" || mime == "application/jwt" || mime == "text/plain"
}

/**
 * Mounts the canonical Hypertext Studio provider-agnostic Security Event Token
 * webhook endpoint at `POST /webhooks/security-events/{provider}`.
 */
fun Route.securityEventRoutes(securityEventService: SecurityEventService) {
    post("$SECURITY_EVENTS_WEBHOOK_BASE_PATH/{provider}") {
        val provider = call.parameters["provider"]?.trim().orEmpty()
        if (!isAcceptedSecurityEventContentType(call.request.contentType())) {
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
        if (rawBytes.size > MAX_SECURITY_EVENT_BODY_BYTES) {
            return@post call.respond(
                HttpStatusCode.PayloadTooLarge,
                Rfc8935ErrorBody("invalid_request", "SET body exceeds maximum allowed size."),
            )
        }

        try {
            when (securityEventService.handleToken(provider, rawBytes.decodeToString())) {
                SecurityEventDispatchResult.ACCEPTED -> {
                    call.respondText("", status = HttpStatusCode.Accepted)
                }

                SecurityEventDispatchResult.UNKNOWN_PROVIDER -> {
                    call.respond(
                        HttpStatusCode.NotFound,
                        Rfc8935ErrorBody("unknown_provider", "Unsupported security-event provider."),
                    )
                }

                SecurityEventDispatchResult.NOT_CONFIGURED -> {
                    call.respond(
                        HttpStatusCode.ServiceUnavailable,
                        Rfc8935ErrorBody("not_configured", "Security event receiver is not configured."),
                    )
                }
            }
        } catch (e: SecurityEventValidationException) {
            call.respond(HttpStatusCode.BadRequest, Rfc8935ErrorBody(e.errorCode, e.message))
        }
    }
}
