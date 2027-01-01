package app.logdate.server.routes.docs

import app.logdate.server.openapi.ApiTags
import app.logdate.server.routes.ConnectedAppData
import app.logdate.server.routes.ConnectedAppsResponse
import app.logdate.server.routes.ErrorCase
import app.logdate.server.routes.ErrorEnvelope
import app.logdate.server.routes.RevokeAllConnectedAppsData
import app.logdate.server.routes.RevokeAllConnectedAppsResponse
import app.logdate.server.routes.RevokeConnectedAppData
import app.logdate.server.routes.RevokeConnectedAppRequest
import app.logdate.server.routes.RevokeConnectedAppResponse
import app.logdate.server.routes.apiError
import app.logdate.server.routes.bearerOperation
import app.logdate.server.routes.bearerUnauthorized
import app.logdate.server.routes.jsonBody
import app.logdate.server.routes.ok
import io.github.smiley4.ktoropenapi.config.RouteConfig
import io.ktor.http.HttpStatusCode

/** Documentation for `/api/v1/identity/apps` endpoints in `ConnectedAppsRoutes.kt`. */
internal object ConnectedAppsDocs {
    private const val EXAMPLE_CLIENT_ID = "https://viewer.example.com/client.json"
    private const val EXAMPLE_CLIENT_NAME = "Journal Viewer"
    private const val EXAMPLE_CLIENT_LOGO_URI = "https://viewer.example.com/logo.png"

    private val unavailable =
        ErrorCase(
            "CONNECTED_APPS_UNAVAILABLE",
            "OAuth grant management is not configured on this server.",
            "Connected app management is unavailable on this server.",
        )

    val listApps: RouteConfig.() -> Unit = {
        bearerOperation(
            "listConnectedApps",
            ApiTags.IDENTITY,
            "List connected apps",
            """
            Returns the active third-party Atmosphere apps connected to the authenticated account, grouped by
            `clientId`. Expired and revoked sessions are omitted.

            Requires a first-party LogDate bearer token. Third-party OAuth tokens and DPoP
            requests are rejected with `401`.
            """,
        )
        response {
            ok(
                "The connected apps, most recently granted first.",
                ConnectedAppsResponse(
                    success = true,
                    data =
                        listOf(
                            ConnectedAppData(
                                clientId = EXAMPLE_CLIENT_ID,
                                clientName = EXAMPLE_CLIENT_NAME,
                                scope = "atproto repo:app.bsky.feed.post?action=create",
                                grantedAt = DocExamples.ISO_NOW,
                                expiresAt = "2027-01-12T00:00:00Z",
                                sessionCount = 2,
                                clientLogoUri = EXAMPLE_CLIENT_LOGO_URI,
                            ),
                        ),
                ),
            )
            bearerUnauthorized(ErrorEnvelope.API)
            apiError(HttpStatusCode.NotFound, DocExamples.apiAccountNotFound)
            apiError(HttpStatusCode.NotImplemented, unavailable)
        }
    }

    val revokeApp: RouteConfig.() -> Unit = {
        bearerOperation(
            "revokeConnectedApp",
            ApiTags.IDENTITY,
            "Revoke a connected app",
            """
            Revokes every active refresh token and deletes unredeemed authorization codes issued to a single
            third-party Atmosphere `clientId` on the authenticated account. Repeating the call for a client with
            no active grants succeeds with `revokedCount: 0`.

            Requires a first-party LogDate bearer token. Third-party OAuth tokens and DPoP
            requests are rejected with `401`.
            """,
        )
        request {
            jsonBody(
                RevokeConnectedAppRequest(clientId = EXAMPLE_CLIENT_ID),
                "The OAuth `client_id` URL of the app to disconnect.",
            )
        }
        response {
            ok(
                "The number of active sessions revoked for the app.",
                RevokeConnectedAppResponse(
                    success = true,
                    data = RevokeConnectedAppData(clientId = EXAMPLE_CLIENT_ID, revokedCount = 2),
                ),
            )
            apiError(
                HttpStatusCode.BadRequest,
                ErrorCase("CLIENT_ID_REQUIRED", "`clientId` is blank.", "clientId is required"),
                ErrorCase("INVALID_REQUEST", "The request body is not valid JSON.", "clientId is required"),
            )
            bearerUnauthorized(ErrorEnvelope.API)
            apiError(HttpStatusCode.NotFound, DocExamples.apiAccountNotFound)
            apiError(HttpStatusCode.NotImplemented, unavailable)
        }
    }

    val revokeAllApps: RouteConfig.() -> Unit = {
        bearerOperation(
            "revokeAllConnectedApps",
            ApiTags.IDENTITY,
            "Revoke all connected apps",
            """
            Revokes every active third-party Atmosphere OAuth grant on the authenticated account and records a
            subject-wide revocation timestamp so in-flight refreshes cannot outlive the revocation.

            Requires a first-party LogDate bearer token. Third-party OAuth tokens and DPoP
            requests are rejected with `401`.
            """,
        )
        response {
            ok(
                "The total number of active OAuth sessions revoked.",
                RevokeAllConnectedAppsResponse(
                    success = true,
                    data = RevokeAllConnectedAppsData(revokedCount = 3),
                ),
            )
            bearerUnauthorized(ErrorEnvelope.API)
            apiError(HttpStatusCode.NotFound, DocExamples.apiAccountNotFound)
            apiError(HttpStatusCode.NotImplemented, unavailable)
        }
    }
}
