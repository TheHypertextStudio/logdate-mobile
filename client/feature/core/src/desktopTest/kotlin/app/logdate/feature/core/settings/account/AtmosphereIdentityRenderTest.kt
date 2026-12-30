package app.logdate.feature.core.settings.account

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.AppPasswordSummary
import app.logdate.client.repository.account.ConnectedApp
import app.logdate.client.repository.account.LinkedSignInProvider
import app.logdate.client.repository.account.PublicationHistory
import app.logdate.client.repository.account.PublicationReviewPrompt
import app.logdate.client.repository.account.PublicationState
import app.logdate.feature.core.settings.account.atmosphere.AppPasswordCreatedDialog
import app.logdate.feature.core.settings.account.atmosphere.AppPasswordsSection
import app.logdate.feature.core.settings.account.atmosphere.AppPasswordsSectionState
import app.logdate.feature.core.settings.account.atmosphere.AtmosphereAction
import app.logdate.feature.core.settings.account.atmosphere.AtmosphereEntrySummary
import app.logdate.feature.core.settings.account.atmosphere.AtmosphereIdentityActions
import app.logdate.feature.core.settings.account.atmosphere.AtmosphereIdentityUiState
import app.logdate.feature.core.settings.account.atmosphere.ConnectedAppsContent
import app.logdate.feature.core.settings.account.atmosphere.ConnectedAppsSectionState
import app.logdate.feature.core.settings.account.atmosphere.OneTimeAppPassword
import app.logdate.feature.core.settings.account.atmosphere.PublicationSectionState
import app.logdate.feature.core.settings.account.atmosphere.PublishIdentityContent
import app.logdate.feature.core.settings.account.recovery.IdentityCustodyCapabilities
import app.logdate.feature.core.settings.account.recovery.IdentityCustodyUiState
import app.logdate.feature.core.settings.account.signin.PasskeyRow
import app.logdate.feature.core.settings.account.signin.SignInMethodsContent
import app.logdate.feature.core.settings.account.signin.SignInMethodsUiState
import app.logdate.shared.model.PasskeyAuthenticationOptions
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.theme.LogDateTheme
import kotlinx.datetime.LocalDate
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** Renders the Wave 4 adaptive matrix for Account, Publish Identity, Sign-in Methods, and Connected Apps. */
@OptIn(ExperimentalTestApi::class)
class AtmosphereIdentityRenderTest {
    private val sampleApps =
        listOf(
            ConnectedApp(
                clientId = "https://grain.social/client-metadata.json",
                clientName = "Grain",
                scope = "atproto blob:image",
                grantedAt = "2026-12-01T10:00:00Z",
                expiresAt = "2027-01-01T10:00:00Z",
                sessionCount = 2,
                clientLogoUri = null,
            ),
            ConnectedApp(
                clientId = "https://bsky.app/client-metadata.json",
                clientName = "Bluesky Web",
                scope = "atproto transition:generic",
                grantedAt = "2026-12-18T08:15:00Z",
                expiresAt = "2027-01-18T08:15:00Z",
                sessionCount = 1,
                clientLogoUri = null,
            ),
        )
    private val samplePasswords =
        listOf(
            AppPasswordSummary(id = "pw-1", name = "Desktop client", createdAt = "2026-12-10T12:00:00Z"),
        )
    private val reviewPrompt =
        PublicationReviewPrompt(
            reviewId = "rev-1",
            username = "alice.logdate.app",
            history =
                PublicationHistory(
                    updates = 2,
                    signingChanges = 1,
                    recoveryChanges = 0,
                    previousUsernames = listOf("alice0.logdate.app"),
                ),
            passkey = PasskeyAuthenticationOptions(challenge = "ch-1", rpId = "logdate.app", allowCredentials = emptyList()),
        )
    private val publishState =
        AtmosphereIdentityUiState(
            publication = PublicationSectionState.Loaded(username = "alice.logdate.app", state = PublicationState.PRIVATE),
            pendingPublicationReview = reviewPrompt,
            hasLoaded = true,
        )
    private val populatedAppsState =
        AtmosphereIdentityUiState(
            publication = PublicationSectionState.Loaded(username = "alice.logdate.app", state = PublicationState.PUBLIC),
            connectedApps = ConnectedAppsSectionState.Loaded(sampleApps),
            appPasswords = AppPasswordsSectionState.Loaded(samplePasswords),
            hasLoaded = true,
        )
    private val emptyAppsState =
        AtmosphereIdentityUiState(
            publication = PublicationSectionState.Loaded(username = "alice.logdate.app", state = PublicationState.PRIVATE),
            connectedApps = ConnectedAppsSectionState.Loaded(emptyList()),
            hasLoaded = true,
        )
    private val signedInAccountState =
        AccountUiState.SignedIn(
            header = AccountHeader(displayName = "Alice Chen", username = "alice"),
            signIn = SignInSummary.Known(passkeyCount = 2, linkedProviders = listOf(LinkedSignInProvider.Kind.GOOGLE)),
            hasRecoveryPhrase = true,
            email = EmailRow(address = "alice@example.com", isVerified = true, canVerify = false),
            server = ServerRow(name = "LogDate Cloud", host = "cloud.logdate.app", isLogDateCloud = true),
            isSigningOut = false,
            identityCustody =
                IdentityCustodyUiState.Available(
                    capabilities =
                        IdentityCustodyCapabilities(
                            canExportKey = true,
                            canRotateKey = true,
                            canRecoverAccountKey = true,
                            canViewChangeHistory = true,
                        ),
                ),
            atmosphereIdentity =
                AtmosphereEntrySummary(
                    publicationState = PublicationState.PRIVATE,
                    username = "alice.logdate.app",
                    connectedAppsAvailable = true,
                    connectedAppCount = 2,
                ),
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
    fun `renders account publish step sign-in methods and app password dialog`() {
        render(
            name = "wave4-oauth-account-phone",
            width = 411,
            height = 1280,
            expectText = "Use your identity across apps",
        ) {
            AccountContent(
                state = signedInAccountState,
                destinations = AccountDestinations({}, {}, {}, {}, {}, {}, {}, {}),
                onOpenEmailVerification = {},
                onSignOut = {},
            )
        }

        render(
            name = "wave4-oauth-account-tablet",
            width = 1000,
            height = 760,
            expectText = "Use your identity across apps",
            assert = {
                val scrollableCount = onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
                assertTrue(scrollableCount >= 2, "Expected dual-column Account scrollables on tablet, got $scrollableCount")
            },
        ) {
            AccountContent(
                state = signedInAccountState,
                destinations = AccountDestinations({}, {}, {}, {}, {}, {}, {}, {}),
                onOpenEmailVerification = {},
                onSignOut = {},
            )
        }

        render(
            name = "wave4-oauth-publish-phone",
            width = 411,
            height = 920,
            expectText = "Make your identity public",
        ) {
            PublishIdentityContent(
                state = publishState,
                onBack = {},
                onConfirm = {},
                onRetry = {},
            )
        }

        render(
            name = "wave4-oauth-publish-public",
            width = 411,
            height = 820,
            expectText = "Your identity is public",
        ) {
            PublishIdentityContent(
                state =
                    AtmosphereIdentityUiState(
                        publication = PublicationSectionState.Loaded(username = "alice.logdate.app", state = PublicationState.PUBLIC),
                        hasLoaded = true,
                    ),
                onBack = {},
                onConfirm = {},
                onRetry = {},
            )
        }

        render(
            name = "wave4-oauth-signin-passwords-phone",
            width = 411,
            height = 920,
            expectText = "Desktop client",
        ) {
            SignInMethodsContent(
                state =
                    SignInMethodsUiState.Loaded(
                        passkeys =
                            listOf(
                                PasskeyRow(
                                    credentialId = "pk-1",
                                    deviceName = "Pixel 9 Pro",
                                    addedOn = LocalDate(2026, 9, 12),
                                    lastUsedOn = LocalDate(2026, 12, 28),
                                    canRemove = true,
                                ),
                            ),
                        linkedProviders = emptyList(),
                        canAddPasskey = true,
                    ),
                onBack = {},
                onRetry = {},
                onAddPasskey = {},
                onRemovePasskey = {},
                appPasswordsContent = {
                    AppPasswordsSection(
                        passwords = samplePasswords,
                        activeAction = AtmosphereAction.Idle,
                        onCreateAppPassword = {},
                        onRevokeAppPassword = {},
                        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding),
                    )
                },
            )
        }

        renderDialog(
            name = "wave4-oauth-app-password-dialog",
            width = 411,
            height = 720,
            expectText = "Save app password",
        ) {
            AppPasswordCreatedDialog(
                oneTimePassword = OneTimeAppPassword(name = "Desktop client", password = "k9qp-4m2x-v7rb-t3nz"),
                onDone = {},
            )
        }

        renderDialog(
            name = "wave4-oauth-app-password-dialog-copied",
            width = 411,
            height = 720,
            expectText = "Copied",
        ) {
            AppPasswordCreatedDialog(
                oneTimePassword = OneTimeAppPassword(name = "Desktop client", password = "k9qp-4m2x-v7rb-t3nz"),
                onDone = {},
                initiallyCopied = true,
            )
        }

        renderDialog(
            name = "wave4-oauth-app-password-dialog-dark",
            width = 411,
            height = 720,
            dark = true,
            expectText = "Save app password",
        ) {
            AppPasswordCreatedDialog(
                oneTimePassword = OneTimeAppPassword(name = "Desktop client", password = "k9qp-4m2x-v7rb-t3nz"),
                onDone = {},
            )
        }
    }

