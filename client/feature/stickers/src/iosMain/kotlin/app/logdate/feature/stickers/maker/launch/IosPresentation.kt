@file:OptIn(ExperimentalForeignApi::class)

package app.logdate.feature.stickers.maker.launch

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.posix.memcpy

/** The view controller on top, which presents the photo picker and the camera. */
internal fun topViewController(): UIViewController? {
    val app = UIApplication.sharedApplication

    @Suppress("DEPRECATION")
    val window =
        app.keyWindow
            ?: (app.windows.firstOrNull { (it as? UIWindow)?.isKeyWindow() == true } as? UIWindow)
    var controller: UIViewController = window?.rootViewController ?: return null
    while (true) controller = controller.presentedViewController ?: break
    return controller
}

internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { pinned -> memcpy(pinned.addressOf(0), this.bytes, length) }
    return bytes
}

/** MIME type for an image file extension; HEIC stays HEIC, which the media store keeps as it is. */
internal fun imageMimeType(extension: String): String =
    when (extension.lowercase()) {
        "png" -> "image/png"
        "heic", "heif" -> "image/heic"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        else -> "image/jpeg"
    }
