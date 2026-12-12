package app.logdate.shared.config

import app.logdate.shared.model.ServerDescriptor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Repository for managing LogDate configuration that can be updated at runtime
 */
interface LogDateConfigRepository {
    val backendUrl: StateFlow<String>
    val apiVersion: StateFlow<String>
    val apiBaseUrl: Flow<String>
    val localServerAddress: StateFlow<String>
    val serverDescriptor: StateFlow<ServerDescriptor?>

    suspend fun updateBackendUrl(url: String)

    suspend fun updateApiVersion(version: String)

    suspend fun updateLocalServerAddress(address: String)

    suspend fun updateServerDescriptor(descriptor: ServerDescriptor?)

    suspend fun resetToDefaults()

    fun getCurrentBackendUrl(): String

    fun getCurrentApiBaseUrl(): String

    fun getCurrentServerDescriptor(): ServerDescriptor?
}

/**
 * Default implementation of LogDateConfigRepository
 */
class DefaultLogDateConfigRepository(
    initialBackendUrl: String = DEFAULT_BACKEND_URL,
    initialApiVersion: String = DEFAULT_API_VERSION,
    initialLocalServerAddress: String = DEFAULT_LOCAL_SERVER_ADDRESS,
    private val privacyEpoch: PrivacyScopeEpoch? = null,
) : LogDateConfigRepository {
    companion object {
        /**
         * Default cloud API host. Single source of truth lives in `shared/config`'s build config
         * (the `logdate.backendUrl` Gradle property), so production and any per-build override flow
         * from one place instead of a buried literal.
         */
        val DEFAULT_BACKEND_URL: String = BuildConfig.DEFAULT_BACKEND_URL
        const val DEFAULT_API_VERSION = "v1"
        const val DEFAULT_LOCAL_SERVER_ADDRESS = "localhost:8765"

        /**
         * Web OAuth client ID Google ID tokens are issued for ("Sign in with Google"). Blank when
         * Google sign-in is not configured for this build, in which case the client hides the option.
         */
        val GOOGLE_SERVER_CLIENT_ID: String = BuildConfig.GOOGLE_SERVER_CLIENT_ID
    }

    private val selectionMutex = Mutex()
    private val _backendUrl = MutableStateFlow(initialBackendUrl)
    private val _apiVersion = MutableStateFlow(initialApiVersion)
    private val _localServerAddress = MutableStateFlow(initialLocalServerAddress)
    private val _serverDescriptor = MutableStateFlow<ServerDescriptor?>(null)

    override val backendUrl: StateFlow<String> = _backendUrl.asStateFlow()
    override val apiVersion: StateFlow<String> = _apiVersion.asStateFlow()
    override val localServerAddress: StateFlow<String> = _localServerAddress.asStateFlow()
    override val serverDescriptor: StateFlow<ServerDescriptor?> = _serverDescriptor.asStateFlow()

    override val apiBaseUrl: Flow<String> =
        combine(
            backendUrl,
            apiVersion,
        ) { url, version ->
            "${url.trimEnd('/')}/api/$version"
        }

    override suspend fun updateBackendUrl(url: String) {
        val cleanUrl = url.trimEnd('/')
        val normalizedUrl =
            if (cleanUrl.startsWith("http")) {
                cleanUrl
            } else {
                "https://$cleanUrl"
            }
        selectionMutex.withLock {
            changeSelection(_backendUrl.value != normalizedUrl) {
                if (_serverDescriptor.value?.serverOrigin != normalizedUrl) _serverDescriptor.value = null
                _backendUrl.value = normalizedUrl
            }
        }
    }

    override suspend fun updateApiVersion(version: String) =
        selectionMutex.withLock {
            changeSelection(_apiVersion.value != version) { _apiVersion.value = version }
        }

    override suspend fun updateLocalServerAddress(address: String) {
        _localServerAddress.value = address
    }

    override suspend fun updateServerDescriptor(descriptor: ServerDescriptor?) {
        selectionMutex.withLock {
            if (descriptor == null || descriptor.serverOrigin.trimEnd('/') == _backendUrl.value) {
                changeSelection(descriptorSecurity(_serverDescriptor.value) != descriptorSecurity(descriptor)) {
                    _serverDescriptor.value = descriptor
                }
            }
        }
    }

    override suspend fun resetToDefaults() =
        selectionMutex.withLock {
            changeSelection(
                _backendUrl.value != DEFAULT_BACKEND_URL || _apiVersion.value != DEFAULT_API_VERSION ||
                    _serverDescriptor.value != null,
            ) {
                _serverDescriptor.value = null
                _backendUrl.value = DEFAULT_BACKEND_URL
                _apiVersion.value = DEFAULT_API_VERSION
                _localServerAddress.value = DEFAULT_LOCAL_SERVER_ADDRESS
            }
        }

    private fun descriptorSecurity(descriptor: ServerDescriptor?): List<Any?> =
        listOf(
            descriptor?.serverOrigin?.trimEnd('/'),
            descriptor?.apiBaseUrl?.trimEnd('/'),
            descriptor?.passkey?.rpId,
            descriptor?.hasCapability(app.logdate.shared.model.ServerCapability.AUTH_PASSKEY),
            descriptor?.hasProtocolFeature(app.logdate.shared.model.ServerProtocolFeature.CANONICAL_OWNER_BINDING_V1),
        )

    private suspend fun changeSelection(
        changed: Boolean,
        publish: suspend () -> Unit,
    ) {
        val epoch = privacyEpoch
        if (epoch == null) publish() else epoch.transition(changed, publish)
    }

    override fun getCurrentBackendUrl(): String = _backendUrl.value

    override fun getCurrentApiBaseUrl(): String = "${getCurrentBackendUrl()}/api/${_apiVersion.value}"

    override fun getCurrentServerDescriptor(): ServerDescriptor? =
        _serverDescriptor.value?.takeIf { it.serverOrigin.trimEnd('/') == _backendUrl.value }
}
