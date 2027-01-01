@file:OptIn(ExperimentalTestApi::class)
@file:Suppress("ktlint:standard:function-naming")

package app.logdate.feature.core.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.logdate.client.repository.account.LinkedSignInProvider
import app.logdate.feature.core.settings.account.AccountContent
import app.logdate.feature.core.settings.account.AccountDestinations
import app.logdate.feature.core.settings.account.AccountHeader
import app.logdate.feature.core.settings.account.AccountUiState
import app.logdate.feature.core.settings.account.EmailRow
import app.logdate.feature.core.settings.account.ServerRow
import app.logdate.feature.core.settings.account.SignInSummary
import app.logdate.ui.common.ExpandableToggleSettingsCard
import app.logdate.ui.common.FilledTextField
import app.logdate.ui.common.LocalSettingsPaneContext
import app.logdate.ui.common.MaterialContainer
import app.logdate.ui.common.SettingsChoiceItem
import app.logdate.ui.common.SettingsDefaults
import app.logdate.ui.common.SettingsDestructiveItem
import app.logdate.ui.common.SettingsEntityAvatar
import app.logdate.ui.common.SettingsFactRow
import app.logdate.ui.common.SettingsHeroCard
import app.logdate.ui.common.SettingsIconBadge
import app.logdate.ui.common.SettingsNavigationItem
import app.logdate.ui.common.SettingsPaneContext
import app.logdate.ui.common.SettingsScaffold
import app.logdate.ui.common.SettingsSection
import app.logdate.ui.common.SettingsSubsection
import app.logdate.ui.common.SettingsSummaryCard
import app.logdate.ui.foldable.FoldableHingeBounds
import app.logdate.ui.foldable.FoldableHingeInfo
import app.logdate.ui.foldable.FoldableHingeOrientation
import app.logdate.ui.foldable.FoldableHingeState
import app.logdate.ui.foldable.FoldableLayoutInfo
import app.logdate.ui.foldable.FoldableOcclusionType
import app.logdate.ui.foldable.FoldablePosture
import app.logdate.ui.step.StepScaffold
import app.logdate.ui.theme.LogDateTheme
import app.logdate.ui.theme.Spacing
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertTrue

/** Renders Wave 1 Settings UI framework states headlessly for visual and geometry checks. */
class SettingsFrameworkRenderTest {
    private val outputDir =
        System.getenv("LOGDATE_SETTINGS_FRAMEWORK_SCREENSHOT_DIR")?.let(::File)
            ?: File("build/reports/settings-framework-renders")

    @Test
    fun `renders phone overview and account side by side`() {
        val overview = capture(411, 891) { sampleOverview(selectedSection = null) }
        val account =
            capture(
                width = 411,
                height = 891,
                assert = {
                    onNodeWithText("2 passkeys, Google", substring = true).assertExists()
                    onNodeWithText("2 passkeys\u2003Google", substring = true).assertDoesNotExist()
                },
            ) {
                sampleAccount()
            }
        val gap = 24
        val composite = BufferedImage(overview.width + gap + account.width, overview.height, BufferedImage.TYPE_INT_ARGB)
        val graphics = composite.createGraphics()
        graphics.color = java.awt.Color(0xE8, 0xE8, 0xEA)
        graphics.fillRect(0, 0, composite.width, composite.height)
        graphics.drawImage(overview, 0, 0, null)
        graphics.drawImage(account, overview.width + gap, 0, null)
        graphics.dispose()
        writePng(composite, "framework-phone-overview-and-account")
    }

    @Test
    fun `renders landscape compact header automatically`() {
        val image =
            capture(891, 411, assert = { onNodeWithText("Account", substring = true).assertExists() }) {
                sampleAccount()
            }
        writePng(image, "framework-landscape-compact-header")
    }

    @Test
    fun `renders tablet dual pane with single back arrow`() {
        val image =
            capture(
                width = 1000,
                height = 700,
                assert = { onAllNodesWithContentDescription("Back").assertCountEquals(1) },
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(Spacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                ) {
                    Surface(Modifier.width(300.dp).fillMaxHeight(), shape = MaterialTheme.shapes.extraLarge) {
                        sampleOverview(selectedSection = "account")
                    }
                    Surface(Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.extraLarge) {
                        CompositionLocalProvider(
                            LocalSettingsPaneContext provides SettingsPaneContext(isDualPane = true, isCategoryRoot = true),
                        ) {
                            sampleAccount()
                        }
                    }
                }
            }
        writePng(image, "framework-tablet-two-pane")
    }

