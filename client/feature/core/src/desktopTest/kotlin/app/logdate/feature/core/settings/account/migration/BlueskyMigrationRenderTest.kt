package app.logdate.feature.core.settings.account.migration

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.BlueskyMigrationCompletion
import app.logdate.client.repository.account.BlueskyMigrationInspection
import app.logdate.client.repository.account.BlueskyMigrationMode
import app.logdate.client.repository.account.BlueskyMigrationPhase
import app.logdate.client.repository.account.BlueskyMigrationServiceEndpoint
import app.logdate.client.repository.account.BlueskyMigrationStageResult
import app.logdate.client.repository.account.PlannedDidCredentials
import app.logdate.feature.core.settings.account.ConnectedServerInfo
import app.logdate.feature.core.settings.account.ServerHealth
import app.logdate.feature.core.settings.account.hosting.HostingContent
import app.logdate.feature.core.settings.account.hosting.HostingUiState
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.foldable.provideFoldableLayoutInfo
import app.logdate.ui.theme.LogDateTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/** Renders Hosting entry placement and all 4 Atmosphere migration steps headlessly for visual review. */
@OptIn(ExperimentalTestApi::class)
class BlueskyMigrationRenderTest {
    private val inspectionWithinQuota =
        BlueskyMigrationInspection(
            migrationId = "mig-1",
            did = "did:plc:z72i7hdynmk6r22z27h6tvur",
            handle = "alice.bsky.social",
            sourcePdsUrl = "https://bsky.social",
            recommendedMode = BlueskyMigrationMode.IDENTITY_ONLY,
            maxRepoBytes = 52_428_800L,
            estimatedRepoBytes = 13_107_200L,
            blobCount = 14,
            repoActive = true,
            repoRev = "3kzx2",
            currentRotationKeys = listOf("did:key:zQ3shOldRotationKey"),
            currentPdsEndpoint = "https://bsky.social",
            phase = BlueskyMigrationPhase.INSPECTED,
        )

    private val inspectionOverQuota =
        inspectionWithinQuota.copy(
            maxRepoBytes = 52_428_800L,
            estimatedRepoBytes = 94_371_840L,
            blobCount = 182,
        )

    private val stagedResult =
        BlueskyMigrationStageResult(
            migrationId = "mig-1",
            did = "did:plc:z72i7hdynmk6r22z27h6tvur",
            handle = "alice.bsky.social",
            mode = BlueskyMigrationMode.IDENTITY_ONLY,
            phase = BlueskyMigrationPhase.AWAITING_CONFIRMATION,
            reservedSigningKey = "did:key:zQ3shReservedSigningKey123456",
            importedRecords = 0,
            importedBlobs = 0,
            plcTokenRequested = true,
            plannedCredentials =
                PlannedDidCredentials(
                    rotationKeys = listOf("did:key:zQ3shLogDateRecoveryKey987654", "did:key:zQ3shServerKey"),
                    alsoKnownAs = listOf("at://alice.bsky.social"),
                    verificationMethods = mapOf("atproto" to "did:key:zQ3shReservedSigningKey123456"),
                    services =
                        mapOf(
                            "atproto_pds" to
                                BlueskyMigrationServiceEndpoint(
                                    type = "AtprotoPersonalDataServer",
                                    endpoint = "https://cloud.logdate.app",
                                ),
                        ),
                ),
            passkey = PasskeyAuthenticationOptions("chal-1", "cloud.logdate.app"),
        )

    private val fullRepoPendingCompletion =
        BlueskyMigrationCompletion(
            migrationId = "mig-1",
            did = "did:plc:z72i7hdynmk6r22z27h6tvur",
            handle = "alice.bsky.social",
            mode = BlueskyMigrationMode.FULL_REPO,
            phase = BlueskyMigrationPhase.COMPLETE,
            logdatePdsActivated = true,
            sourceDeactivated = false,
            sourceDeactivationNote = "The previous server did not confirm deactivation before timeout.",
            rotationKeys = listOf("did:key:zQ3shLogDateRecoveryKey987654", "did:key:zQ3shServerKey"),
            importedRecords = 148,
            importedBlobs = 14,
            importedCollectionCounts =
                mapOf(
                    "app.bsky.feed.post" to 82,
                    "social.grain.gallery" to 12,
                    "app.bsky.graph.follow" to 54,
                ),
        )

