package app.logdate.feature.editor.ui.video

import android.view.accessibility.CaptioningManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** The caption settings someone chose for their whole phone: whether captions are on, and how they look. */
internal data class PhoneCaptionPreference(
    val enabled: Boolean = false,
    val look: CaptionLook = CaptionLook(),
)

/** Follows Android's caption preferences, so a video here matches every other player on the phone. */
@Composable
internal fun rememberPhoneCaptionPreference(): PhoneCaptionPreference {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(CaptioningManager::class.java) }
    var preference by remember(manager) { mutableStateOf(manager?.preference() ?: PhoneCaptionPreference()) }
    DisposableEffect(manager) {
        val listener =
            object : CaptioningManager.CaptioningChangeListener() {
                override fun onEnabledChanged(enabled: Boolean) = refresh()

                override fun onFontScaleChanged(fontScale: Float) = refresh()

                override fun onUserStyleChanged(userStyle: CaptioningManager.CaptionStyle) = refresh()

                private fun refresh() {
                    preference = manager?.preference() ?: PhoneCaptionPreference()
                }
            }
        manager?.addCaptioningChangeListener(listener)
        onDispose { manager?.removeCaptioningChangeListener(listener) }
    }
    return preference
}

private fun CaptioningManager.preference(): PhoneCaptionPreference {
    // Android keeps a style and size even while captions are off, so they apply only once they are on.
    if (!isEnabled) return PhoneCaptionPreference()
    val style = userStyle
    return PhoneCaptionPreference(
        enabled = true,
        look =
            CaptionLook(
                ink = if (style.hasForegroundColor()) Color(style.foregroundColor) else Color.Unspecified,
                background = if (style.hasBackgroundColor()) Color(style.backgroundColor) else Color.Unspecified,
                textScale = fontScale,
            ),
    )
}
