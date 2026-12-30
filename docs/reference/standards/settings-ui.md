# Settings UI composition

This standard is for engineers building or modifying Settings screens, embedded preference forms,
and multi-step account wizards in LogDate. Follow it to choose the right shared primitive, keep
typography and spacing consistent across viewports, and pass `checkSettingsUiContract`.

## The 7-layer architecture

Every Settings surface composes downward through seven layers. Features consume the higher-level
scaffolds, sections, cards, and rows instead of reimplementing `ListItem`, `Switch`, `RadioButton`,
or magic layout numbers.

This component diagram shows the seven layers and their dependency direction:

```mermaid
flowchart TD
    L7["Layer 7: Adaptive host\n(SettingsActivityScene & navigation metadata)"]
    L6["Layer 6: Scaffolds\n(SettingsScaffold, SettingsGridScaffold, StepScaffold)"]
    L5["Layer 5: Grouping\n(SettingsSection, SettingsSubsection, MaterialContainer)"]
    L4["Layer 4: Expressive cards & facts\n(SettingsHeroCard, SettingsSummaryCard, ExpandableToggleSettingsCard, SettingsFactRow)"]
    L3["Layer 3: Interactive rows\n(SettingsNavigationItem, ToggleSettingsItem, LinkedToggleSettingsItem, SettingsChoiceItem, SettingsDestructiveItem, SimpleSettingsItem)"]
    L2["Layer 2: Row & visual atoms\n(SettingsRow, SettingsIconBadge, SettingsEntityAvatar, MasterFeatureToggle)"]
    L1["Layer 1: Foundation tokens\n(SettingsDefaults, Typography, Spacing, MaterialShapes)"]

    L7 --> L6
    L6 --> L5
    L6 --> L4
    L5 --> L3
    L4 --> L2
    L3 --> L2
    L2 --> L1
    L5 --> L1
    L6 --> L1
```

## Foundation tokens and icons

`SettingsDefaults` (`client/ui/.../common/SettingsDefaults.kt`) owns all Settings layout constants:

| Token                                  | Value                  | Use                                                                            |
| -------------------------------------- | ---------------------- | ------------------------------------------------------------------------------ |
| `SectionHeaderGap`                     | `Spacing.sm` (`8.dp`)  | Gap between a section heading and its `MaterialContainer`                      |
| `SectionSpacing`                       | `Spacing.xl` (`24.dp`) | Gap between top-level sections inside `SettingsScaffold` (`3×` the header gap) |
| `SubsectionHeaderGap`                  | `Spacing.sm` (`8.dp`)  | Gap inside `SettingsSubsection`                                                |
| `CardPadding`                          | `Spacing.lg` (`16.dp`) | Inner padding for hero, summary, and expandable toggle cards                   |
| `ItemGap`                              | `Spacing.xs` (`4.dp`)  | Gap between direct rows inside `MaterialContainer`                             |
| `ContentHorizontalPadding`             | `Spacing.lg` (`16.dp`) | Side margin for content panes                                                  |
| `IconSize`                             | `24.dp`                | Standard icon size in rows and `SettingsFactRow`                               |
| `IconBadgeSize` / `IconBadgeGlyphSize` | `40.dp` / `22.dp`      | Shaped container and glyph in `SettingsIconBadge`                              |
| `EntityAvatarSize` / `HeroAvatarSize`  | `48.dp` / `80.dp`      | Avatar sizes in `SettingsEntityAvatar`                                         |
| `SingleColumnMaxWidth`                 | `600.dp`               | Readability cap for single-column Settings screens                             |
| `TwoColumnDetailBreakpoint`            | `840.dp`               | Width threshold for built-in two-column `SettingsScaffold`                     |
| `CompactHeaderMaxHeight`               | `480.dp`               | Height threshold below which `SettingsScaffold` pins a compact `TopAppBar`     |
| `MinimumTouchTarget`                   | `48.dp`                | Minimum interactive height for controls                                        |

