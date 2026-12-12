package app.logdate.feature.core.settings.ui.watch

import app.logdate.client.sync.datalayer.v2.WearCompatibility
import app.logdate.client.sync.datalayer.v2.WearFeatures
import app.logdate.client.sync.peer.link.LinkProblem
import app.logdate.client.sync.peer.state.PeerLinkState
import app.logdate.client.sync.peer.state.WatchState

/**
 * Combines the phone's view of the connection with the watch's own report into a [WatchStatus].
 *
 * The watch's report counts only while version 2 is active, and each part of it only under the
 * feature that makes it meaningful: outbox counts under receipts, the library under the window, and
 * the link under cloud linking. A watch that publishes defaults it does not track yet lists none of
 * these, so none of its defaults reach the screen.
 */
object WatchStatusResolver {
    fun resolve(
        connection: WatchConnectionState,
        peer: WatchPeerSnapshot,
        windowDays: Int,
    ): WatchStatus? =
        when (connection) {
            WatchConnectionState.Loading -> {
                null
            }

            WatchConnectionState.Unavailable -> {
                WatchStatus.Unknown()
            }

            is WatchConnectionState.AppUnknown -> {
                WatchStatus.Unknown(
                    watchName = connection.watchName,
                    nodeId = connection.nodeId,
                    knownInstalled = connection.knownInstalled,
                    nearby = connection.isNearby,
                    availableWatches = connection.availableWatches,
                )
            }

            WatchConnectionState.NoPairedWatch -> {
                WatchStatus.NoWatch
            }

            WatchConnectionState.BluetoothOff -> {
                WatchStatus.BluetoothOff
            }

            is WatchConnectionState.AppNotResponding -> {
                WatchStatus.NeedsAttention(
                    watchName = connection.watchName,
                    nearby = connection.isNearby,
                    issue = WatchIssue.AppNotResponding,
                    nodeId = connection.nodeId,
                )
            }

            is WatchConnectionState.NeedsAssociation -> {
                needsAssociation(connection, peer)
            }

            WatchConnectionState.AssociationPending -> {
                WatchStatus.SettingUp(WatchSetupStep.ConfirmOnPhone())
            }

            is WatchConnectionState.AppNotInstalled -> {
                WatchStatus.NotInstalled(
                    watchName = connection.watchName,
                    nodeId = connection.nodeId,
                    nearby = connection.isNearby,
                    availableWatches = connection.availableWatches,
                )
            }

            is WatchConnectionState.Connected -> {
                installed(
                    connection.watchName,
                    nearby = true,
                    peer,
                    windowDays,
                    connection.nodeId,
                    connection.availableWatches,
                )
            }

            is WatchConnectionState.OutOfRange -> {
                installed(connection.watchName, nearby = false, peer, windowDays, connection.nodeId)
            }
        }

    private fun needsAssociation(
        connection: WatchConnectionState.NeedsAssociation,
        peer: WatchPeerSnapshot,
    ): WatchStatus {
        compatibilityIssue(peer.compatibility)?.let { issue ->
            return WatchStatus.NeedsAttention(
                watchName = connection.watchName,
                nearby = connection.isNearby,
                issue = issue,
                nodeId = connection.nodeId,
            )
        }
        return WatchStatus.SettingUp(
            step =
                connection.linking?.let { WatchSetupStep.Linking(connection.watchName, it.problem) }
                    ?: WatchSetupStep.PairWithPhone(connection.watchName),
            nodeId = connection.nodeId,
            nearby = connection.isNearby,
            availableWatches = connection.availableWatches,
        )
    }

    private fun installed(
        watchName: String,
        nearby: Boolean,
        peer: WatchPeerSnapshot,
        windowDays: Int,
        nodeId: String?,
        availableWatches: List<DiscoveredWatch> = emptyList(),
    ): WatchStatus {
        compatibilityIssue(peer.compatibility)?.let { issue ->
            return WatchStatus.NeedsAttention(watchName = watchName, nearby = nearby, issue = issue, nodeId = nodeId)
        }
        if (!peer.v2Active) {
            return WatchStatus.Ready(
                watchName = watchName,
                nearby = nearby,
                nodeId = nodeId,
                watchVersion = peer.watchVersion,
                phoneVersion = peer.phoneVersion,
                availableWatches = availableWatches,
            )
        }
        val watch = peer.watch
        val features = peer.features
        issue(
            watch,
            features,
            peer.relinkFailing,
        )?.let {
            return WatchStatus.NeedsAttention(watchName = watchName, nearby = nearby, issue = it, nodeId = nodeId)
        }
        return WatchStatus.Ready(
            watchName = watchName,
            nearby = nearby,
            link = linkLine(watch, features),
            sync = watch?.takeIf { WearFeatures.RECEIPTS in features }?.let { WatchSyncLine(waiting = it.outboxCount) },
            window = WatchWindowLine(days = windowDays).takeIf { WearFeatures.WINDOW in features },
            capabilities = features,
            nodeId = nodeId,
            watchVersion = peer.watchVersion,
            phoneVersion = peer.phoneVersion,
            availableWatches = availableWatches,
        )
    }

    private fun compatibilityIssue(compatibility: WearCompatibility): WatchIssue? =
        when (compatibility) {
            is WearCompatibility.WatchUpdateRequired -> {
                WatchIssue.WatchUpdateRequired(compatibility.watchVersion, compatibility.phoneVersion)
            }

            is WearCompatibility.PhoneUpdateRequired -> {
                WatchIssue.PhoneUpdateRequired(compatibility.watchVersion, compatibility.phoneVersion)
            }

            is WearCompatibility.Compatible -> {
                null
            }
        }

    private fun issue(
        watch: WatchState?,
        features: Set<String>,
        relinkFailing: Boolean,
    ): WatchIssue? {
        if (watch == null) return null
        // A sign-in that ran out is renewed by this phone on its own, unless that renewal is failing.
        if (WearFeatures.LINK_CLOUD in features &&
            watch.link == PeerLinkState.NEEDS_RELINK &&
            (watch.linkProblem != LinkProblem.SESSION_EXPIRED.name || relinkFailing)
        ) {
            return WatchIssue.SetUpAgain
        }
        if (WearFeatures.RECEIPTS in features &&
            watch.deadLetterCount > 0
        ) {
            return WatchIssue.CapturesNotSent(watch.deadLetterCount)
        }
        return null
    }

    private fun linkLine(
        watch: WatchState?,
        features: Set<String>,
    ): WatchLinkLine? {
        if (watch == null || WearFeatures.LINK_CLOUD !in features) return null
        return when (watch.link) {
            PeerLinkState.PAIRED -> WatchLinkLine.THROUGH_PHONE
            PeerLinkState.LINKED -> WatchLinkLine.ON_ITS_OWN
            PeerLinkState.UNLINKED, PeerLinkState.NEEDS_RELINK -> null
        }
    }
}
