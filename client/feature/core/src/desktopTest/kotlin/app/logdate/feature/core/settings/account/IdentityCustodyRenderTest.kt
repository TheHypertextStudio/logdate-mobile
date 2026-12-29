package app.logdate.feature.core.settings.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.logdate.client.repository.account.AccountHostedPlcOperation
import app.logdate.client.repository.account.LinkedSignInProvider
import app.logdate.feature.core.settings.account.move.MigrationPlan
import app.logdate.feature.core.settings.account.move.MoveEndpoint
import app.logdate.feature.core.settings.account.move.MoveServerContent
import app.logdate.feature.core.settings.account.move.MoveServerUiState
import app.logdate.feature.core.settings.account.move.MoveSurvey
import app.logdate.feature.core.settings.account.move.ServerMoveStrategy
import app.logdate.feature.core.settings.account.recovery.AccountRecoveryUiState
import app.logdate.feature.core.settings.account.recovery.IdentityChangeHistoryState
import app.logdate.feature.core.settings.account.recovery.IdentityCustodyActions
import app.logdate.feature.core.settings.account.recovery.IdentityCustodyCapabilities
import app.logdate.feature.core.settings.account.recovery.IdentityCustodyFeedback
import app.logdate.feature.core.settings.account.recovery.IdentityCustodyUiState
import app.logdate.feature.core.settings.account.recovery.RecoveryPhraseContent
import app.logdate.feature.core.settings.account.recovery.RecoveryPhraseUiState
import app.logdate.feature.core.settings.ui.CheckedServer
import app.logdate.shared.model.DeploymentKind
import app.logdate.shared.model.ServerDescriptor
import app.logdate.ui.theme.LogDateTheme
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test

/** Renders Account, Recovery Phrase, and Move Review identity custody states headlessly for visual review. */
@OptIn(ExperimentalTestApi::class)
class IdentityCustodyRenderTest {
    private val sectionTitle = "Account key & history"
    private val fullCapabilities =
        IdentityCustodyCapabilities(
            canExportKey = true,
            canRotateKey = true,
            canRecoverAccountKey = true,
            canViewChangeHistory = true,
        )
    private val recoveryOnlyCapabilities =
        IdentityCustodyCapabilities(
            canExportKey = true,
            canRotateKey = false,
            canRecoverAccountKey = true,
            canViewChangeHistory = true,
        )
    private val sampleHistory =
        listOf(
            AccountHostedPlcOperation(
                did = "did:plc:alice123",
                cid = "bafy1",
                prevCid = null,
                operationType = "create",
                operationJson = "{}",
                createdAt = "2026-09-01T12:00:00Z",
            ),
            AccountHostedPlcOperation(
                did = "did:plc:alice123",
                cid = "bafy2",
                prevCid = "bafy1",
                operationType = "plc_operation",
                operationJson = "{}",
                createdAt = "2026-10-12T08:30:00Z",
            ),
        )

    @Test
    fun `account screen hides custody controls by default and shows them when server advertises support`() {
        render("account-phone-default-hidden", 411, 891, expectText = null, forbidText = sectionTitle) {
            accountScreen(IdentityCustodyUiState.Unavailable)
        }
        render("account-phone-full-custody", 411, 891, expectText = sectionTitle, scrollTo = sectionTitle) {
            accountScreen(IdentityCustodyUiState.Available(capabilities = fullCapabilities))
        }
        render(
            name = "account-phone-recovery-only",
            width = 411,
            height = 891,
            expectText = "Restore with recovery phrase",
            forbidText = "Replace server key",
            scrollTo = sectionTitle,
        ) {
            accountScreen(IdentityCustodyUiState.Available(capabilities = recoveryOnlyCapabilities))
        }
    }

    @Test
    fun `account screen shows change history dark tablet large text and rtl`() {
        render("account-phone-history-loaded", 411, 891, expectText = "Account created", scrollTo = "Account created") {
            accountScreen(
                IdentityCustodyUiState.Available(
                    capabilities = fullCapabilities,
                    history = IdentityChangeHistoryState.Loaded(sampleHistory),
                ),
            )
        }
        render("account-tablet-dark-custody", 840, 1100, dark = true, expectText = sectionTitle) {
            accountScreen(
                IdentityCustodyUiState.Available(
                    capabilities = fullCapabilities,
                    history = IdentityChangeHistoryState.Loaded(sampleHistory),
                    feedback = IdentityCustodyFeedback.KeyRecovered,
                ),
            )
        }
        render("account-phone-large-text", 411, 891, fontScale = 2f, expectText = sectionTitle, scrollTo = sectionTitle) {
            accountScreen(IdentityCustodyUiState.Available(capabilities = fullCapabilities))
        }
        render("account-phone-rtl", 411, 891, rtl = true, expectText = sectionTitle, scrollTo = sectionTitle) {
            accountScreen(IdentityCustodyUiState.Available(capabilities = fullCapabilities))
        }
    }

