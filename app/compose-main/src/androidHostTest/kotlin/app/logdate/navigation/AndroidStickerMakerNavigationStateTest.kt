package app.logdate.navigation

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [30])
class AndroidStickerMakerNavigationStateTest : StickerMakerNavigationStateTest()
