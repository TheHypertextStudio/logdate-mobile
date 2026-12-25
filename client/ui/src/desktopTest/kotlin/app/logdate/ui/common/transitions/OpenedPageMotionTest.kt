@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package app.logdate.ui.common.transitions

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import app.logdate.ui.LocalNavAnimatedVisibilityScope
import app.logdate.ui.LocalSharedTransitionScope
import app.logdate.ui.platform.LocalReduceMotionOverride
import app.logdate.ui.theme.LogDateTheme
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
class OpenedPageMotionTest {
    @Test
    fun `openedPageBounds composes cleanly without shared transition scopes`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val key = TransitionKeys.noteViewerTransition(Uuid.parse("9a84eb26-76db-46fe-8cc3-440d66e6546a"))
            setContent {
                LogDateTheme(dynamicColor = false) {
                    Box(Modifier.size(120.dp).openedPageBounds(key, remeasureToBounds = true)) {
                        Text("Card")
                    }
                }
            }
            onNodeWithText("Card").assertIsDisplayed()
        }

    @Test
    fun `openedPageBounds animates note viewer bounds when motion is enabled`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val noteId = Uuid.parse("29db2994-e5aa-4dce-a502-aee9c1ec0e2e")
            val key = TransitionKeys.noteViewerTransition(noteId)
            var opened by mutableStateOf(false)
            var transitionActive = false
            mainClock.autoAdvance = false

            setContent {
                LogDateTheme(dynamicColor = false) {
                    CompositionLocalProvider(LocalReduceMotionOverride provides false) {
                        SharedTransitionLayout {
                            transitionActive = isTransitionActive
                            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                                AnimatedContent(opened) { isDetail ->
                                    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                        if (isDetail) {
                                            Box(Modifier.fillMaxSize().openedPageBounds(key, remeasureToBounds = true)) {
                                                Text("Entry Detail")
                                            }
                                        } else {
                                            Box(Modifier.size(140.dp).openedPageBounds(key, remeasureToBounds = true)) {
                                                Text("Timeline Card")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            mainClock.advanceTimeByFrame()
            onNodeWithText("Timeline Card").assertIsDisplayed()

            runOnIdle { opened = true }
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(100)
            assertTrue(transitionActive, "Expected shared-bounds transition to be active mid-flight")

            mainClock.advanceTimeBy(600)
            waitForIdle()
            assertFalse(transitionActive, "Expected shared-bounds transition to settle")
            onNodeWithText("Entry Detail").assertIsDisplayed()
        }

    @Test
    fun `openedPageBounds settles cleanly when reduced motion is enabled`() =
        runSkikoComposeUiTest(size = Size(390f, 780f)) {
            val noteId = Uuid.parse("8d77ff2e-8ece-4bfc-a65a-c3c7a66f312a")
            val key = TransitionKeys.noteViewerTransition(noteId)
            var opened by mutableStateOf(false)

            setContent {
                LogDateTheme(dynamicColor = false) {
                    CompositionLocalProvider(LocalReduceMotionOverride provides true) {
                        SharedTransitionLayout {
                            CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                                AnimatedContent(opened) { isDetail ->
                                    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                                        if (isDetail) {
                                            Box(Modifier.fillMaxSize().openedPageBounds(key, remeasureToBounds = true)) {
                                                Text("Entry Detail")
                                            }
                                        } else {
                                            Box(Modifier.size(140.dp).openedPageBounds(key, remeasureToBounds = true)) {
                                                Text("Timeline Card")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            onNodeWithText("Timeline Card").assertIsDisplayed()
            runOnIdle { opened = true }
            waitForIdle()
            onNodeWithText("Entry Detail").assertIsDisplayed()
        }
}