    @Test
    fun `renders connected apps adaptive matrix and publish step rtl large text`() {
        render(
            name = "wave4-oauth-connected-apps-phone",
            width = 411,
            height = 1280,
            expectText = "Discover Atmosphere apps",
        ) {
            ConnectedAppsContent(state = populatedAppsState, actions = AtmosphereIdentityActions())
        }

        render(
            name = "wave4-oauth-connected-apps-empty",
            width = 411,
            height = 1040,
            expectText = "No connected apps yet",
        ) {
            ConnectedAppsContent(state = emptyAppsState, actions = AtmosphereIdentityActions())
        }

        render(
            name = "wave4-oauth-connected-apps-landscape",
            width = 891,
            height = 411,
            expectText = "Discover Atmosphere apps",
        ) {
            ConnectedAppsContent(state = populatedAppsState, actions = AtmosphereIdentityActions())
        }

        render(
            name = "wave4-oauth-connected-apps-book-foldable",
            width = 1000,
            height = 800,
            expectText = "Discover Atmosphere apps",
            assert = {
                val scrollableCount = onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
                assertTrue(scrollableCount >= 2, "Expected dual-pane ConnectedApps around book hinge, got $scrollableCount")
            },
        ) {
            ConnectedAppsContent(
                state = populatedAppsState,
                actions = AtmosphereIdentityActions(),
                foldableLayoutInfo = bookFoldable,
            )
        }

        render(
            name = "wave4-oauth-connected-apps-tablet-dark",
            width = 1000,
            height = 700,
            dark = true,
            expectText = "Discover Atmosphere apps",
            assert = {
                val scrollableCount = onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
                assertTrue(scrollableCount >= 2, "Expected dual-pane ConnectedApps on tablet, got $scrollableCount")
            },
        ) {
            ConnectedAppsContent(state = populatedAppsState, actions = AtmosphereIdentityActions())
        }

        render(
            name = "wave4-oauth-connected-apps-desktop-wide",
            width = 1280,
            height = 800,
            expectText = "Discover Atmosphere apps",
            assert = {
                val scrollableCount = onAllNodes(hasScrollAction()).fetchSemanticsNodes().size
                assertTrue(scrollableCount >= 2, "Expected dual-pane ConnectedApps on desktop wide, got $scrollableCount")
            },
        ) {
            ConnectedAppsContent(state = populatedAppsState, actions = AtmosphereIdentityActions())
        }

        render(
            name = "wave4-oauth-publish-rtl-200",
            width = 411,
            height = 960,
            fontScale = 2f,
            rtl = true,
            expectText = "Make public",
            scrollTo = "Previous handles",
        ) {
            PublishIdentityContent(
                state = publishState,
                onBack = {},
                onConfirm = {},
                onRetry = {},
            )
        }
    }

