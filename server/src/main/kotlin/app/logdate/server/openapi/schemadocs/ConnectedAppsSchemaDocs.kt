package app.logdate.server.openapi.schemadocs

import app.logdate.server.openapi.SchemaDoc

/** Prose for the `/api/v1/identity/apps` connected-app management request and response schemas. */
internal object ConnectedAppsSchemaDocs {
    val docs: Map<String, SchemaDoc> =
        mapOf(
            "ConnectedAppData" to
                SchemaDoc(
                    "Summary of active OAuth sessions granted to one third-party Atmosphere app.",
                    mapOf(
                        "clientId" to "OAuth `client_id` URL identifying the app.",
                        "clientName" to "Display name recorded at authorization time, or `clientId` for legacy grants.",
                        "scope" to "Space-separated union of granted scopes across active sessions.",
                        "grantedAt" to "ISO-8601 timestamp when the earliest active session was approved.",
                        "expiresAt" to "ISO-8601 timestamp when the latest active session expires.",
                        "sessionCount" to "Number of active refresh token sessions for this app.",
                        "clientLogoUri" to
                            "Validated HTTPS `logo_uri` recorded at authorization time, or `null` when absent or invalid.",
                    ),
                ),
            "ConnectedAppsResponse" to
                SchemaDoc(
                    "Envelope returned by `GET /api/v1/identity/apps`.",
                    mapOf(
                        "success" to "Always `true` on HTTP 200 responses.",
                        "data" to "Active connected apps ordered most recently granted first.",
                    ),
                ),
            "RevokeConnectedAppRequest" to
                SchemaDoc(
                    "Body of `POST /api/v1/identity/apps/revoke`.",
                    mapOf(
                        "clientId" to "OAuth `client_id` URL of the app to revoke.",
                    ),
                ),
            "RevokeConnectedAppData" to
                SchemaDoc(
                    "Outcome of revoking one connected app.",
                    mapOf(
                        "clientId" to "OAuth `client_id` URL that was revoked.",
                        "revokedCount" to "Number of active refresh token sessions revoked.",
                    ),
                ),
            "RevokeConnectedAppResponse" to
                SchemaDoc(
                    "Envelope returned by `POST /api/v1/identity/apps/revoke`.",
                    mapOf(
                        "success" to "Always `true` on HTTP 200 responses.",
                        "data" to "Details of the revocation.",
                    ),
                ),
            "RevokeAllConnectedAppsData" to
                SchemaDoc(
                    "Outcome of revoking every connected app for the account.",
                    mapOf(
                        "revokedCount" to "Total number of active refresh token sessions revoked.",
                    ),
                ),
            "RevokeAllConnectedAppsResponse" to
                SchemaDoc(
                    "Envelope returned by `POST /api/v1/identity/apps/revoke-all`.",
                    mapOf(
                        "success" to "Always `true` on HTTP 200 responses.",
                        "data" to "Details of the revocation.",
                    ),
                ),
        )
}