Use `MaterialTheme.typography` directly: `bodyLarge` is `16.sp / 24.sp`, `bodyMedium` is
`14.sp / 20.sp`, `titleMedium` is `16.sp / 24.sp` (`FontWeight.Medium`), and `titleSmall` is
`14.sp / 20.sp` (`FontWeight.Medium`). Always use `Icons.Rounded` or `Icons.AutoMirrored.Rounded`
in Settings surfaces.

## Choose an existing component

| Content                         | Component                                   | Interaction                                                                                                                    |
| ------------------------------- | ------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------ |
| Settings destination            | `SettingsScaffold`                          | Owns collapsing or auto-compact top bar, pane-aware back action, two-column split, scrolling, and insets                       |
| Grid of things to choose        | `SettingsGridScaffold`                      | Same header, width limit, and insets around a grid with a bottom bar                                                           |
| Multi-step wizard               | `StepScaffold`                              | Full-stage flow with fixed title and pinned actions; collapses decorative hero below `520.dp` height or at `fontScale >= 1.8f` |
| Related rows                    | `SettingsSection`                           | Heading (`titleMedium`), `8.dp` gap, `MaterialContainer`, optional `description` (`bodyMedium`) below                          |
| Compact sub-group               | `SettingsSubsection`                        | `titleSmall` heading in `primary`, `8.dp` gap, optional `description`                                                          |
| Opens another screen            | `SettingsNavigationItem`                    | Whole row is clickable and supplies the trailing chevron                                                                       |
| Destructive row action          | `SettingsDestructiveItem`                   | Tints headline and optional icon with `error`                                                                                  |
| Specialized compound row        | `SettingsRow`                               | Shared layout and text roles; use only for independent controls                                                                |
| Inline action or status         | `SimpleSettingsItem`                        | Supply a real callback, or leave `onClick = null` for passive display                                                          |
| One of several choices          | `SettingsChoiceItem`                        | Whole row owns radio semantics and passes `selected` to `SettingsRow`                                                          |
| Boolean preference              | `ToggleSettingsItem`                        | One switch semantics node for the whole row                                                                                    |
| Linked preference               | `LinkedToggleSettingsItem`                  | Separate navigation and switch targets                                                                                         |
| Feature-wide enablement         | `MasterFeatureToggle`                       | One master switch per feature detail page                                                                                      |
| Prominent status or promo       | `SettingsHeroCard`                          | `extraLarge` tonal card with optional badge, description, content, and `FlowRow` actions                                       |
| Read-only summary or disclosure | `SettingsSummaryCard`                       | `surfaceContainerLow` card with `CardPadding` instead of passive `SettingsRow` abuse                                           |
| Unboxed explanatory fact        | `SettingsFactRow`                           | Icon-led note directly on the page canvas                                                                                      |
| Expandable tonal toggle         | `ExpandableToggleSettingsCard`              | `extraLarge` tonal card with `SettingsIconBadge`, live subtitle, switch, and `Presence`-animated body                          |
| Shaped icon / entity mark       | `SettingsIconBadge`, `SettingsEntityAvatar` | Expressive `MaterialShapes` containers with paired roles or `readableInkOn`                                                    |

Export and import options are destinations, including when they open sheets. Use
`SettingsNavigationItem` for the entire row rather than a button beside a passive label. Keep one
export action per page. `NativeBackupSettingsSection` contains platform coverage only; place
archive navigation in the page's data-management section or its separate archive row.

Android cloud backup and device transfer are platform-managed capabilities. Their coverage is
explanatory text, without a settings container, row background, or navigation affordance.
`NativeBackupSettingsSection` keeps actual recovery actions interactive. Backup's separate
“Export and import” destination comes before the platform explanations so both saving and restoring
a file are discoverable. Keep LogDate Cloud account actions in `SyncPromotionCard` and signed-in
status in `BackupStatusItem` rather than recreating those cards per page.

## Adaptive layout, pane context, and full-stage wizards

`SettingsActivityScene` wraps the detail pane of a dual-pane layout in `LocalSettingsPaneContext`
with `SettingsPaneContext(isDualPane = true, isCategoryRoot = isCategoryRoot)`. Register category
roots with `settingsDetailMetadata(category, categories, isCategoryRoot = true)`.