    @Test
    fun `renders desktop wide two column settings scaffold`() {
        val image =
            capture(
                width = 1280,
                height = 800,
                assert = {
                    val primary = onNodeWithTag("primary_section").getBoundsInRoot()
                    val secondary = onNodeWithTag("secondary_section").getBoundsInRoot()
                    assertTrue(primary.right <= secondary.left, "Expected primary left of secondary: $primary vs $secondary")
                    onNodeWithContentDescription("Back").assertExists()
                },
            ) {
                sampleDualColumnScaffold()
            }
        writePng(image, "framework-desktop-wide-two-col")
    }

    @Test
    fun `renders book foldable two column settings scaffold around hinge`() {
        val hinge = FoldableHingeBounds(left = 488.dp, top = 0.dp, right = 512.dp, bottom = 800.dp, width = 24.dp, height = 800.dp)
        val book =
            FoldableLayoutInfo(
                isFoldable = true,
                posture = FoldablePosture.Book,
                hinge =
                    FoldableHingeInfo(
                        bounds = hinge,
                        orientation = FoldableHingeOrientation.Vertical,
                        state = FoldableHingeState.HalfOpened,
                        occlusionType = FoldableOcclusionType.Full,
                        isSeparating = true,
                    ),
            )
        val image =
            capture(
                width = 1000,
                height = 800,
                assert = {
                    val primary = onNodeWithTag("primary_section").getBoundsInRoot()
                    val secondary = onNodeWithTag("secondary_section").getBoundsInRoot()
                    assertTrue(primary.right <= hinge.left, "Primary crossed hinge: $primary vs $hinge")
                    assertTrue(secondary.left >= hinge.right, "Secondary crossed hinge: $secondary vs $hinge")
                    onNodeWithContentDescription("Back").assertExists()
                },
            ) {
                Box(Modifier.fillMaxSize()) {
                    sampleDualColumnScaffold(foldableLayoutInfo = book)
                }
            }
        writePng(image, "framework-book-foldable")
    }

