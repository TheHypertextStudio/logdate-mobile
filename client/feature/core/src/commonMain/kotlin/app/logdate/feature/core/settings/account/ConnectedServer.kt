package app.logdate.feature.core.settings.account

import app.logdate.client.networking.ServerDiscoveryClient
import app.logdate.client.networking.ServerHealthChecker
import app.logdate.shared.config.DefaultLogDateConfigRepository
import app.logdate.shared.config.LogDateConfigRepository
import app.logdate.shared.model.ServerCapability
import app.logdate.shared.model.ServerProtocolFeature
import io.github.aakira.napier.Napier
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The server this device's account lives on.
 *
 * @property displayName the name the server gives itself, or `null` before it has been asked
 * @property publishesIdentityChanges whether AT Protocol identity changes made here reach the PLC
 *   directory, so identity tools that depend on that can be offered
 * @property supportsRecoveryKeys whether people can register their own recovery key on their
 *   identity here and use it to replace the server's key
 * @property supportsAtprotoIdentity whether the server advertises AT Protocol identity support
 */
data class ConnectedServerInfo(
    val origin: String,
    val displayName: String?,
    val isLogDateCloud: Boolean,
    val publishesIdentityChanges: Boolean,
    val supportsRecoveryKeys: Boolean = false,
    val supportsAtprotoIdentity: Boolean = false,
) {
    /** The origin without its scheme, as a person would type it. */
    val host: String get() = origin.substringAfter("://").trimEnd('/')
}

/** Whether the connected server answered the last time it was asked. */
sealed interface ServerHealth {
    data class Reachable(
        val version: String?,
    ) : ServerHealth

    data object Unreachable : ServerHealth
}

/** Reads the connected server and asks it for an up-to-date description of itself. */
interface ConnectedServer {
    val info: Flow<ConnectedServerInfo>

    /**
     * Checks that the server answers and refreshes what it says it supports. The saved description
     * is otherwise only fetched when a server is chosen, so capabilities added later would never
     * reach this device.
     */
    suspend fun refresh(): ServerHealth
}

class DefaultConnectedServer(
    private val configRepository: LogDateConfigRepository,
    private val healthChecker: ServerHealthChecker,
    private val discoveryClient: ServerDiscoveryClient,
) : ConnectedServer {
    override val info: Flow<ConnectedServerInfo> =
        combine(configRepository.backendUrl, configRepository.serverDescriptor) { backendUrl, descriptor ->
            val currentDescriptor = descriptor?.takeIf { it.serverOrigin.trimEnd('/') == backendUrl }
            ConnectedServerInfo(
                origin = backendUrl,
                displayName = currentDescriptor?.displayName,
                isLogDateCloud = backendUrl == DefaultLogDateConfigRepository.DEFAULT_BACKEND_URL,
                publishesIdentityChanges =
                    currentDescriptor?.hasProtocolFeature(ServerProtocolFeature.ATPROTO_PLC_PUBLISHING_V1) == true,
                supportsRecoveryKeys =
                    currentDescriptor?.hasProtocolFeature(ServerProtocolFeature.ATPROTO_RECOVERY_KEYS_V1) == true,
                supportsAtprotoIdentity =
                    currentDescriptor?.hasCapability(ServerCapability.ATPROTO_IDENTITY) == true,
            )
        }

    override suspend fun refresh(): ServerHealth =
        coroutineScope {
            val origin = configRepository.getCurrentBackendUrl()
            launch {
                discoveryClient
                    .discoverServer(origin)
                    .onSuccess { descriptor -> configRepository.updateServerDescriptor(descriptor) }
                    .onFailure { Napier.w("Server description refresh failed") }
            }
            healthChecker
                .checkServerHealth(origin)
                .fold(
                    onSuccess = {
                        if (origin == configRepository.getCurrentBackendUrl()) {
                            ServerHealth.Reachable(it.version)
                        } else {
                            ServerHealth.Unreachable
                        }
                    },
                    onFailure = {
                        Napier.w("Server health check failed")
                        ServerHealth.Unreachable
                    },
                )
        }
}