- When `isDualPane && isCategoryRoot`, `SettingsScaffold` hides its back arrow so only the Settings
  overview rail shows `←`.
- Sub-pages pushed deeper inside a category (`isCategoryRoot = false`) keep their `←` arrow to pop
  back inside the detail pane.
- Single-pane hosts leave `LocalSettingsPaneContext` at its default (`isDualPane = false`), so every
  screen keeps `←`.

`SettingsScaffold` automatically enables its pinned `TopAppBar` (`compactHeader = true`) whenever
the viewport height drops below `SettingsDefaults.CompactHeaderMaxHeight` (`480.dp`), such as phone
landscape or a tabletop half-pane.

For screens with two balanced section groups, pass `secondaryContent` to a single
`SettingsScaffold` instead of nesting custom rows or dropping the top bar. Below
`SettingsDefaults.TwoColumnDetailBreakpoint` (`840.dp`) and without a vertical hinge, primary and
secondary sections stack inside one `LazyColumn`. At or above `840.dp`, or on a book-posture
vertical hinge, `SettingsScaffold` splits the body into two `LazyColumn` panes while keeping one
top bar, back button, snackbar, and inset frame.

Multi-step `StepScaffold` wizards (`MoveServerRoute`, `RecoveryPhraseEntrySettingsRoute`) must not
carry `settingsDetailMetadata`. Omitting that metadata lets them run full-stage so `StepScaffold`
controls its own centered panel and side-by-side posture layouts instead of being trapped beside the
category rail.

Inside `StepScaffold`, the decorative hero slot stays `88.dp` at normal text sizes on tall screens,
shrinks to `56.dp` when `fontScale >= 1.5f`, and collapses to `0.dp` (omitting the `Spacing.xl`
spacer) when `maxHeight < 520.dp` or `fontScale >= 1.8f`. That prevents form fields from being pushed
off-screen behind pinned actions.

## One base for each function

`SettingsRow` is the only settings implementation allowed to call Material 3 `ListItem`.
`SimpleSettingsItem`, `SettingsNavigationItem`, `SettingsDestructiveItem`, `ToggleSettingsItem`,
`SettingsChoiceItem`, and the navigation portion of `LinkedToggleSettingsItem` all delegate to it.
Every title uses `bodyLarge`; every supporting description uses `bodyMedium`; overlines use
`labelSmall`. Do not override supporting text styles in a feature.

Use `SettingsNavigationItem` for navigation, including destinations without an icon.
`ToggleSettingsItem` owns one switch semantics node for the entire row; its visual switch delegates
to that action. `LinkedToggleSettingsItem` intentionally keeps navigation and preference changes
as separate targets. `MasterFeatureToggle` measures the label's widest word and stacks its switch
below the label when that word cannot fit beside the switch. A passive `SimpleSettingsItem` has no
click action unless a real callback is supplied.

A list that shows its destination beside it, such as the Settings overview beside an open category,
passes `selected` to `SettingsNavigationItem`. `SettingsChoiceItem` also forwards `selected` to
`SettingsRow`, so active radio choices use the same `secondaryContainer` fill and spring-rounded
`extraLarge` corners. Leave `selected` null in an ordinary navigation list so rows are not
announced as a selection. `LocalSettingsSelectionReveal` scrolls the selected row into view once
per selection.

`checkSettingsUiContract` rejects raw `ListItem`, `Switch`, and `RadioButton` calls in settings
packages and sources using settings scaffolds or sections, including aliased imports. It also
rejects local supporting text styles in `SettingsRow`, local cards grouping multiple shared rows,
and standalone buttons directly inside `SettingsSection` outside form sections.

## Emit rows directly

`SettingsSection` delegates to `MaterialContainer`, which spaces its **direct layout children** by
`SettingsDefaults.ItemGap` (`4.dp`). Each row must remain a separate child.

```kotlin
SettingsSection(title = stringResource(Res.string.data_management)) {
    ExportDataItem(onShowExportOptions = onShowExportOptions)
    ImportBackupItem(onShowRestoreSheet = onShowRestoreSheet)
}
```