    @Test
    fun `renders promoted settings components showcase`() {
        val image =
            capture(
                width = 480,
                height = 1060,
                assert = {
                    onNodeWithText("Backup summary").assertExists()
                    onNodeWithText("Delete account").assertExists()
                },
            ) {
                Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(SettingsDefaults.ContentHorizontalPadding),
                        verticalArrangement = Arrangement.spacedBy(SettingsDefaults.SectionSpacing),
                    ) {
                        SettingsHeroCard(
                            title = "LogDate Cloud",
                            description = "Back up memories across your devices with end-to-end encryption.",
                            badge = {
                                val scheme = MaterialTheme.colorScheme
                                SettingsIconBadge(Icons.Rounded.CloudDone, containerColor = scheme.primary, contentColor = scheme.onPrimary)
                            },
                            actions = {
                                Button(onClick = {}) { Text("Back up now") }
                                TextButton(onClick = {}) { Text("Manage plan") }
                            },
                        )

                        SettingsSummaryCard(title = "Backup summary") {
                            SettingsFactRow(
                                icon = Icons.Rounded.Shield,
                                title = "Encrypted on device",
                                text = "Only your devices hold the key to unlock saved entries.",
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            SettingsEntityAvatar(label = "Alice")
                            SettingsEntityAvatar(label = "LogDate", size = 68.dp)
                            SettingsIconBadge(icon = Icons.Rounded.Key)
                        }

                        SettingsSubsection(
                            title = "Assistants",
                            description = "Control what connected apps can read.",
                        ) {
                            ExpandableToggleSettingsCard(
                                icon = Icons.Rounded.AutoAwesome,
                                title = "Read memories",
                                subtitle = "Travel notes, Daily",
                                checked = true,
                                onCheckedChange = {},
                                extra = {
                                    Text(
                                        "Sharing 2 journals",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                },
                            )
                            ExpandableToggleSettingsCard(
                                icon = Icons.Rounded.Lock,
                                title = "Start new entries",
                                subtitle = "Off",
                                checked = false,
                                onCheckedChange = {},
                            )
                        }

                        SettingsSection(
                            title = "Server choice",
                            description = "Choose where new memories are synced.",
                        ) {
                            SettingsChoiceItem(
                                title = "LogDate Cloud",
                                description = "Managed hosting and automatic backup",
                                selected = true,
                                onClick = {},
                            )
                            SettingsChoiceItem(
                                title = "Custom server",
                                description = "Connect to your own PDS or server",
                                selected = false,
                                onClick = {},
                            )
                        }

                        MaterialContainer {
                            SettingsDestructiveItem(
                                title = "Delete account",
                                description = "Permanently remove your cloud account and synced copies",
                                icon = {
                                    androidx.compose.material3.Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {},
                            )
                        }
                    }
                }
            }
        writePng(image, "framework-components-showcase")
    }

    @Test
    fun `renders step scaffold at 200 percent text with collapsed hero`() {
        val image =
            capture(
                width = 411,
                height = 891,
                fontScale = 2f,
                assert = {
                    onAllNodesWithTag("step_hero_mark").assertCountEquals(0)
                    val input = onNodeWithTag("step_input").getBoundsInRoot()
                    val button = onNodeWithTag("step_continue").getBoundsInRoot()
                    assertTrue(input.bottom <= button.top, "Input clipped behind button: $input vs $button")
                },
            ) {
                StepScaffold(
                    title = "Enter your server address",
                    supportingText = "Connect to a server that supports your account.",
                    onBack = {},
                    hero = {
                        Box(Modifier.testTag("step_hero_mark")) {
                            SettingsIconBadge(icon = Icons.Rounded.Storage)
                        }
                    },
                    actions = {
                        Button(onClick = {}, modifier = Modifier.fillMaxWidth().testTag("step_continue")) {
                            Text("Continue")
                        }
                    },
                ) {
                    FilledTextField(
                        value = "journal.example.com",
                        onValueChange = {},
                        label = { Text("Server address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("step_input"),
                    )
                }
            }
        writePng(image, "framework-step-large-text")
    }

    @Composable
    private fun sampleOverview(selectedSection: String?) {
        SettingsOverviewContent(
            onBack = {},
            onNavigateToProfile = {},
            onNavigateToAccount = {},
            onNavigateToDevices = {},
            onNavigateToReset = {},
            onNavigateToLocation = {},
            onNavigateToPrivacy = {},
            onNavigateToMemories = {},
            onNavigateToSync = {},
            onNavigateToExport = {},
            userProfile = UserProfile(name = "Alice Chen", username = "alice", isAuthenticated = true),
            selectedSection = selectedSection,
        )
    }

    @Composable
    private fun sampleAccount() {
        AccountContent(
            state =
                AccountUiState.SignedIn(
                    header = AccountHeader(displayName = "Alice Chen", username = "alice"),
                    signIn = SignInSummary.Known(passkeyCount = 2, linkedProviders = listOf(LinkedSignInProvider.Kind.GOOGLE)),
                    hasRecoveryPhrase = true,
                    email = EmailRow(address = "alice@example.com", isVerified = true, canVerify = false),
                    server = ServerRow(name = "LogDate Cloud", host = "cloud.logdate.app", isLogDateCloud = true),
                    isSigningOut = false,
                ),
            destinations = AccountDestinations({}, {}, {}, {}, {}, {}, {}, {}),
            onOpenEmailVerification = {},
            onSignOut = {},
        )
    }

    @Composable
    private fun sampleDualColumnScaffold(foldableLayoutInfo: FoldableLayoutInfo = FoldableLayoutInfo()) {
        SettingsScaffold(
            title = "Privacy & Security",
            onBack = {},
            foldableLayoutInfo = foldableLayoutInfo,
            secondaryContent = {
                item {
                    SettingsSection(
                        title = "Connected apps",
                        modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding).testTag("secondary_section"),
                        description = "Review services with access to your account.",
                    ) {
                        SettingsNavigationItem(title = "Assistants", description = "Manage connected assistants", onClick = {})
                        SettingsNavigationItem(title = "Location access", description = "Control background visits", onClick = {})
                    }
                }
            },
        ) {
            item {
                SettingsSection(
                    title = "Lock & access",
                    modifier = Modifier.padding(horizontal = SettingsDefaults.ContentHorizontalPadding).testTag("primary_section"),
                ) {
                    SettingsNavigationItem(title = "App lock", description = "Require screen lock when opening LogDate", onClick = {})
                    SettingsNavigationItem(title = "Recovery phrase", description = "Back up your encryption key", onClick = {})
                }
            }
            item { Spacer(Modifier.padding(bottom = Spacing.xs)) }
        }
    }

    private fun capture(
        width: Int,
        height: Int,
        fontScale: Float = 1f,
        assert: androidx.compose.ui.test.DesktopComposeUiTest.() -> Unit = {},
        content: @Composable () -> Unit,
    ): BufferedImage {
        lateinit var result: BufferedImage
        runDesktopComposeUiTest(width = width, height = height) {
            setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    LogDateTheme(dynamicColor = false, darkTheme = false) { content() }
                }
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
