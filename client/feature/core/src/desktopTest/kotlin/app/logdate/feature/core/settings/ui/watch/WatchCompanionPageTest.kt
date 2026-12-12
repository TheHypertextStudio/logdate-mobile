package app.logdate.feature.core.settings.ui.watch

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import app.logdate.feature.core.settings.ui.watch.DiscoveredWatch
import app.logdate.feature.core.settings.ui.watch.WatchIssue
import app.logdate.feature.core.settings.ui.watch.WatchLinkLine
import app.logdate.feature.core.settings.ui.watch.WatchLinkProblem
import app.logdate.feature.core.settings.ui.watch.WatchSetupStep
import app.logdate.feature.core.settings.ui.watch.WatchStatus
import app.logdate.feature.core.settings.ui.watch.v2.WATCH_LINK_DEADLINE_MS
import app.logdate.feature.core.settings.ui.watch.v2.WATCH_SETUP_PRIMARY_SLOT_TAG
import app.logdate.feature.core.settings.ui.watch.v2.WATCH_SETUP_SECONDARY_SLOT_TAG
import app.logdate.feature.core.settings.ui.watch.v2.WatchCompanionPage
import app.logdate.feature.core.settings.ui.watch.v2.WatchCompanionPreferences
import app.logdate.feature.core.settings.ui.watch.v2.WatchCompanionSections
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.watch.WatchSetupProvider
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class WatchCompanionPageTest {
    @Test fun `setup action stays reachable at compact width and large text`() =
        runDesktopComposeUiTest(width = 320, height = 568) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                        WatchCompanionPage(
                            status = WatchStatus.NotInstalled("Pixel Watch"),
                            requestFailure = null,
                            onBack = {},
                            onAssociate = {},
                            onInstall = {},
                            onReminders = {},
                            onTiles = {},
                            onMicrophone = {},
                            onNotifications = {},
                            onDiagnostics = {},
                            onRemove = {},
                        )
                    }
                }
            }
            onNodeWithText("Install on watch").performScrollTo()
            val action = onNodeWithText("Install on watch").fetchSemanticsNode().boundsInRoot
            assertTrue(action.left >= 0f && action.right <= 320f, "Setup action overflows compact width: $action")
            saveScreenshot(onRoot().captureToImage(), "watch-setup-compact-large-text.png")
        }

    @Test fun `linking a watch shows progress, then the reason and one retry when it fails`() =
        runDesktopComposeUiTest(width = 411, height = 900) {
            var step by mutableStateOf(WatchSetupStep.Linking("Pixel Watch"))
            var retries = 0
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    WatchCompanionPage(
                        status = WatchStatus.SettingUp(step, "node"),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = { retries++ },
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                    )
                }
            }
            useThisWatch()
            onNodeWithText("Connecting").assertExists()
            onNodeWithText("Connect").assertDoesNotExist()
            onNodeWithText("Try again").assertDoesNotExist()

            step = WatchSetupStep.Linking("Pixel Watch", WatchLinkProblem.ANOTHER_ACCOUNT)
            waitForIdle()
            onNodeWithText("Another account").assertExists()
            onNodeWithText("Try again").performClick()
            assertEquals(1, retries)

            step = WatchSetupStep.Linking("Pixel Watch", WatchLinkProblem.REMOVED)
            waitForIdle()
            onNodeWithText("Set up again").performClick()
            assertEquals(2, retries)
        }

    @Test fun `without a paired watch the page offers setup and no watch settings`() =
        runDesktopComposeUiTest(width = 411, height = 900) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) {
                    WatchCompanionPage(
                        status = WatchStatus.NoWatch,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        setupLauncher = { true },
                    )
                }
            }
            onNodeWithText("LogDate on your wrist").assertExists()
            onNodeWithText("Record voice notes, mark moments, and replay memories on a Wear OS watch", substring = true)
                .assertExists()
            onNodeWithText("Set up watch").assertExists()
            onNodeWithText("Set up watch").assertIsEnabled()
            val art = onNodeWithTag("watch_setup_art").fetchSemanticsNode().boundsInRoot
            val title = onNodeWithText("LogDate on your wrist").fetchSemanticsNode().boundsInRoot
            val action = onNodeWithText("Set up watch").fetchSemanticsNode().boundsInRoot
            assertTrue(title.top < 200f, "The words should start at the top of the pane: $title")
            assertTrue(title.bottom <= art.top, "The picture should sit under the words: $art $title")
            assertTrue(art.bottom <= action.top, "The action should sit under the picture: $art $action")
            assertTrue(art.height > 300f, "The picture should use the room between the words and the action: $art")
            assertTrue(action.bottom > 800f, "The action should end the pane: $action")
            onNodeWithText("Check connection").assertDoesNotExist()
            onNodeWithText("Timeline history").assertDoesNotExist()
            onNodeWithText("Reminders").assertDoesNotExist()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-no-watch.png")
        }

    @Test fun `wide unpaired setup keeps the words, picture and action in one column`() =
        runDesktopComposeUiTest(width = 1100, height = 800) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.NoWatch,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        setupLauncher = { true },
                    )
                }
            }
            val art = onNodeWithTag("watch_setup_art").fetchSemanticsNode().boundsInRoot
            val title = onNodeWithText("LogDate on your wrist").fetchSemanticsNode().boundsInRoot
            val action = onNodeWithText("Set up watch").fetchSemanticsNode().boundsInRoot
            assertTrue(title.bottom <= art.top, "The picture should sit under the words: $art $title")
            assertTrue(art.bottom <= action.top, "The action should sit under the picture: $art $action")
            assertTrue(action.width <= 560f, "A wide window should not stretch the step across itself: $action")
            assertTrue(art.height > 300f, "The picture should use the room between the words and the action: $art")
            onNodeWithText("Check connection").assertDoesNotExist()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-no-watch-wide.png")
        }

    @Test fun `setup opens the selected watch companion path`() =
        runDesktopComposeUiTest(width = 411, height = 900) {
            var selected: WatchSetupProvider? = null
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.NoWatch,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        setupLauncher = { provider ->
                            selected = provider
                            true
                        },
                    )
                }
            }
            onNodeWithText("Set up watch").performClick()
            onNodeWithText("Google Pixel Watch").performClick()
            assertEquals(WatchSetupProvider.PIXEL, selected)
        }

    @Test fun `watch install confirms a sent Play request without extra setup copy`() =
        runDesktopComposeUiTest(width = 411, height = 900) {
            var installRequests = 0
            var installSent by mutableStateOf(false)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.NotInstalled("Pixel Watch"),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {
                            installRequests++
                            installSent = true
                        },
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        installRequestSent = installSent,
                    )
                }
            }
            saveScreenshot(onRoot().captureToImage(), "watch-setup-install.png")
            onNodeWithText("Install on watch").performClick()
            assertEquals(1, installRequests)
            waitForIdle()
            onNodeWithText("Finish on your watch").assertExists()
            onNodeWithText("Check your watch", substring = true).assertExists()
            onNodeWithText("Open on watch instead", substring = true).assertDoesNotExist()
            onNodeWithText("Check connection").assertDoesNotExist()
            onNodeWithText("Timeline history").assertDoesNotExist()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-install-sent.png")
        }

    @Test fun `wide companion keeps watch identity beside settings`() =
        runDesktopComposeUiTest(width = 1100, height = 900) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.Ready("Pixel Watch", true),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        preferences = { captureActions ->
                            WatchCompanionSections(
                                WatchCompanionPreferences(),
                                false,
                                false,
                                {},
                                {},
                                {},
                                {},
                                {},
                                captureActions = captureActions,
                            )
                        },
                    )
                }
            }
            val watch = onNodeWithText("Pixel Watch").fetchSemanticsNode().boundsInRoot
            val settings = onNodeWithText("Timeline history").fetchSemanticsNode().boundsInRoot
            val title = onNodeWithText("Watch").fetchSemanticsNode().boundsInRoot
            val leadingSection = onNodeWithText("Connection").fetchSemanticsNode().boundsInRoot
            saveScreenshot(onRoot().captureToImage(), "watch-companion-page-tablet.png")
            assertTrue(
                settings.left > watch.right,
                "Watch identity $watch and settings $settings should occupy separate panes",
            )
            assertTrue(
                abs(title.left - leadingSection.left) <= 1f,
                "Settings title $title should align with content $leadingSection",
            )
        }

    @Test fun `wide companion renders cleanly with onLibrary`() =
        runDesktopComposeUiTest(width = 1100, height = 900) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.Ready("Pixel Watch", true),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onLibrary = {},
                    )
                }
            }
            onNodeWithText("Timeline & audio").assertExists()
            onNodeWithText("On your watch").assertExists()
        }

    @Test fun `companion destinations are actionable through shared settings rows`() =
        runDesktopComposeUiTest(width = 411, height = 1600) {
            val actions = mutableListOf<String>()
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        WatchStatus.Ready("Pixel Watch", true),
                        null,
                        {},
                        {},
                        {},
                        onReminders = { actions += "reminders" },
                        onTiles = { actions += "tiles" },
                        onMicrophone = { actions += "microphone" },
                        onNotifications = { actions += "notifications" },
                        onDiagnostics = { actions += "diagnostics" },
                        onRemove = { actions += "remove" },
                        preferences = { captureActions ->
                            WatchCompanionSections(
                                WatchCompanionPreferences(),
                                false,
                                false,
                                {},
                                {},
                                {},
                                {},
                                {},
                                captureActions = captureActions,
                            )
                        },
                    )
                }
            }
            saveScreenshot(onRoot().captureToImage())
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Reminders"))
            onNodeWithText("Reminders").performClick()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Tiles & complications"))
            onNodeWithText("Tiles & complications").performClick()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Microphone"))
            onNodeWithText("Microphone").performClick()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Check connection"))
            onNodeWithText("Check connection").performClick()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Remove watch"))
            onNodeWithText("Remove watch").performClick()
            assertEquals(listOf("reminders", "tiles", "microphone", "diagnostics", "remove"), actions)
        }

    @Test
    fun `multiple discovered watches open a device chooser before device setup`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val selected = mutableListOf<String>()
            val watches =
                listOf(
                    DiscoveredWatch("watch-a", "Pixel Watch 3", isNearby = true, appInstalled = false),
                    DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = true),
                )
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status =
                            WatchStatus
                                .Unknown("Pixel Watch 3", "watch-a", knownInstalled = false, availableWatches = watches),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onSelectWatch = { selected += it },
                    )
                }
            }
            onNodeWithText("Find your watch").assertExists()
            onNodeWithText("Pixel Watch 3").assertExists()
            onNodeWithText("Galaxy Watch 7").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-choose-watch.png")

            onNodeWithText("Galaxy Watch 7").performClick()
            onNodeWithText("Use this watch").performClick()
            assertEquals(listOf("watch-b"), selected)
            onNodeWithText("Get LogDate").assertExists()
        }

    @Test
    fun `many discovered watches scroll smoothly to the bottom device and continue button`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val watches =
                (1..6).map { index ->
                    DiscoveredWatch(
                        nodeId = "watch-$index",
                        displayName = "Watch $index",
                        isNearby = index <= 4,
                        appInstalled = index % 2 == 0,
                    )
                }
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status =
                            WatchStatus
                                .Unknown("Watch 1", "watch-1", knownInstalled = false, availableWatches = watches),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                    )
                }
            }
            onNodeWithText("Find your watch").assertExists()
            onNodeWithText("Watch 6").performScrollTo()
            onNodeWithText("Watch 6").assertExists()
            onNodeWithText("Use this watch").performScrollTo()
            onNodeWithText("Use this watch").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-choose-watch-many.png")
        }

    @Test
    fun `an unverified watch starts on Find your watch, then offers one install action and Back returns to Find`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val confirmed = mutableListOf<String>()
            var backs = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.Unknown("Pixel Watch 4", "watch-a", knownInstalled = false),
                        requestFailure = null,
                        onBack = { backs++ },
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onConfirmMissing = { confirmed += it },
                        onOpenOnWatch = {},
                    )
                }
            }
            // The first thing anyone sees is the first step, never an install prompt for a watch they haven't picked.
            onNodeWithText("Find your watch").assertExists()
            onNodeWithText("Pixel Watch 4").assertExists()
            onNodeWithText("Get LogDate").assertDoesNotExist()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-find-watch.png")

            useThisWatch()
            onNodeWithTag("watch_setup_art").assertExists()
            onNodeWithText("Get LogDate").assertExists()
            onNodeWithText("Open on watch instead").assertDoesNotExist()
            onNodeWithText("Change watch").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-install-unverified.png")

            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            assertEquals(0, backs)
            onNodeWithText("Find your watch").assertExists()

            useThisWatch()
            onNodeWithText("Install on watch").performClick()
            assertEquals(listOf("watch-a"), confirmed)
            waitForIdle()
            onNodeWithText("Finish on your watch").assertExists()
        }

    @Test
    fun `a watch that is only reachable through the cloud can't be set up until it is nearby`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val selected = mutableListOf<String>()
            val farAway = DiscoveredWatch("old-watch", "Google Pixel Watch", isNearby = false, appInstalled = false)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status =
                            WatchStatus
                                .Unknown(
                                    "Google Pixel Watch",
                                    "old-watch",
                                    nearby = false,
                                    availableWatches = listOf(farAway),
                                ),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onSelectWatch = { selected += it },
                    )
                }
            }
            onNodeWithText("Find your watch").assertExists()
            onNodeWithText("Bring this watch close to your phone to set it up.").assertExists()
            onNodeWithText("Use this watch").assertIsNotEnabled()
            onNodeWithText("Get LogDate").assertDoesNotExist()
            assertEquals(emptyList(), selected)
        }

    @Test
    fun `bluetooth off asks to turn it on before naming any watch`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.BluetoothOff,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                    )
                }
            }
            onNodeWithText("Turn on Bluetooth").assertExists()
            onNodeWithText("Get LogDate").assertDoesNotExist()
            onNodeWithText("Google Pixel Watch", substring = true).assertDoesNotExist()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-bluetooth-off.png")
        }

    @Test
    fun `connecting gives up after its deadline, and Try again visibly starts over`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var retries = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.SettingUp(WatchSetupStep.Linking("Pixel Watch 4"), "watch-a"),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = { retries++ },
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                    )
                }
            }
            useThisWatch()
            onNodeWithText("Connecting").assertExists()
            onNodeWithText("Try again").assertDoesNotExist()

            mainClock.advanceTimeBy(WATCH_LINK_DEADLINE_MS + 1_000)
            waitForIdle()
            onNodeWithText("Can't connect").assertExists()
            onNodeWithText("Connecting").assertDoesNotExist()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-cant-connect.png")

            onNodeWithText("Try again").performClick()
            waitForIdle()
            assertEquals(1, retries)
            onNodeWithText("Connecting").assertExists()
            onNodeWithText("Try again").assertDoesNotExist()

            mainClock.advanceTimeBy(WATCH_LINK_DEADLINE_MS + 1_000)
            waitForIdle()
            onNodeWithText("Can't connect").assertExists()
        }

    @Test
    fun `a phone that already gave up shows the failure, and Try again shows a fresh attempt`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var retries = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status =
                            WatchStatus
                                .SettingUp(
                                    WatchSetupStep.Linking("Pixel Watch 4", WatchLinkProblem.RETRYING),
                                    "watch-a",
                                ),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = { retries++ },
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                    )
                }
            }
            useThisWatch()
            // Never "still connecting" beside a Try again button: the screen says it failed.
            onNodeWithText("Can't connect").assertExists()
            onNodeWithText("Still connecting", substring = true).assertDoesNotExist()
            onNodeWithText("Try again").performClick()
            waitForIdle()
            assertEquals(1, retries)
            onNodeWithText("Connecting").assertExists()
            onNodeWithText("Try again").assertDoesNotExist()
        }

    @Test
    fun `change watch from the Watch page opens Find your watch, and Back keeps the current watch`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val watches =
                listOf(
                    DiscoveredWatch("watch-a", "Pixel Watch 4", isNearby = true, appInstalled = true),
                    DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = false),
                )
            val selected = mutableListOf<String>()
            var backs = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status =
                            WatchStatus
                                .Ready("Pixel Watch 4", nearby = true, nodeId = "watch-a", availableWatches = watches),
                        requestFailure = null,
                        onBack = { backs++ },
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onSelectWatch = { selected += it },
                    )
                }
            }
            onNodeWithText("Change watch").performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Find your watch").assertExists()
            onNodeWithText("Galaxy Watch 7").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-change-watch.png")

            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            assertEquals(0, backs)
            onNodeWithText("Find your watch").assertDoesNotExist()
            onNodeWithText("Change watch").assertExists()

            onNodeWithText("Change watch").performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Galaxy Watch 7").performClick()
            useThisWatch()
            assertEquals(listOf("watch-a", "watch-b"), selected)
        }

    @Test
    fun `backing out of Change watch after choosing another watch goes back to the linked one`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val watches =
                listOf(
                    DiscoveredWatch("watch-a", "Pixel Watch 4", isNearby = true, appInstalled = true),
                    DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = false),
                )
            val linked =
                WatchStatus.Ready("Pixel Watch 4", nearby = true, nodeId = "watch-a", availableWatches = watches)
            var status by mutableStateOf<WatchStatus>(linked)
            var backs = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = status,
                        requestFailure = null,
                        onBack = { backs++ },
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onSelectWatch = { id ->
                            status =
                                if (id ==
                                    "watch-a"
                                ) {
                                    linked
                                } else {
                                    WatchStatus.NotInstalled("Galaxy Watch 7", "watch-b", availableWatches = watches)
                                }
                        },
                    )
                }
            }
            onNodeWithText("Change watch").performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Galaxy Watch 7").performClick()
            useThisWatch()
            onNodeWithText("Get LogDate").assertExists()

            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            onNodeWithText("Find your watch").assertExists()
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            assertEquals(0, backs)
            assertEquals(linked, status)
            onNodeWithText("Change watch").assertExists()
            onNodeWithText("You're set").assertDoesNotExist()
        }

    @Test
    fun `choosing the same watch under Change watch keeps it even while it needs attention`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var associations = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status =
                            WatchStatus.NeedsAttention(
                                watchName = "Pixel Watch 4",
                                nearby = true,
                                issue = WatchIssue.AppNotResponding,
                                nodeId = "watch-a",
                            ),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = { associations++ },
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                    )
                }
            }
            onNodeWithText("Change watch").performScrollTo().performClick()
            waitForIdle()
            onNodeWithText("Find your watch").assertExists()
            useThisWatch()
            onNodeWithText("Find your watch").assertDoesNotExist()
            onNodeWithText("Can't connect").assertDoesNotExist()
            onNodeWithText("Change watch").assertExists()
            assertEquals(0, associations)
        }

    @Test
    fun `known installed unresponsive watch stays inside focused setup without install or duplicate diagnostics`() {
        for ((width, height) in listOf(411 to 891, 1000 to 800, 1280 to 800)) {
            runDesktopComposeUiTest(width = width, height = height) {
                var diagnostics = 0
                setContent {
                    LogDateTheme(dynamicColor = false) {
                        WatchCompanionPage(
                            status = WatchStatus.Unknown("Pixel Watch", "watch-a", knownInstalled = true),
                            requestFailure = WatchRequestFailure.WATCH_DID_NOT_RESPOND,
                            onBack = {},
                            onAssociate = {},
                            onInstall = {},
                            onReminders = {},
                            onTiles = {},
                            onMicrophone = {},
                            onNotifications = {},
                            onDiagnostics = { diagnostics++ },
                            onRemove = {},
                            onOpenOnWatch = {},
                        )
                    }
                }
                useThisWatch()
                onNodeWithTag("watch_setup_art").assertExists()
                onNodeWithText("Don’t have it on your watch?").assertDoesNotExist()
                onNodeWithText("Install on watch").assertDoesNotExist()
                onNodeWithText("Check connection").assertDoesNotExist()
                onNodeWithText("Microphone").assertDoesNotExist()
                onNodeWithText("Remove watch").assertDoesNotExist()
                onNodeWithText("No response").assertExists()
                onNodeWithText("Open on watch").assertExists()
                saveScreenshot(onRoot().captureToImage(), "watch-setup-open-installed-$width-$height.png")
                onNodeWithText("Troubleshoot connection").performClick()
                assertEquals(1, diagnostics)
            }
        }
    }

    @Test
    fun `setup progression captures pairing, confirmation, linking, and celebratory completion before companion settings`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var status by mutableStateOf<WatchStatus>(
                WatchStatus.SettingUp(WatchSetupStep.PairWithPhone("Pixel Watch")),
            )
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = status,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                    )
                }
            }
            onNodeWithTag("watch_setup_art").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-pair.png")

            status = WatchStatus.SettingUp(WatchSetupStep.ConfirmOnPhone("Pixel Watch"))
            waitForIdle()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-confirm-phone.png")

            status = WatchStatus.SettingUp(WatchSetupStep.Linking("Pixel Watch"))
            waitForIdle()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-linking.png")

            status = WatchStatus.Ready("Pixel Watch", nearby = true, link = WatchLinkLine.ON_ITS_OWN)
            waitForIdle()
            onNodeWithText("You're set").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-complete.png")

            onNodeWithText("Done").performClick()
            waitForIdle()
            onNodeWithText("Check connection").assertExists()
        }

    @Test
    fun `back navigation walks backward cleanly through watch chooser, install sent, and request failure before leaving setup`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var backs = 0
            var failure by mutableStateOf<WatchRequestFailure?>(null)
            var installSent by mutableStateOf(false)
            val watches =
                listOf(
                    DiscoveredWatch("watch-a", "Pixel Watch 5", isNearby = true, appInstalled = false),
                    DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = false),
                )
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = WatchStatus.NotInstalled("Pixel Watch 5", "watch-a", availableWatches = watches),
                        requestFailure = failure,
                        onBack = { backs++ },
                        onAssociate = {},
                        onInstall = { installSent = true },
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        installRequestSent = installSent,
                        onClearRequestFailure = { failure = null },
                        onClearInstallRequestSent = { installSent = false },
                    )
                }
            }

            onNodeWithText("Find your watch").assertExists()
            onNodeWithText("Use this watch").performClick()
            waitForIdle()
            onNodeWithText("Get LogDate").assertExists()

            onNodeWithText("Install on watch").performClick()
            waitForIdle()
            onNodeWithText("Finish on your watch").assertExists()

            // Back on INSTALL_SENT returns to NOT_INSTALLED instead of closing the watch flow.
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            onNodeWithText("Get LogDate").assertExists()
            assertEquals(0, backs)

            // Back from an inline request failure clears the failure and returns to NOT_INSTALLED.
            failure = WatchRequestFailure.WATCH_DID_NOT_RESPOND
            waitForIdle()
            onNodeWithText("No response").assertExists()
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            onNodeWithText("Get LogDate").assertExists()
            assertEquals(0, backs)

            // Back from the selected watch step returns to Find your watch.
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            onNodeWithText("Find your watch").assertExists()
            assertEquals(0, backs)

            // Back from the root chooser invokes the parent back navigation.
            onNodeWithContentDescription("Back").performClick()
            assertEquals(1, backs)
        }

    @Test
    fun `version mismatch screens surface dedicated update actions for watch and phone`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var updateWatchClicks = 0
            var updatePhoneClicks = 0
            var status by mutableStateOf<WatchStatus>(
                WatchStatus.NeedsAttention(
                    watchName = "Pixel Watch 5",
                    nearby = true,
                    issue = WatchIssue.WatchUpdateRequired(watchVersion = "0.1.0", phoneVersion = "0.2.0"),
                ),
            )
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = status,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onUpdateOnWatch = { updateWatchClicks++ },
                        onUpdateOnPhone = { updatePhoneClicks++ },
                    )
                }
            }

            onNodeWithText("Update your watch").assertExists()
            onNodeWithText("0.1.0", substring = true).assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-update-watch.png")
            onNodeWithText("Update on watch").performClick()
            assertEquals(1, updateWatchClicks)
            waitForIdle()
            onNodeWithText("Finish on your watch").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-update-sent.png")

            status =
                WatchStatus.NeedsAttention(
                    watchName = "Pixel Watch 5",
                    nearby = true,
                    issue = WatchIssue.PhoneUpdateRequired(watchVersion = "0.3.0", phoneVersion = "0.1.0"),
                )
            waitForIdle()
            onNodeWithText("Update this phone").assertExists()
            saveScreenshot(onRoot().captureToImage(), "watch-setup-update-phone.png")
            onNodeWithText("Update on phone").performClick()
            assertEquals(1, updatePhoneClicks)
        }

    @Test
    fun `ready card exposes sync action for pending moments and header refresh runs`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var syncClicks = 0
            var refreshClicks = 0
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status =
                            WatchStatus.Ready(
                                watchName = "Pixel Watch 5",
                                nearby = true,
                                sync = WatchSyncLine(waiting = 3),
                            ),
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = {},
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        onRequestSync = { syncClicks++ },
                        onRefresh = { refreshClicks++ },
                    )
                }
            }

            onNodeWithText("Sync Now").performClick()
            onNodeWithContentDescription("Check again").performClick()
            assertEquals(1, syncClicks)
            assertEquals(1, refreshClicks)
        }

    @Test
    fun `needs attention setup-again offers action buttons and busy setup avoids premature sent step`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var associateClicks = 0
            var sending by mutableStateOf(false)
            var status by mutableStateOf<WatchStatus>(
                WatchStatus.NeedsAttention(watchName = "Pixel Watch 5", nearby = true, issue = WatchIssue.SetUpAgain),
            )
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = status,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = { associateClicks++ },
                        onInstall = { sending = true },
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        sendingRequest = sending,
                    )
                }
            }

            onNodeWithText("Set up again").performClick()
            assertEquals(1, associateClicks)

            status = WatchStatus.NotInstalled("Pixel Watch 5")
            waitForIdle()
            onNodeWithText("Install on watch").performClick()
            waitForIdle()
            onNodeWithText("Get LogDate").assertExists()

            sending = false
            waitForIdle()
            onNodeWithText("Finish on your watch").assertExists()
        }

    @Test
    fun `main and other actions keep the same place on every setup step`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val watches =
                listOf(
                    DiscoveredWatch("watch-a", "Pixel Watch 4", isNearby = true, appInstalled = false),
                    DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = false),
                )
            var status by mutableStateOf<WatchStatus>(
                WatchStatus.NotInstalled("Pixel Watch 4", "watch-a", availableWatches = watches),
            )
            var installSent by mutableStateOf(false)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = status,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = { installSent = true },
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        installRequestSent = installSent,
                        onClearInstallRequestSent = { installSent = false },
                    )
                }
            }
            val slots = mutableListOf<Pair<String, Pair<Float, Float>>>()

            fun record(
                step: String,
                primary: String?,
                secondary: String?,
            ) {
                waitForIdle()
                val primarySlot = onNodeWithTag(WATCH_SETUP_PRIMARY_SLOT_TAG).fetchSemanticsNode().boundsInRoot
                val secondarySlot = onNodeWithTag(WATCH_SETUP_SECONDARY_SLOT_TAG).fetchSemanticsNode().boundsInRoot
                primary?.let { label ->
                    val button = onNodeWithText(label).fetchSemanticsNode().boundsInRoot
                    assertTrue(primarySlot.contains(button.center), "$step: \"$label\" belongs in the main action slot")
                }
                secondary?.let { label ->
                    val button = onNodeWithText(label).fetchSemanticsNode().boundsInRoot
                    assertTrue(
                        secondarySlot.contains(button.center),
                        "$step: \"$label\" belongs in the other action slot",
                    )
                }
                slots += step to (primarySlot.top to secondarySlot.top)
            }

            record("find", primary = "Use this watch", secondary = "Pair a new watch")
            onNodeWithText("Use this watch").performClick()
            record("install", primary = "Install on watch", secondary = null)
            onNodeWithText("Install on watch").performClick()
            record("install sent", primary = null, secondary = "Send install prompt again")
            status =
                WatchStatus.SettingUp(WatchSetupStep.Linking("Pixel Watch 4"), "watch-a", availableWatches = watches)
            record("connecting", primary = null, secondary = null)
            mainClock.advanceTimeBy(WATCH_LINK_DEADLINE_MS + 1_000)
            record("can't connect", primary = "Try again", secondary = "Troubleshoot connection")

            val (firstStep, firstSlots) = slots.first()
            slots.drop(1).forEach { (step, stepSlots) ->
                assertEquals(firstSlots.first, stepSlots.first, 0.5f, "main action moved between $firstStep and $step")
                assertEquals(
                    firstSlots.second,
                    stepSlots.second,
                    0.5f,
                    "other action moved between $firstStep and $step",
                )
            }
        }

    @Test
    fun `progress bar visibly advances on every step and retreats cleanly on back`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val watches =
                listOf(
                    DiscoveredWatch("watch-a", "Pixel Watch 5", isNearby = true, appInstalled = false),
                    DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = false),
                )
            var status by mutableStateOf<WatchStatus>(
                WatchStatus.NotInstalled("Pixel Watch 5", "watch-a", availableWatches = watches),
            )
            var installSent by mutableStateOf(false)
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = status,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = { installSent = true },
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        installRequestSent = installSent,
                        onClearInstallRequestSent = { installSent = false },
                    )
                }
            }

            assertEquals(0.20f, progressFraction(), 0.01f)
            onNodeWithText("Use this watch").performClick()
            waitForIdle()
            assertEquals(0.40f, progressFraction(), 0.01f)

            onNodeWithText("Install on watch").performClick()
            waitForIdle()
            assertEquals(0.60f, progressFraction(), 0.01f)

            // Back retreats cleanly through each recorded progress step.
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            assertEquals(0.40f, progressFraction(), 0.01f)
            onNodeWithContentDescription("Back").performClick()
            waitForIdle()
            assertEquals(0.20f, progressFraction(), 0.01f)

            // Advancing all the way keeps Linking below 100% until Ready reaches 100%.
            onNodeWithText("Use this watch").performClick()
            waitForIdle()
            onNodeWithText("Install on watch").performClick()
            waitForIdle()
            status =
                WatchStatus.SettingUp(WatchSetupStep.Linking("Pixel Watch 5"), "watch-a", availableWatches = watches)
            waitForIdle()
            assertEquals(0.80f, progressFraction(), 0.01f)

            status = WatchStatus.Ready("Pixel Watch 5", nearby = true, nodeId = "watch-a")
            waitForIdle()
            assertEquals(1.00f, progressFraction(), 0.01f)
        }

    @Test
    fun `resending on install sent stays on step and reordered watches preserve confirmation`() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val watchA = DiscoveredWatch("watch-a", "Pixel Watch 5", isNearby = true, appInstalled = false)
            val watchB = DiscoveredWatch("watch-b", "Galaxy Watch 7", isNearby = true, appInstalled = false)
            var sending by mutableStateOf(false)
            var status by mutableStateOf<WatchStatus>(
                WatchStatus.NotInstalled("Pixel Watch 5", "watch-a", availableWatches = listOf(watchA, watchB)),
            )
            setContent {
                LogDateTheme(dynamicColor = false) {
                    WatchCompanionPage(
                        status = status,
                        requestFailure = null,
                        onBack = {},
                        onAssociate = {},
                        onInstall = { sending = true },
                        onReminders = {},
                        onTiles = {},
                        onMicrophone = {},
                        onNotifications = {},
                        onDiagnostics = {},
                        onRemove = {},
                        sendingRequest = sending,
                    )
                }
            }

            onNodeWithText("Use this watch").performClick()
            waitForIdle()
            onNodeWithText("Get LogDate").assertExists()

            // Reordering availableWatches must not reset the user back to the chooser.
            status = WatchStatus.NotInstalled("Pixel Watch 5", "watch-a", availableWatches = listOf(watchB, watchA))
            waitForIdle()
            onNodeWithText("Get LogDate").assertExists()

            onNodeWithText("Install on watch").performClick()
            waitForIdle()
            sending = false
            waitForIdle()
            onNodeWithText("Finish on your watch").assertExists()

            // Tapping Send install prompt again keeps the UI on INSTALL_SENT while busy.
            onNodeWithText("Send install prompt again").performClick()
            waitForIdle()
            onNodeWithText("Finish on your watch").assertExists()
            onNodeWithText("Send install prompt again").assertIsNotEnabled()
        }

    private fun androidx.compose.ui.test.ComposeUiTest.useThisWatch() {
        onNodeWithText("Use this watch").performScrollTo().performClick()
        waitForIdle()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.progressFraction(): Float {
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        return onNodeWithTag("watch_setup_progress")
            .fetchSemanticsNode()
            .config[SemanticsProperties.ProgressBarRangeInfo]
            .current
    }

    private fun saveScreenshot(
        image: ImageBitmap,
        filename: String = "watch-companion-page.png",
    ) {
        val directory = System.getenv("LOGDATE_SETTINGS_SCREENSHOT_DIR") ?: return
        val pixels = image.toPixelMap()
        val output = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until image.height) {
            for (x in 0 until image.width) output.setRGB(x, y, pixels[x, y].toArgb())
        }
        val file = File(directory, filename)
        file.parentFile.mkdirs()
        ImageIO.write(output, "png", file)
    }
}
