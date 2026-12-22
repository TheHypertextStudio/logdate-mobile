package app.logdate.client.stickerkit

import androidx.compose.ui.ImageComposeScene

private val graphics by lazy { ImageComposeScene(width = 1, height = 1).close() }

internal actual fun startGraphics() = graphics
