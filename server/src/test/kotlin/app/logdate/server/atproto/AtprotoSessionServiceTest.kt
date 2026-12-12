package app.logdate.server.atproto

import app.logdate.server.auth.InMemoryAccountRepository
import app.logdate.server.identity.AtprotoIdentityConfig
import app.logdate.server.identity.AtprotoIdentityService
import app.logdate.server.identity.InMemorySigningKeyRepository
import app.logdate.server.identity.SigningKeyService
import app.logdate.shared.model.AccountStorageMode
import kotlinx.coroutines.test.runTest
import studio.hypertext.atproto.pds.CreateAccountRequest
import studio.hypertext.atproto.pds.CreateSessionRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.uuid.ExperimentalUuidApi

/**
 * Tests AT Protocol session management and account provisioning.
 *
 * Verifies the lifecycle of user sessions within the PDS, including account creation with
 * password provisioning, session authentication (login), token refreshing, and session
 * revocation. It ensures that hosted identities are correctly managed and JWT tokens
 * are issued according to the protocol.
 */
@OptIn(ExperimentalUuidApi::class)
class AtprotoSessionServiceTest {
    @Test
    fun `create account provisions hosted identity password and session`() =
        runTest {
            val context = sessionContext()

            val session =
                context.service
                    .createAccount(
                        CreateAccountRequest(
                            email = "alice@example.com",
                            handle = "alice.logdate.app",
                            password = "password-1",
                        ),
                    ).getOrThrow()
            val account = context.accountRepository.findByHandle("alice.logdate.app")
            val sessionInfo = context.service.getSession(session.accessJwt).getOrThrow()

            assertNotNull(account)
            assertTrue(context.passwordService.hasPassword(account.id))
            assertEquals("alice.logdate.app", session.handle)
            assertEquals("alice.logdate.app", sessionInfo.handle)
            assertEquals(account.did, session.did.toString())
            assertNotNull(session.didDoc)
            assertEquals("alice@example.com", session.email)
            assertTrue(session.emailConfirmed == true)
            assertTrue(session.accessJwt.isNotBlank())
            assertTrue(session.refreshJwt.isNotBlank())
        }

    @Test
    fun `a created account starts in the storage mode it is given`() =
        runTest {
            listOf(AccountStorageMode.LEGACY, AccountStorageMode.PERSONAL_SPACE_V1).forEach { mode ->
                val context = sessionContext(newAccountStorageMode = mode)
                context.service
                    .createAccount(CreateAccountRequest(handle = "casey.logdate.app", password = "password-1"))
                    .getOrThrow()

                assertEquals(mode, context.accountRepository.findByHandle("casey.logdate.app")?.storageMode)
            }
        }

    @Test
    fun `create session refreshes and revokes hosted session tokens`() =
        runTest {
            val context = sessionContext()
            context.service
                .createAccount(
                    CreateAccountRequest(
                        email = "brie@example.com",
                        handle = "brie.logdate.app",
                        password = "password-1",
                    ),
                ).getOrThrow()

            val session =
                context.service
                    .createSession(
                        CreateSessionRequest(
                            identifier = "brie@example.com",
                            password = "password-1",
                        ),
                    ).getOrThrow()
            val refreshed = context.service.refreshSession(session.refreshJwt).getOrThrow()
            val invalidLogin =
                context.service
                    .createSession(
                        CreateSessionRequest(
                            identifier = "brie.logdate.app",
                            password = "wrong",
                        ),
                    ).exceptionOrNull()
            val sessionInfo = context.service.getSession(refreshed.accessJwt).getOrThrow()
            val deleted = context.service.deleteSession(refreshed.refreshJwt)
            val afterDelete = context.service.refreshSession(refreshed.refreshJwt).exceptionOrNull()

            assertEquals("brie.logdate.app", sessionInfo.handle)
            assertEquals("brie.logdate.app", refreshed.handle)
            assertNotNull(invalidLogin)
            assertTrue(deleted.isSuccess)
            assertNotNull(afterDelete)
        }

    @Test
    fun `create account refuses reserved punycode and nested handles`() =
        runTest {
            val context = sessionContext()

            for (handle in listOf(
                "about.logdate.app",
                "cloud.logdate.app",
                "xn--lookalike.logdate.app",
                "a.b.logdate.app",
            )) {
                val error =
                    context.service
                        .createAccount(CreateAccountRequest(handle = handle, password = "password-1"))
                        .exceptionOrNull()
                assertEquals("InvalidHandle", error?.message, handle)
                assertEquals(null, context.accountRepository.findByHandle(handle), handle)
            }
        }

    private fun sessionContext(newAccountStorageMode: AccountStorageMode = AccountStorageMode.LEGACY): SessionContext {
        val accountRepository = InMemoryAccountRepository()
        val passwordRepository = InMemoryAtprotoPasswordCredentialRepository()
        val sessionRepository = InMemoryAtprotoSessionRepository()
        val signingKeyService = SigningKeyService(InMemorySigningKeyRepository(), "session-test-kek")
        val passwordService = AtprotoPasswordService(passwordRepository)
        val identityService =
            AtprotoIdentityService(
                accountRepository = accountRepository,
                signingKeyService = signingKeyService,
                config = AtprotoIdentityConfig(handleDomain = "logdate.app", pdsServiceEndpoint = "https://logdate.app"),
            )
        return SessionContext(
            accountRepository = accountRepository,
            passwordService = passwordService,
            service =
                AtprotoPdsSessionService(
                    accountRepository = accountRepository,
                    identityService = identityService,
                    passwordService = passwordService,
                    sessionTokenService = AtprotoSessionTokenService(sessionRepository, secret = "test"),
                    newAccountStorageMode = newAccountStorageMode,
                ),
        )
    }

    private data class SessionContext(
        val accountRepository: InMemoryAccountRepository,
        val passwordService: AtprotoPasswordService,
        val service: AtprotoPdsSessionService,
    )
}
