package app.logdate.client.domain.account

import app.logdate.client.networking.PasskeyApiErrorCodes
import app.logdate.client.networking.PasskeyApiException
import app.logdate.client.repository.account.PasskeyAccountRepository
import app.logdate.shared.model.LogDateAccount
import app.logdate.shared.model.PasskeyInfo
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Tests for [AuthenticateWithPasskeyUseCase].
 *
 * Verifies the authentication flow using passkeys, including successful authentication,
 * usernameless authentication, and handling of various error scenarios from the repository.
 */
@OptIn(ExperimentalUuidApi::class)
class AuthenticateWithPasskeyUseCaseTest {
    private val mockAccount =
        LogDateAccount(
            id = Uuid.random(),
            username = "testuser",
            displayName = "Test User",
            bio = "Test bio",
            createdAt = Clock.System.now(),
            updatedAt = Clock.System.now(),
        )

    @Test
    fun `invoke with valid credentials should return success`() =
        runTest {
            // Given
            val mockRepository =
                object : PasskeyAccountRepository {
                    override val currentAccount = kotlinx.coroutines.flow.MutableStateFlow(null)
                    override val isAuthenticated = kotlinx.coroutines.flow.MutableStateFlow(false)

                    override suspend fun createAccountWithPasskey(
                        request: app.logdate.client.repository.account.AccountCreationRequest,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun authenticateWithPasskey(
                        username: String?,
                        adoptLocalData: Boolean,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.success(mockAccount)

                    override suspend fun checkUsernameAvailability(username: String): kotlin.Result<Boolean> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signOut(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun getCurrentAccount(): LogDateAccount? = null

                    override suspend fun getAccountInfo(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun refreshAuthentication(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun listPasskeys(): Result<List<PasskeyInfo>> = Result.success(emptyList())

                    override suspend fun deletePasskey(credentialId: String): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun createRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signInWithRestoreKey(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun deleteRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())
                }
            val useCase = AuthenticateWithPasskeyUseCase(mockRepository)

            // When
            val result = useCase("testuser")

            // Then
            assertTrue(result is AuthenticateWithPasskeyUseCase.Result.Success)
            assertEquals(mockAccount, result.account)
        }

    @Test
    fun `invoke without username should work for usernameless authentication`() =
        runTest {
            // Given
            val mockRepository =
                object : PasskeyAccountRepository {
                    override val currentAccount = kotlinx.coroutines.flow.MutableStateFlow(null)
                    override val isAuthenticated = kotlinx.coroutines.flow.MutableStateFlow(false)

                    override suspend fun createAccountWithPasskey(
                        request: app.logdate.client.repository.account.AccountCreationRequest,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun authenticateWithPasskey(
                        username: String?,
                        adoptLocalData: Boolean,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.success(mockAccount)

                    override suspend fun checkUsernameAvailability(username: String): kotlin.Result<Boolean> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signOut(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun getCurrentAccount(): LogDateAccount? = null

                    override suspend fun getAccountInfo(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun refreshAuthentication(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun listPasskeys(): Result<List<PasskeyInfo>> = Result.success(emptyList())

                    override suspend fun deletePasskey(credentialId: String): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun createRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signInWithRestoreKey(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun deleteRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())
                }
            val useCase = AuthenticateWithPasskeyUseCase(mockRepository)

            // When
            val result = useCase()

            // Then
            assertTrue(result is AuthenticateWithPasskeyUseCase.Result.Success)
            assertEquals(mockAccount, result.account)
        }

    @Test
    fun `invoke with repository failure should return error`() =
        runTest {
            // Given
            val mockRepository =
                object : PasskeyAccountRepository {
                    override val currentAccount = kotlinx.coroutines.flow.MutableStateFlow(null)
                    override val isAuthenticated = kotlinx.coroutines.flow.MutableStateFlow(false)

                    override suspend fun createAccountWithPasskey(
                        request: app.logdate.client.repository.account.AccountCreationRequest,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun authenticateWithPasskey(
                        username: String?,
                        adoptLocalData: Boolean,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(Exception("USER_CANCELLED"))

                    override suspend fun checkUsernameAvailability(username: String): kotlin.Result<Boolean> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signOut(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun getCurrentAccount(): LogDateAccount? = null

                    override suspend fun getAccountInfo(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun refreshAuthentication(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun listPasskeys(): Result<List<PasskeyInfo>> = Result.success(emptyList())

                    override suspend fun deletePasskey(credentialId: String): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun createRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signInWithRestoreKey(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun deleteRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())
                }
            val useCase = AuthenticateWithPasskeyUseCase(mockRepository)

            // When
            val result = useCase("testuser")

            // Then
            assertTrue(result is AuthenticateWithPasskeyUseCase.Result.Error)
            assertEquals(AuthenticateWithPasskeyUseCase.AuthenticationError.PasskeyCancelled, result.error)
        }

    @Test
    fun `invoke with not supported error should map correctly`() =
        runTest {
            // Given
            val mockRepository =
                object : PasskeyAccountRepository {
                    override val currentAccount = kotlinx.coroutines.flow.MutableStateFlow(null)
                    override val isAuthenticated = kotlinx.coroutines.flow.MutableStateFlow(false)

                    override suspend fun createAccountWithPasskey(
                        request: app.logdate.client.repository.account.AccountCreationRequest,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun authenticateWithPasskey(
                        username: String?,
                        adoptLocalData: Boolean,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(Exception("NOT_SUPPORTED"))

                    override suspend fun checkUsernameAvailability(username: String): kotlin.Result<Boolean> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signOut(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun getCurrentAccount(): LogDateAccount? = null

                    override suspend fun getAccountInfo(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun refreshAuthentication(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun listPasskeys(): Result<List<PasskeyInfo>> = Result.success(emptyList())

                    override suspend fun deletePasskey(credentialId: String): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun createRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signInWithRestoreKey(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun deleteRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())
                }
            val useCase = AuthenticateWithPasskeyUseCase(mockRepository)

            // When
            val result = useCase("testuser")

            // Then
            assertTrue(result is AuthenticateWithPasskeyUseCase.Result.Error)
            assertEquals(AuthenticateWithPasskeyUseCase.AuthenticationError.PasskeyNotSupported, result.error)
        }

    /** A repository whose sign-in fails with [error], the way the API client reports failures. */
    private fun repositoryFailingWith(error: Throwable): PasskeyAccountRepository =
        object : PasskeyAccountRepository {
            override val currentAccount = kotlinx.coroutines.flow.MutableStateFlow(null)
            override val isAuthenticated = kotlinx.coroutines.flow.MutableStateFlow(false)

            override suspend fun createAccountWithPasskey(
                request: app.logdate.client.repository.account.AccountCreationRequest,
            ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(NotImplementedError())

            override suspend fun authenticateWithPasskey(
                username: String?,
                adoptLocalData: Boolean,
            ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(error)

            override suspend fun checkUsernameAvailability(username: String): kotlin.Result<Boolean> =
                kotlin.Result.failure(NotImplementedError())

            override suspend fun signOut(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

            override suspend fun getCurrentAccount(): LogDateAccount? = null

            override suspend fun getAccountInfo(): kotlin.Result<LogDateAccount> =
                kotlin.Result.failure(NotImplementedError())

            override suspend fun refreshAuthentication(): kotlin.Result<Unit> =
                kotlin.Result.failure(NotImplementedError())

            override suspend fun listPasskeys(): Result<List<PasskeyInfo>> = Result.success(emptyList())

            override suspend fun deletePasskey(credentialId: String): kotlin.Result<Unit> =
                kotlin.Result.failure(NotImplementedError())

            override suspend fun createRestoreKey(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

            override suspend fun signInWithRestoreKey(): kotlin.Result<LogDateAccount> =
                kotlin.Result.failure(NotImplementedError())

            override suspend fun deleteRestoreKey(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())
        }

    private suspend fun signInError(error: Throwable): AuthenticateWithPasskeyUseCase.AuthenticationError {
        val result = AuthenticateWithPasskeyUseCase(repositoryFailingWith(error))("testuser")
        return assertIs<AuthenticateWithPasskeyUseCase.Result.Error>(result).error
    }

    @Test
    fun `a sign-in request that never reached LogDate Cloud is a network error`() =
        runTest {
            val error =
                PasskeyApiException(
                    PasskeyApiErrorCodes.NETWORK_ERROR,
                    "Failed to begin authentication",
                    Exception("No route to host"),
                )

            assertEquals(AuthenticateWithPasskeyUseCase.AuthenticationError.NetworkError, signInError(error))
        }

    @Test
    fun `LogDate Cloud not answering is reported as unavailable`() =
        runTest {
            val error = PasskeyApiException(PasskeyApiErrorCodes.SERVER_UNAVAILABLE, "LogDate Cloud answered HTTP 504")

            assertEquals(AuthenticateWithPasskeyUseCase.AuthenticationError.ServerUnavailable, signInError(error))
        }

    @Test
    fun `an account the server does not have is reported as not found`() =
        runTest {
            val error = PasskeyApiException(PasskeyApiErrorCodes.ACCOUNT_NOT_FOUND, "No account")

            assertEquals(AuthenticateWithPasskeyUseCase.AuthenticationError.AccountNotFound, signInError(error))
        }

    @Test
    fun `invoke with network error should map correctly`() =
        runTest {
            // Given
            val mockRepository =
                object : PasskeyAccountRepository {
                    override val currentAccount = kotlinx.coroutines.flow.MutableStateFlow(null)
                    override val isAuthenticated = kotlinx.coroutines.flow.MutableStateFlow(false)

                    override suspend fun createAccountWithPasskey(
                        request: app.logdate.client.repository.account.AccountCreationRequest,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun authenticateWithPasskey(
                        username: String?,
                        adoptLocalData: Boolean,
                    ): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(Exception("NETWORK_ERROR: Connection failed"))

                    override suspend fun checkUsernameAvailability(username: String): kotlin.Result<Boolean> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signOut(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun getCurrentAccount(): LogDateAccount? = null

                    override suspend fun getAccountInfo(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun refreshAuthentication(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun listPasskeys(): Result<List<PasskeyInfo>> = Result.success(emptyList())

                    override suspend fun deletePasskey(credentialId: String): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun createRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signInWithRestoreKey(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun deleteRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())
                }
            val useCase = AuthenticateWithPasskeyUseCase(mockRepository)

            // When
            val result = useCase("testuser")

            // Then
            assertTrue(result is AuthenticateWithPasskeyUseCase.Result.Error)
            assertEquals(AuthenticateWithPasskeyUseCase.AuthenticationError.NetworkError, result.error)
        }

    @Test
    fun `invoke with unexpected exception should return unknown error`() =
        runTest {
            // Given
            val mockRepository =
                object : PasskeyAccountRepository {
                    override val currentAccount = kotlinx.coroutines.flow.MutableStateFlow(null)
                    override val isAuthenticated = kotlinx.coroutines.flow.MutableStateFlow(false)

                    override suspend fun createAccountWithPasskey(
                        request: app.logdate.client.repository.account.AccountCreationRequest,
                    ): kotlin.Result<LogDateAccount> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun authenticateWithPasskey(
                        username: String?,
                        adoptLocalData: Boolean,
                    ): kotlin.Result<LogDateAccount> = throw RuntimeException("Unexpected error")

                    override suspend fun checkUsernameAvailability(username: String): kotlin.Result<Boolean> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signOut(): kotlin.Result<Unit> = kotlin.Result.failure(NotImplementedError())

                    override suspend fun getCurrentAccount(): LogDateAccount? = null

                    override suspend fun getAccountInfo(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun refreshAuthentication(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun listPasskeys(): Result<List<PasskeyInfo>> = Result.success(emptyList())

                    override suspend fun deletePasskey(credentialId: String): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun createRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun signInWithRestoreKey(): kotlin.Result<LogDateAccount> =
                        kotlin.Result.failure(NotImplementedError())

                    override suspend fun deleteRestoreKey(): kotlin.Result<Unit> =
                        kotlin.Result.failure(NotImplementedError())
                }
            val useCase = AuthenticateWithPasskeyUseCase(mockRepository)

            // When
            val result = useCase("testuser")

            // Then
            assertTrue(result is AuthenticateWithPasskeyUseCase.Result.Error)
            val error = assertIs<AuthenticateWithPasskeyUseCase.AuthenticationError.Unknown>(result.error)
            assertEquals("Unexpected error", error.message)
        }
}