    @Test
    fun `recovery phrase screen and move review show plain language custody states`() {
        render("recovery-phrase-custody", 411, 891, expectText = sectionTitle, scrollTo = sectionTitle) {
            RecoveryPhraseContent(
                state = RecoveryPhraseUiState.Available(),
                onBack = {},
                onReveal = {},
                onHide = {},
                onEnterPhrase = {},
                accountRecovery = AccountRecoveryUiState.Ready,
                identityCustody = IdentityCustodyUiState.Available(capabilities = fullCapabilities),
                identityCustodyActions = IdentityCustodyActions(),
            )
        }
        render("move-review-preserved", 411, 891, expectText = "Your account identity moves with you.") {
            moveReview(ServerMoveStrategy.PRESERVE_DID)
        }
        render("move-review-fallback", 411, 891, expectText = "This move creates a separate account identity on the new server.") {
            moveReview(ServerMoveStrategy.FALLBACK_NEW_IDENTITY)
        }
    }

    @Composable
    private fun accountScreen(custody: IdentityCustodyUiState) {
        AccountContent(
            state =
                AccountUiState.SignedIn(
                    header = AccountHeader(displayName = "Alice Chen", username = "alice"),
                    signIn = SignInSummary.Known(passkeyCount = 2, linkedProviders = listOf(LinkedSignInProvider.Kind.GOOGLE)),
                    hasRecoveryPhrase = true,
                    email = EmailRow(address = "alice@example.com", isVerified = true, canVerify = false),
                    server = ServerRow(name = "LogDate Cloud", host = "cloud.logdate.app", isLogDateCloud = true),
                    isSigningOut = false,
                    identityCustody = custody,
                ),
            destinations = AccountDestinations({}, {}, {}, {}, {}, {}, {}, {}),
            onOpenEmailVerification = {},
            onSignOut = {},
        )
    }

    @Composable
    private fun moveReview(strategy: ServerMoveStrategy) {
        val source = MoveEndpoint("https://cloud.logdate.app", descriptor("https://cloud.logdate.app", "LogDate Cloud"))
        val destination = CheckedServer("https://journal.example.com", descriptor("https://journal.example.com", "Alice's Server"), "1.4.0")
        MoveServerContent(
            state =
                MoveServerUiState.Review(
                    source = source,
                    destination = destination,
                    survey = MoveSurvey(entries = 42, journals = 3, media = 18, drafts = 2, remoteOnlyMedia = 0),
                    migrationPlan =
                        MigrationPlan(
                            strategy = strategy,
                            didToPreserve = if (strategy == ServerMoveStrategy.PRESERVE_DID) "did:plc:alice123" else null,
                            fallbackReason = if (strategy == ServerMoveStrategy.FALLBACK_NEW_IDENTITY) "destination_unsupported" else null,
                        ),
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

    private fun descriptor(
        origin: String,
        name: String,
    ) = ServerDescriptor(
        serverOrigin = origin,
        apiBaseUrl = "$origin/api/v1",
        deploymentKind = DeploymentKind.SELF_HOSTED,
        displayName = name,
    )

    private fun render(
        name: String,
        width: Int,
        height: Int,
        dark: Boolean = false,
        fontScale: Float = 1f,
        rtl: Boolean = false,
        scrollTo: String? = null,
        expectText: String? = null,
        forbidText: String? = null,
        content: @Composable () -> Unit,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            ) {
                LogDateTheme(darkTheme = dark) { content() }
            }
        }
        scrollTo?.let { onNode(hasScrollToNodeAction()).performScrollToNode(hasText(it, substring = true)) }
        expectText?.let { onNodeWithText(it, substring = true).assertExists() }
        forbidText?.let { onNodeWithText(it, substring = true).assertDoesNotExist() }
        save(onRoot().captureToImage(), name)
    }

    private fun save(
        bitmap: ImageBitmap,
        name: String,
    ) {
        val pixels = bitmap.toPixelMap()
        val image = BufferedImage(bitmap.width, bitmap.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) image.setRGB(x, y, pixels[x, y].toArgb())
        val root = File("build/reports/identity-custody-renders").apply { mkdirs() }
        ImageIO.write(image, "png", File(root, "$name.png"))
    }
}
