package app.logdate.feature.editor.ui.video

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.os.RemoteException
import android.util.Rational
import androidx.media3.common.Player
import io.github.aakira.napier.Napier

private const val MIN_PIP_ASPECT_RATIO = 1f / 2.39f
private const val MAX_PIP_ASPECT_RATIO = 2.39f
private const val PIP_RATIO_DENOMINATOR = 10_000

internal fun keepVideoVisibleWhilePaused(
    activity: Activity?,
    player: Player,
    aspectRatio: Rational,
): Boolean {
    if (activity == null) return false
    if (
        shouldKeepVideoVisibleOnPause(
            isInPictureInPictureMode = activity.isInPictureInPictureMode,
            isInMultiWindowMode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInMultiWindowMode,
        )
    ) {
        return true
    }
    if (!player.isPlaying) return false
    return enterVideoPictureInPicture(
        activity = activity,
        aspectRatio = aspectRatio,
    )
}

internal fun shouldKeepVideoVisibleOnPause(
    isInPictureInPictureMode: Boolean,
    isInMultiWindowMode: Boolean,
): Boolean = isInPictureInPictureMode || isInMultiWindowMode

internal fun shouldUpdateVideoPictureInPictureParams(
    isDestroyed: Boolean,
    isFinishing: Boolean,
): Boolean = !isDestroyed && !isFinishing

internal fun updateVideoPictureInPictureParams(
    activity: Activity?,
    aspectRatio: Rational,
    autoEnterEnabled: Boolean,
) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || activity == null) return
    if (!shouldUpdateVideoPictureInPictureParams(activity.isDestroyed, activity.isFinishing)) return
    try {
        activity.setPictureInPictureParams(
            buildVideoPictureInPictureParams(
                aspectRatio = aspectRatio,
                autoEnterEnabled = autoEnterEnabled,
            ),
        )
    } catch (e: RemoteException) {
        Napier.w("Could not update video picture-in-picture params", e)
    } catch (e: IllegalStateException) {
        Napier.w("Could not update video picture-in-picture params", e)
    } catch (e: IllegalArgumentException) {
        Napier.w("Could not update video picture-in-picture params with ratio $aspectRatio", e)
    }
}

internal fun enterVideoPictureInPicture(
    activity: Activity,
    aspectRatio: Rational,
): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false

    return try {
        activity.enterPictureInPictureMode(
            buildVideoPictureInPictureParams(
                aspectRatio = aspectRatio,
                autoEnterEnabled = false,
            ),
        )
        true
    } catch (e: IllegalStateException) {
        Napier.w("Could not enter video picture-in-picture mode", e)
        false
    } catch (e: IllegalArgumentException) {
        Napier.w("Could not enter video picture-in-picture mode with ratio $aspectRatio", e)
        false
    }
}

private fun buildVideoPictureInPictureParams(
    aspectRatio: Rational,
    autoEnterEnabled: Boolean,
): PictureInPictureParams {
    val builder =
        PictureInPictureParams
            .Builder()
            .setAspectRatio(aspectRatio)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        builder.setAutoEnterEnabled(autoEnterEnabled)
    }

    return builder.build()
}

internal fun Float.toPictureInPictureRatio(): Rational {
    val boundedRatio = coerceIn(MIN_PIP_ASPECT_RATIO, MAX_PIP_ASPECT_RATIO)
    val width = (boundedRatio * PIP_RATIO_DENOMINATOR).toInt().coerceAtLeast(1)
    return Rational(width, PIP_RATIO_DENOMINATOR)
}
