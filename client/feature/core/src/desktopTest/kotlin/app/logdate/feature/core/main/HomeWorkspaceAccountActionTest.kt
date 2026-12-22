package app.logdate.feature.core.main

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.domain.media.AddMediaProgress
import app.logdate.feature.core.sync.AccountSyncStatus
import app.logdate.feature.core.sync.SyncAction
import app.logdate.feature.core.sync.SyncPresentation
import app.logdate.ui.streak.CampfirePhase
import app.logdate.ui.streak.CampfirePresentation
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.workspace.WorkspaceAppBar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class HomeWorkspaceAccountActionTest {
    @Test fun syncFactsAndStreakRemainAvailableWithoutAStatusScreen() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var action: SyncAction? = null
            var openedStreak = false
            setContent {
                LogDateTheme {
                    WorkspaceAppBar("Timeline", {}, actions = {
                        HomeWorkspaceAccountAction(
                            SyncPresentation.Pending(2),
                            CampfirePresentation(CampfirePhase.BURNING, runDays = 4),
                            {},
                            { openedStreak = true },
                            { action = it },
                        )
                    })
                }
            }
            onNodeWithTag("logdate_home_sync_status").assertDoesNotExist()
            onNodeWithText("Journaling streak").assertDoesNotExist()
            onNodeWithTag("workspace_account").performClick()
            onNodeWithText("Preparing to sync…").assertExists()
            onNodeWithText("Backup status").assertDoesNotExist()
            onNodeWithText("2 items waiting to back up").assertDoesNotExist()
            assertEquals(null, action)
            onNodeWithText("Journaling streak").performClick()
            assertTrue(openedStreak)
        }

    @Test fun ordersAreInTheAccountMenuOnlyWhilePrintingIsOn() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var openedOrders = false
            var openOrders: (() -> Unit)? by mutableStateOf(null)
            setContent {
                LogDateTheme {
                    HomeWorkspaceAccountAction(SyncPresentation.Hidden, null, {}, {}, {}, onOpenOrders = openOrders)
                }
            }
            onNodeWithTag("workspace_account").performClick()
            onNodeWithText("Orders").assertDoesNotExist()

            openOrders = { openedOrders = true }
            onNodeWithText("Orders").performClick()

            assertTrue(openedOrders)
            onNodeWithText("Orders").assertDoesNotExist()
        }

    @Test fun copyingIsShownOnEveryDestinationAboveSync() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            val sync = "Photos and recordings will sync when this device is on Wi-Fi."
            var copying by mutableStateOf<AddMediaProgress?>(AddMediaProgress(2, 12))
            setContent {
                LogDateTheme {
                    HomeWorkspaceAccountAction(
                        SyncPresentation.Hidden,
                        null,
                        {},
                        {},
                        {},
                        accountStatus = AccountSyncStatus.WAITING_FOR_WIFI,
                        copying = copying,
                    )
                }
            }
            onNodeWithTag("workspace_account").assert(hasStateDescription("Copying 2 of 12 to LogDate. $sync"))
            onNodeWithTag("workspace_account").performClick()
            onNodeWithText("Copying 2 of 12 to LogDate").assertExists()
            onNodeWithText(sync).assertExists()

            copying = null
            waitForIdle()
            onNodeWithText("Copying 2 of 12 to LogDate").assertDoesNotExist()
        }

    @Test fun wifiWaitOffersConsentInAccountMenu() =
        runDesktopComposeUiTest(width = 411, height = 891) {
            var action: SyncAction? = null
            setContent {
                LogDateTheme {
                    HomeWorkspaceAccountAction(
                        SyncPresentation.Pending(1),
                        null,
                        {},
                        {},
                        { action = it },
                        accountStatus = AccountSyncStatus.WAITING_FOR_WIFI,
                    )
                }
            }
            onNodeWithTag("workspace_account").performClick()
            onNodeWithText("Sync using mobile data").performClick()
            assertEquals(SyncAction.UseMobileData, action)
        }

    @Test fun missingKeyHasAConcreteRecoveryActionInTheAccountMenu() =
        runDesktopComposeUiTest(width = 720, height = 900) {
            var action: SyncAction? = null
            setContent {
                LogDateTheme {
                    HomeWorkspaceAccountAction(
                        SyncPresentation.NeedsRecovery,
                        null,
                        {},
                        {},
                        { action = it },
                        accountStatus = AccountSyncStatus.DEVICE_ACCESS_REQUIRED,
                    )
                }
            }
            onNodeWithTag("workspace_account").performClick()
            onNodeWithText("Some existing entries are not unlocked on this device yet.").assertDoesNotExist()
            onNodeWithText("This device needs your recovery phrase to keep syncing.").assertExists()
            onNodeWithText("Enter phrase").performClick()
            assertEquals(SyncAction.EnterRecoveryPhrase, action)
        }
}
