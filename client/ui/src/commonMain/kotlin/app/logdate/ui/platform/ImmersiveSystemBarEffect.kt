package app.logdate.ui.platform

import androidx.compose.runtime.Composable

/**
 * Fits the system bars to a dark, full-screen view. Their icons turn light, and the bars leave the screen
 * while [barsVisible] is false. Everything is put back when the view goes away.
 *
 * Someone can still swipe in from the edge to see hidden bars for a moment. No-op outside Android.
 */
@Suppress("ktlint:standard:function-naming")
@Composable
expect fun ImmersiveSystemBarEffect(barsVisible: Boolean = true)