    private val identityOnlyComplete =
        BlueskyMigrationCompletion(
            migrationId = "mig-2",
            did = "did:plc:z72i7hdynmk6r22z27h6tvur",
            handle = "alice.bsky.social",
            mode = BlueskyMigrationMode.IDENTITY_ONLY,
            phase = BlueskyMigrationPhase.COMPLETE,
            logdatePdsActivated = true,
            sourceDeactivated = true,
            sourceDeactivationNote = null,
            rotationKeys = listOf("did:key:zQ3shLogDateRecoveryKey987654", "did:key:zQ3shServerKey"),
            importedRecords = 0,
            importedBlobs = 0,
        )

    private val bookFoldable =
        FoldableLayoutInfo(
            isFoldable = true,
            posture = FoldablePosture.Book,
            hinge =
                FoldableHingeInfo(
                    bounds =
                        FoldableHingeBounds(
                            left = 488.dp,
                            top = 0.dp,
                            right = 512.dp,
                            bottom = 800.dp,
                            width = 24.dp,
                            height = 800.dp,
                        ),
                    orientation = FoldableHingeOrientation.Vertical,
                    state = FoldableHingeState.HalfOpened,
                    occlusionType = FoldableOcclusionType.Full,
                    isSeparating = true,
                ),
        )

    @Test
    fun `hosting screen renders across adaptive form factors`() {
        render("wave4-migration-hosting-phone", 411, 891, expectText = "Bring an account here") { hostingScreen() }
        render("wave4-migration-hosting-dark", 411, 891, dark = true, expectText = "Bring an account here") { hostingScreen() }
        render("wave4-migration-hosting-landscape", 891, 411, expectText = "Bring an account here") { hostingScreen() }
        render(
            name = "wave4-migration-hosting-book-foldable",
            width = 1000,
            height = 800,
            foldable = bookFoldable,
            expectText = "Bring an account here",
        ) {
            hostingScreen()
        }
        render("wave4-migration-hosting-tablet-two-pane", 1024, 768, expectText = "Bring an account here") { hostingScreen() }
        render("wave4-migration-hosting-desktop-wide", 1280, 800, expectText = "Bring an account here") { hostingScreen() }
    }

    @Composable
    private fun hostingScreen() {
        HostingContent(
            state =
                HostingUiState(
                    server =
                        ConnectedServerInfo(
                            origin = "https://cloud.logdate.app",
                            displayName = "LogDate Cloud",
                            isLogDateCloud = true,
                            publishesIdentityChanges = true,
                        ),
                    health = ServerHealth.Reachable("1.4.0"),
                    canMoveAccount = true,
                    canMoveAtmosphereAccount = true,
                ),
            onBack = {},
            onCheckAgain = {},
            onMoveAccount = {},
            onMoveAtmosphereAccount = {},
        )
    }

    @Test
    fun `renders all four migration steps`() {
        render("wave4-migration-step1-signin-phone", 411, 891, expectText = "Sign in to move") {
            BlueskyMigrationContent(
                state = BlueskyMigrationUiState.SignIn(handle = "alice.bsky.social", showAdvanced = false),
                actions = BlueskyMigrationActions(),
            )
        }
        render("wave4-migration-step2-over-quota-phone", 411, 891, expectText = "182 media items") {
            BlueskyMigrationContent(
                state =
                    BlueskyMigrationUiState.ReviewMode(
                        inspection = inspectionOverQuota,
                        selectedMode = BlueskyMigrationMode.IDENTITY_ONLY,
                    ),
                actions = BlueskyMigrationActions(),
            )
        }
        render("wave4-migration-step2-within-quota-phone", 411, 891, expectText = "12.5 MB of 50 MB limit") {
            BlueskyMigrationContent(
                state =
                    BlueskyMigrationUiState.ReviewMode(
                        inspection = inspectionWithinQuota,
                        selectedMode = BlueskyMigrationMode.FULL_REPO,
                    ),
                actions = BlueskyMigrationActions(),
            )
        }
        render("wave4-migration-step3-confirm-phone", 411, 891, expectText = "Confirm the switch") {
            BlueskyMigrationContent(
                state =
                    BlueskyMigrationUiState.ConfirmDirectory(
                        staged = stagedResult,
                        sourcePdsUrl = "https://bsky.social",
                        plcToken = "K7M2-9P4Q",
                    ),
                actions = BlueskyMigrationActions(),
            )
        }
        render("wave4-migration-progress-phone", 411, 891, expectText = "Moving your identity") {
            BlueskyMigrationContent(
                state =
                    BlueskyMigrationUiState.Progress(
                        handle = "alice.bsky.social",
                        did = "did:plc:z72i7hdynmk6r22z27h6tvur",
                        currentStep = BlueskyMigrationProgressStep.UPDATING_DIRECTORY,
                    ),
                actions = BlueskyMigrationActions(),
            )
        }
        render("wave4-migration-step4-complete-phone", 411, 891, expectText = "Almost done") {
            BlueskyMigrationContent(
                state = BlueskyMigrationUiState.Complete(fullRepoPendingCompletion, sourcePdsUrl = "https://bsky.social"),
                actions = BlueskyMigrationActions(),
            )
        }
        render("wave4-migration-step4-identity-only-phone", 411, 891, expectText = "Your identity has moved") {
            BlueskyMigrationContent(
                state = BlueskyMigrationUiState.Complete(identityOnlyComplete, sourcePdsUrl = "https://bsky.social"),
                actions = BlueskyMigrationActions(),
            )
        }
    }