    private fun render(
        name: String,
        width: Int,
        height: Int,
        dark: Boolean = false,
        fontScale: Float = 1f,
        rtl: Boolean = false,
        scrollTo: String? = null,
        expectText: String? = null,
        assert: (ComposeUiTest.() -> Unit)? = null,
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
        scrollTo?.let { onNodeWithText(it, substring = true).performScrollTo() }
        expectText?.let { onNodeWithText(it, substring = true).assertExists() }
        assert?.invoke(this)
        save(onRoot().captureToImage(), name)
    }

    private fun renderDialog(
        name: String,
        width: Int,
        height: Int,
        dark: Boolean = false,
        expectText: String,
        content: @Composable () -> Unit,
    ) = runDesktopComposeUiTest(width = width, height = height) {
        setContent {
            LogDateTheme(darkTheme = dark) { content() }
        }
        onNodeWithText(expectText, substring = true).assertExists()
        save(onNode(isDialog()).captureToImage(), name)
    }

    private fun save(
        bitmap: ImageBitmap,
        name: String,
    ) {
        val pixels = bitmap.toPixelMap()
        val image = BufferedImage(bitmap.width, bitmap.height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) image.setRGB(x, y, pixels[x, y].toArgb())
        val root = File("build/reports/atmosphere-identity-renders").apply { mkdirs() }
        ImageIO.write(image, "png", File(root, "$name.png"))
    }
}
