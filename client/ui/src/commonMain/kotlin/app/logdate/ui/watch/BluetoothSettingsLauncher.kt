package app.logdate.ui.watch

import androidx.compose.runtime.Composable

/** Opens the system's Bluetooth controls, or returns null where the platform has none to open. */
@Composable
expect fun rememberBluetoothSettingsLauncher(): (() -> Boolean)?
