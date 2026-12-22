package app.logdate.feature.stickers.maker.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.stickerkit.StickerOutline
import app.logdate.feature.stickers.maker.PreparingStep
import app.logdate.feature.stickers.maker.StickerMakerError
import app.logdate.feature.stickers.maker.StickerMakerState
import app.logdate.shared.model.stickers.StickerStyle
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class StickerMakerContentTest {
    private val stickerId = Uuid.random()

    /** Made inside a test, because Compose can only create a bitmap once a scene has opened. */
    private val saved by lazy {
        StickerMakerState.Saved(stickerId, ImageBitmap(4, 4), StickerOutline(FloatArray(0)), StickerStyle.Default)
    }

    @Test
    fun savedOffersShareOnlyWhenTheHostCanShare() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var shared: Uuid? = null
            setContent {
                LogDateTheme {
                    StickerMakerContent(saved, StickerMakerActions(onShare = { shared = it }), onClose = {})
                }
            }

            onNodeWithTag(SHARE_TAG).performClick()

            assertEquals(stickerId, shared)
        }

    @Test
    fun savedHasNoShareWithoutAHostAction() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent { LogDateTheme { StickerMakerContent(saved, StickerMakerActions(), onClose = {}) } }

            onAllNodesWithTag(SHARE_TAG).assertCountEquals(0)
        }

    @Test
    fun aFailureOffersRetryOnlyWhenRetryCanHelp() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var retried = false
            setContent {
                LogDateTheme {
                    StickerMakerContent(
                        StickerMakerState.Failed(StickerMakerError.SaveFailed, canRetry = true),
                        StickerMakerActions(onRetry = { retried = true }),
                        onClose = {},
                    )
                }
            }

            onNodeWithTag(RETRY_TAG).performClick()

            assertEquals(true, retried)
        }

    @Test
    fun aFailureThatRetryCannotFixHasNoRetry() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme {
                    StickerMakerContent(
                        StickerMakerState.Failed(StickerMakerError.PhotoUnreadable, canRetry = false),
                        StickerMakerActions(onChoosePhoto = {}),
                        onClose = {},
                    )
                }
            }

            onAllNodesWithTag(RETRY_TAG).assertCountEquals(0)
            onAllNodesWithTag(START_OVER_TAG).assertCountEquals(1)
        }

    @Test
    fun aPhotoBeingAddedShowsProgressInsteadOfChoosePhoto() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme {
                    StickerMakerContent(
                        StickerMakerState.Preparing(PreparingStep.AddingPhoto),
                        StickerMakerActions(onChoosePhoto = {}),
                        onClose = {},
                    )
                }
            }

            onAllNodesWithTag(CHOOSE_PHOTO_TAG).assertCountEquals(0)
            onNodeWithText("Adding the photo…").assertExists()
        }
}
