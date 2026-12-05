package app.logdate.client.e2e

import android.view.Window
import android.view.WindowManager

/**
 * Gives a test Activity the `adjustResize` soft input mode that MainActivity declares in its
 * manifest, so the keyboard resizes the window instead of panning it.
 *
 * SOFT_INPUT_ADJUST_RESIZE is deprecated in favor of edge-to-edge IME insets, but an Activity with
 * an unspecified mode can still be panned, and the manifest attribute this mirrors has no
 * replacement either. Remove the suppression with this function once these tests host their
 * content in an Activity that declares adjustResize in the test manifest.
 */
@Suppress("DEPRECATION")
internal fun Window.matchMainActivitySoftInputMode() {
    setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
}