Wrapping multiple rows in a `Column` or `Row` turns them into one child and removes their spacing.
`checkSettingsUiContract` parses Kotlin and rejects layout wrappers around multiple known settings
rows (`SettingsRow`, `SettingsChoiceItem`, `SimpleSettingsItem`, `SettingsNavigationItem`,
`SettingsDestructiveItem`, `ToggleSettingsItem`, `LinkedToggleSettingsItem`, `ExportDataItem`,
`ImportBackupItem`). Extend that set in `SettingsUiContract.kt` whenever adding a shared row
primitive.

When a destination title already describes its only action group, use `MaterialContainer` directly
instead of repeating the page title in a `SettingsSection`.

Export and import use the shared `DataTransferModal`: a centered `640.dp`-wide dialog on spacious
windows (at least `840×600.dp`) and a bottom sheet on compact or short windows. Both use
`DataTransferSheetScrollContent` with confirmation actions in its padded footer.

## Archive options inside sheets

Export and restore category preferences use the same section and toggle rows inside sheets. Emit
each category directly inside `SettingsSection` inside the sheet's scrolling content, and keep
confirmation actions outside the section.

```kotlin
SettingsSection(title = stringResource(Res.string.restore_import_options_label)) {
    Presence(visible = preview.hasDrafts) {
        ToggleSettingsItem(
            title = stringResource(Res.string.export_category_drafts),
            description = pluralStringResource(
                Res.plurals.export_category_item_count,
                preview.stats.draftCount,
                preview.stats.draftCount,
            ),
            checked = options.includeDrafts,
            onCheckedChange = { updateOptions(options.copy(includeDrafts = it)) },
        )
    }
}
```

Omit the restore section when the archive has no optional categories. `checkSettingsUiContract`
recognizes `RestoreBottomSheet.kt` and `ExportOptionsBottomSheet.kt` even outside settings
packages. Compose the page scaffold first and its sheet overlays afterward inside a full-size `Box`
because `PlatformSheet` renders inline during inspection.

## Archive result hierarchy

Export and import completion share a sheet-level result hierarchy: a status icon and `headlineSmall`
title, followed by a `bodyLarge` explanation. Keep the archive name, metadata, and one compact
category-count summary subordinate to the outcome. Recovery actions appear before archive details
when the user needs to continue work. Do not nest a result card inside the sheet or repeat counts in
stat tiles.

```kotlin
DataTransferResultHeader(
    title = stringResource(resultTitle),
    description = stringResource(resultDescription),
    icon = statusIcon,
    iconTint = statusTint,
)
DataTransferArchiveSummary(
    fileName = archiveName,
    fileDetails = localizedMetadata,
    countsSummary = localizedCounts,
)
```

## Verification and examples

Run the contract check and shared UI tests after changing Settings primitives or screens:

```sh
./gradlew :client:feature:core:checkSettingsUiContract :client:ui:desktopTest
JAVA_TOOL_OPTIONS=-Djava.awt.headless=true ./gradlew :client:feature:core:desktopTest \
  --tests '*Settings*' --tests '*Account*' --tests '*MoveServer*' --tests '*Backup*'
./gradlew :app:compose-main:desktopTest --tests '*SettingsActivity*'
```

Inspect rendered screenshots across phone, landscape (`891×411`), tablet dual-pane (`1000×700`),
wide two-column desktop (`1280×800`), book foldable hinge, component showcase, and `fontScale = 2f`
step flows using `SettingsFrameworkRenderTest.kt`. Also verify existing screenshot catalogs with
`:client:screenshot-scenes:desktopTest` and
`:app:android-main:validateDebugScreenshotTest --tests '*NativeBackup*'` when modifying shared
native backup views. See [Screenshot tests](../../testing/screenshot-tests.md) for the Android
harness.

## Open gaps

Wave 1 establishes the shared framework, tokens, adaptive scaffold behavior, and documentation.
Existing screens that still hand-roll cards, `Icons.Default`/`Icons.Outlined`, passive `SettingsRow`
summaries, or redundant section spacing will migrate onto these primitives in follow-up waves.
