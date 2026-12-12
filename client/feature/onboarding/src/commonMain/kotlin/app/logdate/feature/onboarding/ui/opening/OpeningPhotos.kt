package app.logdate.feature.onboarding.ui.opening

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.rememberResourceEnvironment

/**
 * The scene's photos, decoded before the pieces are dealt.
 *
 * Read on the main thread as each piece first composed, the photos took long enough to make the
 * deal's first frames late. A scene that deals decodes them all off the main thread first; a
 * scene that holds still (a screenshot, or reduced motion) reads them as it draws, so its first
 * frame already has them.
 *
 * @property ready whether the pieces can be dealt.
 * @property preloading whether a photo that is not decoded yet is left blank rather than read on
 *   the spot. It is only blank while every piece is still off the table.
 */
@Immutable
internal class ScenePhotos(
    private val decoded: Map<DrawableResource, ImageBitmap>,
    val ready: Boolean,
    val preloading: Boolean,
) {
    operator fun get(drawable: DrawableResource): ImageBitmap? = decoded[drawable]

    companion object {
        val ReadAsDrawn = ScenePhotos(emptyMap(), ready = true, preloading = false)
        val Loading = ScenePhotos(emptyMap(), ready = false, preloading = true)
    }
}

internal val LocalScenePhotos = compositionLocalOf { ScenePhotos.ReadAsDrawn }

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun rememberScenePhotos(load: Boolean): ScenePhotos {
    val environment = rememberResourceEnvironment()
    val photos by produceState(if (load) ScenePhotos.Loading else ScenePhotos.ReadAsDrawn, load, environment) {
        if (!load) {
            value = ScenePhotos.ReadAsDrawn
            return@produceState
        }
        value =
            try {
                val decoded =
                    withContext(Dispatchers.Default) {
                        sceneDrawables().associateWith {
                            getDrawableResourceBytes(environment, it).decodeToImageBitmap()
                        }
                    }
                ScenePhotos(decoded, ready = true, preloading = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // The scene still deals; each photo is then read as its piece draws.
                Napier.w("Could not decode the opening's photos ahead of the deal", failure)
                ScenePhotos.ReadAsDrawn
            }
    }
    return photos
}
