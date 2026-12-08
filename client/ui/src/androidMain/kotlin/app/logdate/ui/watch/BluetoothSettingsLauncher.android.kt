package app.logdate.ui.watch

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.aakira.napier.Napier

@Composable
actual fun rememberBluetoothSettingsLauncher(): (() -> Boolean)? {
    val context = LocalContext.current
    return remember(context) { { openBluetoothSettings(context) } }
}

private fun openBluetoothSettings(context: Context): Boolean =
    try {
        context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (failure: Exception) {
        Napier.w("Could not open Bluetooth settings", failure)
        false
    }
