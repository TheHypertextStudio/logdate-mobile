package app.logdate.server.routes

import app.logdate.server.auth.Account
import io.mockk.mockk
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AtprotoAppPasswordRouteScopeTest {
    @Test
    fun `app password principal only receives service auth for approved Bluesky methods`() {
        val account = mockk<Account>()
        val principal = XrpcPrincipal(account, oauth = null, appPassword = true)
        assertTrue(principal.mayUseServiceMethod("app.bsky.feed.getTimeline"))
        assertFalse(principal.mayUseServiceMethod("app.logdate.journal.list"))
        assertFalse(principal.mayUseServiceMethod("com.atproto.repo.getRecord"))
        assertFalse(principal.mayUseServiceMethod("com.atproto.server.createAppPassword"))
        assertFalse(principal.mayUseServiceMethod("chat.bsky.convo.listConvos"))
    }

    @Test
    fun `oauth principal enforces granular rpc and chat scopes for service auth`() {
        val account = mockk<Account>()
        val oauth =
            OAuthGrant(
                clientId = "https://client.example/oauth-client-metadata.json",
                scopes = setOf("atproto", "rpc:app.bsky.feed.getTimeline?aud=did:web:api.bsky.app#bsky_appview", "transition:chat.bsky"),
            )
        val principal = XrpcPrincipal(account, oauth = oauth, appPassword = false)
        assertTrue(principal.mayUseServiceMethod("app.bsky.feed.getTimeline", "did:web:api.bsky.app#bsky_appview"))
        assertFalse(principal.mayUseServiceMethod("app.bsky.feed.getTimeline", "did:web:other.example#appview"))
        assertFalse(principal.mayUseServiceMethod("app.bsky.actor.getProfile", "did:web:api.bsky.app#bsky_appview"))
        assertTrue(principal.mayUseServiceMethod("chat.bsky.convo.listConvos", "did:web:api.bsky.chat#bsky_chat"))
        assertFalse(principal.mayUseServiceMethod("app.logdate.journal.list", "did:web:api.bsky.app#bsky_appview"))
    }
}
