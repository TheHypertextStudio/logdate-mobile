package app.logdate.server.oauth

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import studio.hypertext.atproto.lexicon.LexiconPermission
import studio.hypertext.atproto.lexicon.LexiconPermissionSet
import studio.hypertext.atproto.syntax.Nsid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OAuthScopesTest {
    @Test
    fun `parses and normalizes all granular ATProto scope forms`() {
        val requested =
            setOf(
                "atproto",
                "transition:generic",
                "transition:chat.bsky",
                "repo:App.Bsky.feed.post?action=delete&action=create",
                "rpc:app.bsky.feed.getTimeline?aud=did:web:api.bsky.app#bsky_appview",
                "blob:image/*",
                "account:email?action=read",
                "include:app.logdate.authFull",
                "include:app.logdate.authShare",
                "transition:email",
                "include:com.example.unknownSet",
            )

        val granted = OAuthScopes.granted(requested)

        assertEquals(
            listOf(
                "atproto",
                "transition:generic",
                "transition:chat.bsky",
                "account:email?action=read",
                "blob:image/*",
                "include:app.logdate.authFull",
                "include:app.logdate.authShare",
                "repo:app.bsky.feed.post?action=create&action=delete",
                "rpc:app.bsky.feed.getTimeline?aud=did%3Aweb%3Aapi.bsky.app%23bsky_appview",
            ),
            granted,
        )
    }

    @Test
    fun `rejects malformed granular scopes`() {
        assertNull(OAuthScopes.parsePermission("repo:"))
        assertNull(OAuthScopes.parsePermission("repo:not a nsid"))
        assertNull(OAuthScopes.parsePermission("repo:app.bsky.feed.post?action=read"))
        assertNull(OAuthScopes.parsePermission("rpc:app.bsky.feed.getTimeline"))
        assertNull(OAuthScopes.parsePermission("rpc:*?aud=*"))
        assertNull(OAuthScopes.parsePermission("rpc:app.bsky.feed.getTimeline?aud=not-a-did"))
        assertNull(OAuthScopes.parsePermission("blob:not-a-mime"))
        assertNull(OAuthScopes.parsePermission("account:secret"))
        assertNull(OAuthScopes.parsePermission("account:email?action=delete"))
        assertNull(OAuthScopes.parsePermission("include:bad"))
    }

    @Test
    fun `enforces repo rpc blob and account grants while blocking private LogDate collections`() {
        val repoScopes = setOf("atproto", "repo:app.bsky.feed.post?action=create&action=update")
        assertTrue(OAuthScopes.canUseRepository(repoScopes))
        assertTrue(OAuthScopes.allowsRepoRead(repoScopes, "app.bsky.feed.post"))
        assertTrue(OAuthScopes.allowsRepoWrite(repoScopes, "app.bsky.feed.post", OAuthRepoAction.CREATE))
        assertTrue(OAuthScopes.allowsRepoWrite(repoScopes, "app.bsky.feed.post", OAuthRepoAction.UPDATE))
        assertFalse(OAuthScopes.allowsRepoWrite(repoScopes, "app.bsky.feed.post", OAuthRepoAction.DELETE))
        assertFalse(OAuthScopes.allowsRepoRead(repoScopes, "site.standard.document"))

        val wildcard = setOf("atproto", "transition:generic", "repo:*", "include:app.logdate.authFull")
        assertFalse(OAuthScopes.allowsRepoRead(wildcard, "studio.hypertext.logdate.content"))
        assertFalse(OAuthScopes.allowsRepoWrite(wildcard, "Studio.Hypertext.Logdate.content", OAuthRepoAction.CREATE))
        assertFalse(OAuthScopes.allowsRepoRead(wildcard, "app.logdate.journal.entry"))
        assertFalse(OAuthScopes.allowsRepoRead(wildcard, "app.logdate.actor.profile"))
        assertTrue(OAuthScopes.allowsRepoWrite(wildcard, "community.lexicon.calendar.event", OAuthRepoAction.DELETE))

        val blobScopes = setOf("atproto", "blob:image/*")
        assertTrue(OAuthScopes.allowsBlob(blobScopes, "image/jpeg"))
        assertTrue(OAuthScopes.allowsBlob(blobScopes, "image/png; charset=binary"))
        assertFalse(OAuthScopes.allowsBlob(blobScopes, "text/plain"))
        assertTrue(OAuthScopes.allowsBlob(setOf("atproto", "blob:*"), "application/octet-stream"))

        val rpcScopes = setOf("atproto", "rpc:app.bsky.feed.getTimeline?aud=did:web:api.bsky.app#bsky_appview", "transition:chat.bsky")
        assertTrue(OAuthScopes.allowsRpc(rpcScopes, "app.bsky.feed.getTimeline", "did:web:api.bsky.app#bsky_appview"))
        assertFalse(OAuthScopes.allowsRpc(rpcScopes, "app.bsky.feed.getTimeline", "did:web:other.example"))
        assertTrue(OAuthScopes.allowsRpc(rpcScopes, "chat.bsky.convo.sendMessage", "did:web:api.bsky.chat"))

        val accountScopes = setOf("atproto", "account:email?action=read", "account:status?action=manage")
        assertTrue(OAuthScopes.allowsAccount(accountScopes, "email", "read"))
        assertFalse(OAuthScopes.allowsAccount(accountScopes, "email", "manage"))
        assertTrue(OAuthScopes.allowsAccount(accountScopes, "status", "read"))
        assertTrue(OAuthScopes.allowsAccount(accountScopes, "status", "manage"))
    }

    @Test
    fun `resolves custom permission sets via resolver`() =
        runTest {
            val customNsid = Nsid.require("com.example.authWriter")
            val resolver =
                OAuthPermissionSetResolver { nsid ->
                    if (nsid == customNsid) {
                        LexiconPermissionSet(
                            title = "Example Writer",
                            permissions =
                                listOf(
                                    LexiconPermission(
                                        type = "permission",
                                        resource = "repo",
                                        parameters =
                                            mapOf(
                                                "collection" to buildJsonArray { add(JsonPrimitive("com.example.note")) },
                                                "action" to buildJsonArray { add(JsonPrimitive("create")) },
                                            ),
                                    ),
                                ),
                        )
                    } else {
                        null
                    }
                }
            val granted = OAuthScopes.granted(setOf("atproto", "include:com.example.authWriter"), resolver)
            assertEquals(listOf("atproto", "include:com.example.authWriter"), granted)

            val expanded = OAuthScopes.expand(granted.toSet(), resolver)
            val repoPerm = expanded.filterIsInstance<OAuthPermission.Repo>().singleOrNull()
            assertNotNull(repoPerm)
            assertEquals("com.example.note", repoPerm.collection)
            assertEquals(setOf(OAuthRepoAction.CREATE), repoPerm.actions)
        }

    @Test
    fun `consent descriptions accurately reflect granted granular scopes`() {
        val descriptions =
            OAuthScopes.describeForConsent(
                "atproto repo:app.bsky.feed.post?action=create blob:image/* include:app.logdate.authShare transition:chat.bsky",
            )
        assertTrue(descriptions.any { "app.bsky.feed.post" in it && "create" in it })
        assertTrue(descriptions.any { "image/*" in it })
        assertTrue(descriptions.any { "Share with your people" in it })
        assertTrue(descriptions.any { "direct messages" in it })
    }
}