    @Test
    fun `renders adaptive landscape, foldable, tablet, desktop, dark, and rtl variants`() {
        val reviewState =
            BlueskyMigrationUiState.ReviewMode(
                inspection = inspectionWithinQuota,
                selectedMode = BlueskyMigrationMode.IDENTITY_ONLY,
            )
        val confirmState =
            BlueskyMigrationUiState.ConfirmDirectory(
                staged = stagedResult,
                sourcePdsUrl = "https://bsky.social",
                plcToken = "K7M2-9P4Q",
            )
        val completeState = BlueskyMigrationUiState.Complete(fullRepoPendingCompletion, sourcePdsUrl = "https://bsky.social")
        render("wave4-migration-step2-landscape", 891, 411, expectText = "Choose what moves") {
            BlueskyMigrationContent(state = reviewState, actions = BlueskyMigrationActions())
        }
        render("wave4-migration-step3-book-foldable", 1000, 800, foldable = bookFoldable, expectText = "Confirm the switch") {
            BlueskyMigrationContent(state = confirmState, actions = BlueskyMigrationActions())
        }
        render("wave4-migration-step2-dark-tablet", 840, 1100, dark = true, expectText = "Choose what moves") {
            BlueskyMigrationContent(state = reviewState, actions = BlueskyMigrationActions())
        }
        render("wave4-migration-step4-desktop-wide", 1280, 800, expectText = "Almost done") {
            BlueskyMigrationContent(state = completeState, actions = BlueskyMigrationActions())
        }
        render("wave4-migration-step4-dark-phone", 411, 891, dark = true, expectText = "Almost done") {
            BlueskyMigrationContent(state = completeState, actions = BlueskyMigrationActions())
        }
        render("wave4-migration-step3-rtl-large-text", 411, 891, rtl = true, fontScale = 2f, expectText = "Confirm the switch") {
            BlueskyMigrationContent(
                state = confirmState.copy(plcToken = ""),
                actions = BlueskyMigrationActions(),
            )
        }
        render("wave4-migration-step4-rtl-large-text", 411, 891, rtl = true, fontScale = 2f, expectText = "Almost done") {
            BlueskyMigrationContent(state = completeState, actions = BlueskyMigrationActions())
        }
    }

    private fun render(
        name: String,
        width: Int,
        height: Int,
        dark: Boolean = false,
        fontScale: Float = 1f,
        rtl: Boolean = false,
        foldable: FoldableLayoutInfo = FoldableLayoutInfo(),
        expectText: String? = null,
        content: @Composable () -> Unit,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                provideFoldableLayoutInfo(foldable) {
                    LogDateTheme(darkTheme = dark) { content() }
                }
            }
        }
        expectText?.let { onNodeWithText(it, substring = true).assertExists() }
        save(onRoot().captureToImage(), name)
    }

    private fun save(
        bitmap: ImageBitmap,
        name: String,
    ) {
        val pixels = bitmap.toPixelMap()
        val image = BufferedImage(bitmap.width, bitmap.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) image.setRGB(x, y, pixels[x, y].toArgb())
        val root = File("build/reports/bluesky-migration-renders").apply { mkdirs() }
        ImageIO.write(image, "png", File(root, "$name.png"))
    }
}
