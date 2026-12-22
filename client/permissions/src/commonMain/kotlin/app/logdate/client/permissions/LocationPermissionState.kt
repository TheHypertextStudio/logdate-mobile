package app.logdate.client.permissions

import androidx.compose.runtime.Composable

/**
 * Represents the state of location permission.
 *
 * @property needsDisclosure whether the screen must explain background location before it calls
 * [requestPermission]. Google Play requires this on Android; iOS shows its own purpose text.
 */
data class LocationPermissionState(
    val hasPermission: Boolean,
    val shouldShowRationale: Boolean,
    val permissionRequested: Boolean,
    val isRequestInFlight: Boolean,
    val requestPermission: () -> Unit,
    val needsDisclosure: Boolean = false,
)

/**
 * Remembers the location permission state for the current platform.
 */
@Composable
expect fun rememberLocationPermissionState(): LocationPermissionState
