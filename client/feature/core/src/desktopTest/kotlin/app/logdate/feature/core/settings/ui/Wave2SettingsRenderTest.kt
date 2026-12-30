@file:OptIn(ExperimentalTestApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import app.logdate.client.repository.account.LinkedSignInProvider
import app.logdate.client.repository.assistants.AssistantCapability.READ_MEMORIES
import app.logdate.client.repository.assistants.AssistantCapability.READ_PLACES
import app.logdate.client.repository.assistants.AssistantCapability.START_CAPTURE
import app.logdate.client.sync.SyncStatus
import app.logdate.client.sync.space.migration.JournalMoveState
import app.logdate.feature.core.assistants.AssistantAccessSelection
import app.logdate.feature.core.assistants.AssistantActivity
import app.logdate.feature.core.assistants.AssistantJournalOption
import app.logdate.feature.core.assistants.ConnectedAssistantContent
import app.logdate.feature.core.assistants.ConnectedAssistantSummary
import app.logdate.feature.core.settings.account.AccountContent
import app.logdate.feature.core.settings.account.AccountDestinations
import app.logdate.feature.core.settings.account.AccountHeader
import app.logdate.feature.core.settings.account.AccountUiState
import app.logdate.feature.core.settings.account.ConnectedServerInfo
import app.logdate.feature.core.settings.account.EmailRow
import app.logdate.feature.core.settings.account.ServerHealth
import app.logdate.feature.core.settings.account.ServerRow
import app.logdate.feature.core.settings.account.SignInSummary
import app.logdate.feature.core.settings.account.hosting.HostingContent
import app.logdate.feature.core.settings.account.hosting.HostingUiState
import app.logdate.feature.core.settings.account.move.MigrationPlan
import app.logdate.feature.core.settings.account.move.MoveEndpoint
import app.logdate.feature.core.settings.account.move.MoveServerContent
import app.logdate.feature.core.settings.account.move.MoveServerUiState
import app.logdate.feature.core.settings.account.move.MoveSurvey
import app.logdate.feature.core.settings.account.move.ServerMoveStrategy
import app.logdate.shared.model.DeploymentKind
import app.logdate.shared.model.ServerDescriptor
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.theme.Spacing
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Renders Wave 2 standardized Core Settings screens headlessly for visual verification. */
class Wave2SettingsRenderTest {
    private val outputDir =
        System.getenv("LOGDATE_WAVE2_SCREENSHOT_DIR")?.let(::File)
            ?: File("build/reports/wave2-screenshots")

    private val signedInAccount =
        AccountUiState.SignedIn(
            header = AccountHeader(displayName = "Alice Chen", username = "alice"),
            signIn = SignInSummary.Known(passkeyCount = 2, linkedProviders = listOf(LinkedSignInProvider.Kind.GOOGLE)),
            hasRecoveryPhrase = true,
            email = EmailRow(address = "alice@example.com", isVerified = true, canVerify = false),
            server = ServerRow(name = "LogDate Cloud", host = "cloud.logdate.app", isLogDateCloud = true),
            isSigningOut = false,
        )

    @Test
    fun `renders account phone and wide two column`() {
        val phone =
            capture(411, 891, assert = { onNodeWithContentDescription("Back").assertExists() }) {
                AccountContent(
                    state = signedInAccount,
                    destinations = AccountDestinations({}, {}, {}, {}, {}, {}, {}, {}),
                    onOpenEmailVerification = {},
                    onSignOut = {},
                    showPlan = true,
                )
            }
        writePng(phone, "wave2-account-phone")

        val book =
            capture(1000, 760, assert = { onNodeWithContentDescription("Back").assertExists() }) {
                AccountContent(
                    state = signedInAccount,
                    destinations = AccountDestinations({}, {}, {}, {}, {}, {}, {}, {}),
                    onOpenEmailVerification = {},
                    onSignOut = {},
                    showPlan = true,
                )
            }
        writePng(book, "wave2-account-book")
    }

    @Test
    fun `renders hosting summary card on phone`() {
        val image =
            capture(411, 891, assert = { onNodeWithText("cloud.logdate.app").assertExists() }) {
                HostingContent(
                    state =
                        HostingUiState(
                            server =
                                ConnectedServerInfo(
                                    origin = "https://cloud.logdate.app",
                                    displayName = "LogDate Cloud",
                                    isLogDateCloud = true,
                                    publishesIdentityChanges = false,
                                ),
                            health = ServerHealth.Reachable("1.4.0"),
                            canMoveAccount = true,
                        ),
                    onBack = {},
                    onCheckAgain = {},
                )
            }
        writePng(image, "wave2-hosting-phone")
    }

    @Test
    fun `renders move server review summary cards`() {
        val destination =
            CheckedServer(
                origin = "https://journal.example.com",
                descriptor =
                    ServerDescriptor(
                        serverOrigin = "https://journal.example.com",
                        apiBaseUrl = "https://journal.example.com/api/v1",
                        deploymentKind = DeploymentKind.SELF_HOSTED,
                        displayName = "Home Journal",
                    ),
                version = "1.4.0",
            )
        val image =
            capture(411, 891, assert = { onNodeWithText("What moves").assertExists() }) {
                MoveServerContent(
                    state =
                        MoveServerUiState.Review(
                            source =
                                MoveEndpoint(
                                    origin = "https://cloud.logdate.app",
                                    descriptor =
                                        ServerDescriptor(
                                            serverOrigin = "https://cloud.logdate.app",
                                            apiBaseUrl = "https://cloud.logdate.app/api/v1",
                                            deploymentKind = DeploymentKind.FIRST_PARTY,
                                            displayName = "LogDate Cloud",
                                        ),
                                ),
                            destination = destination,
                            survey = MoveSurvey(entries = 142, journals = 4, media = 38, drafts = 2, remoteOnlyMedia = 0),
                            migrationPlan = MigrationPlan(ServerMoveStrategy.PRESERVE_DID),
                        ),
                    onClose = {},
                    onAddressChange = {},
                    onCheckServer = {},
                    onBack = {},
                    onContinueToAccount = {},
                    onCreateAccount = {},
                    onSignInInstead = {},
                    onDeleteSource = {},
                    onSignInToSourceAndDelete = {},
                    onKeepSource = {},
                )
            }
        writePng(image, "wave2-move-review")
    }

    @Test
    fun `renders assistant detail with shared primitives`() {
        val travel = Uuid.parse("00000000-0000-0000-0000-000000000001")
        val daily = Uuid.parse("00000000-0000-0000-0000-000000000002")
        val journals = listOf(AssistantJournalOption(travel, "Travel"), AssistantJournalOption(daily, "Daily"))
        val image =
            capture(411, 960, assert = { onNodeWithText("Claude").assertExists() }) {
                ConnectedAssistantContent(
                    assistant = ConnectedAssistantSummary("claude-1", "Claude", setOf(READ_MEMORIES, READ_PLACES), "October 30", "today"),
                    offered = setOf(READ_MEMORIES, READ_PLACES, START_CAPTURE),
                    journals = journals,
                    access = AssistantAccessSelection(setOf(READ_MEMORIES, READ_PLACES), setOf(travel), includeUnfiled = false),
                    activity =
                        listOf(
                            AssistantActivity(READ_MEMORIES, "Searched \"canal walk\"", "2 hours ago"),
                            AssistantActivity(READ_PLACES, "Looked at October places", "Yesterday"),
                        ),
                    disconnecting = false,
                    onAccessChange = {},
                    onDisconnect = {},
                    onBack = {},
                )
            }
        writePng(image, "wave2-assistants-detail")
    }

    @Test
    fun `renders backup phone hero card and journal storage summary`() {
        val idle = SyncStatus(true, null, 0, false, false)
        val image =
            capture(411, 891, assert = { onNodeWithText("LogDate Cloud").assertExists() }) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(SettingsDefaults.ContentHorizontalPadding),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xl),
                    ) {
                        BackupStatusItem(
                            syncStatus = idle,
                            cloudArchiveStatus = CloudArchiveStatus(CloudArchivePhase.COMPLETE, 1793036520000L),
                        )
                        JournalStorageSection(
                            state = JournalMoveState.Moved(Instant.parse("2026-11-20T12:00:00Z")),
                            onTryAgain = {},
                            onSwitchBack = {},
                            onEnterRecoveryPhrase = {},
                        )
                    }
                }
            }
        writePng(image, "wave2-backup-phone")
    }

    private fun capture(
        width: Int,
        height: Int,
        assert: androidx.compose.ui.test.DesktopComposeUiTest.() -> Unit = {},
        content: @Composable () -> Unit,
    ): BufferedImage {
        lateinit var result: BufferedImage
        runDesktopComposeUiTest(width = width, height = height) {
            setContent {
                LogDateTheme(dynamicColor = false, darkTheme = false) { content() }
            }
            mainClock.advanceTimeBy(1_000)
            waitForIdle()
            assert()
            result = onRoot().captureToImage().toBufferedImage()
        }
        return result
    }

    private fun ImageBitmap.toBufferedImage(): BufferedImage {
        val pixels = toPixelMap()
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, pixels[x, y].toArgb())
        return image
    }

    private fun writePng(
        image: BufferedImage,
        name: String,
    ) {
        outputDir.mkdirs()
        ImageIO.write(image, "png", File(outputDir, "$name.png"))
    }
}
