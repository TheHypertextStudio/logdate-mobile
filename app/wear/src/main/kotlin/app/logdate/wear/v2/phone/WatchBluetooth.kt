package app.logdate.wear.v2.phone

import android.bluetooth.BluetoothManager
import android.content.Context
import io.github.aakira.napier.Napier

/** Whether this watch's Bluetooth is on, or null when the watch has no adapter or won't say. */
fun watchBluetoothEnabled(context: Context): Boolean? =
    try {
        context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled
    } catch (e: SecurityException) {
        Napier.w("Couldn't read whether Bluetooth is on", e)
        null
    }
