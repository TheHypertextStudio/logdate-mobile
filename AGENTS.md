# LogDate Agent Guidelines

> Principles, workflow, and non-negotiables for any AI agent working in this repository.

## Product Purpose and Positioning

**LogDate is a home to document, reflect on, and share memories.** This is the prime directive
for product decisions, design, documentation, and marketing. Read
[`docs/product-info/product-positioning.md`](./docs/product-info/product-positioning.md) before
shaping product work or writing product copy.

LogDate provides journaling functionality, but **do not sell it primarily as a "journaling app"
or "diary app."** The category is crowded and does not express the holistic memory-oriented
purpose. Journals, entries, and writing are supporting functionality and valid technical terms.
Documenting, reflecting, and sharing are equally part of the product direction; do not reduce
the story to writing entries or treat sharing as incidental. Ground each feature and asset in
what a person wants to preserve, revisit, understand, or share. Keep platform and release
availability claims accurate; the product purpose does not establish that a feature has shipped.

App text never says "a log", "your log" or "search your log": there is no such thing in LogDate. Say
"memories", "timeline", "journal" or "entries". `scripts/check_app_wording.py` fails CI on it.

Continuously explore creative ways to record memories. Capture should be opinionated, fun, and
playful, with meaningful results people can preserve and revisit over a long time. Design the
recording experience and its lasting result together; avoid a collection of disconnected novelty
features. From an engineering perspective, LogDate is a shared memory platform with purpose-built
clients. Adapt workflows to each device, form factor, and use case, including watch, phone,
foldable, tablet, laptop, and potential TV experiences. Do not equate coherence with identical UI
or feature parity. These are product principles, not claims that every client or capability ships.

## Development Workflow

Every change lands on `main` through a pull request merged with **Rebase and merge**, the same way
every Hypertext Studio repository lands work. Work happens on a short-lived branch; there are no
long-lived feature branches, no merge commits, and no direct pushes to `main`. A rebase merge puts
each commit on `main` as-is, which demands extreme commit discipline — every commit must leave
`main` in a shippable state. Incomplete features are gated behind feature flags, not hidden in
branches.

Every change follows this process. No exceptions.

### 1. Understand

Before writing any code, determine:

- **What type of change is this?** Feature (`feat`), bug fix (`fix`), or maintenance (`chore`, including refactoring
  and documentation)? This determines the commit type.
- **What user-facing behavior does this serve?** LogDate is a multiplatform product (app + server) —
  changes are always in service of the user. A feature may span `client/*`, `shared/*`, and
  `server/` modules, and that's expected. Think in terms of the feature, not the module boundary.
- **What already exists?** Read the affected code. Check for existing utilities and patterns before
  creating new ones.

### 2. Plan

Design the approach before writing code. For non-trivial changes:

- Brainstorm interactively with the developer to clarify requirements, trade-offs, and scope.
- Trace the feature across layers: what UI changes, what domain logic, what data/repository changes?
- If API contracts or sync behavior are involved, trace changes through `:server` and validate
  impact in `:integration:server-client-e2e`.
- Keep the scope tight — one logical feature or fix, even if it touches several modules.

### 3. Write Tests First

Tests define the contract for the change. Write them before the implementation.

- Write tests that describe the expected behavior.
- If the implementation doesn't exist yet, create stubs or interfaces so the tests compile. Tests
  should fail because the behavior isn't implemented, not because the code doesn't build.
- For features spanning multiple modules, write tests at the appropriate layer: unit tests for
  domain logic, integration tests for repository/data interactions.

```bash
# Run tests for affected modules
./gradlew :client:feature:timeline:test :client:repository:test
```

### 4. Implement

Build the implementation to satisfy the tests.

- Follow existing patterns. Consistency matters more than novelty.
- Keep it minimal — implement what the tests require, nothing more.
- Work across module boundaries as needed. A single feature touching `client/feature/`,
  `client/domain/`, `client/repository/`, `shared/*`, and `server/` can be normal.
- **Gate incomplete features behind feature flags.** Every commit lands on `main`, so
  partially-built features must be invisible to users. Structure code so flagged paths are easy to
  find and remove once the feature ships.

### 5. Iterate Until Green

Run tests and quality checks. Fix failures. Repeat.

```bash
# Run tests for all affected modules
./gradlew :client:feature:timeline:test :client:domain:test

# Kotlin lint
./gradlew ktlintCheck

# Full build
./gradlew :app:android-main:assembleDebug
```

All tests must pass and quality gates must succeed before committing.

### 6. Review

Get feedback from the developer before committing. Walk through the changes, confirm the approach is
correct, and adjust if needed.

### 7. Commit

Each feat/fix commit describes one complete user-visible outcome and forms a product changelog entry.
Maintenance uses chore with an informative body. Scope the complete change to its registered product
domain, even when it touches multiple supporting modules.

Because every commit lands on `main`, every commit must leave the app in a shippable state. If the
feature isn't ready for users, it must be behind a feature flag. A commit that breaks `main` is
unacceptable regardless of how correct the code is.

For staging safety and commit mechanics, see [
`docs/reference/standards/git-guidelines.md`](./docs/reference/standards/git-guidelines.md).

### 8. Land Through a Pull Request

Rebase the branch onto `origin/main` (never merge `main` into it), push it, and open a pull request
against `main`. A pull request exists to give other developers understanding, so write the
description from [the Studio's template](https://github.com/TheHypertextStudio/.github/blob/main/.github/pull_request_template.md),
which never appears in a clone, and match its depth to the size of the change. Once CI passes,
merge with **Rebase and merge** so history stays linear. Agents ask the developer before pushing a
branch or opening a pull request.

The full flow, including conflict handling under the hooks, is in
[Branch and Pull Request Workflow](./docs/reference/standards/git-guidelines.md#branch-and-pull-request-workflow).

## Commit policy

Every commit has the type `feat`, `fix` or `chore` and a scope registered in
[`.hypertext/commits.json`](./.hypertext/commits.json). The commit-msg and pre-push hooks check
both. [Commit scopes](./docs/reference/standards/commit-scopes.md) lists the scopes, and
[Commit messages](./docs/reference/standards/commit-messages.md) describes the format.

## Non-Negotiable Principles

### You Touch It, You Fix It

If you modify ANY file, leave it better than you found it. Fix all lint violations, compile errors,
and broken tests in that file. No exceptions — "that was already there" is not acceptable.

### Honesty Over Completion

Never claim success with unresolved errors. Never lie by omission. Always check exit codes —
non-zero is a failure. If you cannot complete a task, say so clearly rather than producing broken
output.

### Commit Messages Describe User Impact

Commits are changelog entries. Think in terms of features, not layers. Scope to the feature the user
interacts with, not the internal module that happens to contain the code. Generic scopes like "
client" or "domain" are not valid — pick the specific feature scope.

Use [`docs/reference/standards/commit-messages.md`](./docs/reference/standards/commit-messages.md)
as the source of truth for commit message structure and detail. Follow that guide when writing
commit messages.

- `feat` and `fix` are reserved for changes that affect end-user behavior. If the user wouldn't
  notice the difference, use `chore` instead, with an informative body.
- Write `feat` commits as if consumed by the general public. The test: "Can I do something different
  because of this?"
- Focus on behavior, not implementation. Capitalize proper nouns (API, Kotlin, Android, Compose,
  Gradle, etc.).

### Minimal, Focused Changes

Keep modifications focused on the task. Don't add comments that restate code. Don't refactor
surrounding code unless asked. Don't over-engineer.

### Background automation and foreground focus

The Studio company standard requires routine agent, build, test, and rendering work to
preserve the operator's active app, keyboard focus, and Spaces/desktops. Use background
commands, APIs, files, and supported offscreen/headless modes. Never open or activate an
app, browser, visible terminal, or emulator window as an implicit build/test step.

LogDate's shared root Gradle configuration sets `java.awt.headless=true` on the
offscreen `desktopTest` JVMs. Preserve that worker setting; a flag on the Gradle daemon
alone is insufficient. Tests that genuinely require a display need a separate interactive
task, explicit opt-in for the run, and authorization for visible interaction. Do not
silently fall back to headed execution or claim headless renders prove native-window
coverage. Run Android emulators without a window where supported and retain all device
and app-data protections below. Report unrun interactive checks as unverified.

For the shared policy and configuration-only Gradle check, see Hypertext Studio
`product-standards/docs/repository-standards.md`, **Background automation**, and
`product-standards/docs/product-standards.md`, **Background automation and foreground focus**.

### Android devices

Agents may run Android work on physical devices as well as emulators: `adb` commands, installs,
instrumentation, `connected*AndroidTest` tasks, and debugging over wireless ADB. The owner keeps a
dedicated test phone for this, and a physical device is the right target when a bug needs real
hardware.

Data on the owner's personal phones is still protected, because a phone can hold a real journal
under `studio.hypertext.logdate` or the retired `co.reasonabletech.logdate`. Commands that erase an
installed app or its data run only on an emulator or on a device whose serial is listed in
`LOGDATE_TEST_DEVICE_SERIALS` (comma- or space-separated). These commands include `adb uninstall`,
`pm clear`, `pm uninstall`, `cmd package clear`, `rm` under `/data/data`, Gradle `uninstall*` tasks,
and `connected*AndroidTest`, which uninstalls the app when it finishes.

- Name the target with `adb -s <serial>` or `ANDROID_SERIAL` whenever more than one device is
  connected, and always for a command that erases data.
- Prefer Gradle Managed Devices for repeatable runs: CI-equivalent instrumentation, screenshot
  references, and benchmarks. The devices and groups are listed in
  [`docs/DEVELOPMENT.md`](./docs/DEVELOPMENT.md#devices). Never create a hand-made emulator.
- `.codex/hooks/block_unsafe_android_commands.py` enforces the erase rule.

## Key References

| Topic                              | Location                                                                                                                                              |
| ---------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------- |
| Build commands                     | [`./run help`](./run)                                                                                                                                 |
| Product purpose & positioning      | [`docs/product-info/product-positioning.md`](./docs/product-info/product-positioning.md)                                                              |
| Architecture & module map          | [`docs/repository-layout.md`](./docs/repository-layout.md) and module `README.md` files                                                               |
| Commit message format              | [`docs/reference/standards/commit-messages.md`](./docs/reference/standards/commit-messages.md)                                                        |
| Valid commit scopes                | [`.hypertext/commits.json`](./.hypertext/commits.json) and [`docs/reference/standards/commit-scopes.md`](./docs/reference/standards/commit-scopes.md) |
| Git workflow & safety              | [`docs/reference/standards/git-guidelines.md`](./docs/reference/standards/git-guidelines.md)                                                          |
| Entrypoint structure & size limits | [`docs/reference/standards/entrypoint-structure.md`](./docs/reference/standards/entrypoint-structure.md)                                              |

## Code Conventions

- **Logging**: Napier only. Never `System.out`, `println`, or `Log.d`.
- **UUIDs**: `kotlin.uuid.Uuid` with `Uuid.random()`, not Java's UUID.
- **Dates**: `kotlin.time.Instant` for points in time; `kotlinx.datetime` for calendar types such as
  `LocalDate` and `TimeZone`.
- **Serialization**: `kotlinx.serialization`.
- **DI**: Constructor injection with Koin.
- **State**: Sealed classes/interfaces for UI state.
- **Error handling**: try-catch with Napier. Prefer nullable returns over exceptions.
- **Imports**: `kotlin.*` > `androidx.*`/`kotlinx.*` > `app.logdate.*`. No wildcards.

## Home workspace visual contract

Home destinations and their immediate details compose independently responsive panels. Use
`WorkspaceScaffold`, `AdaptiveWorkspaceLayout`, `WorkspacePanel`, `PanelHeader`, `PanelGroup`,
`WorkspaceSupportingSheet`, and `WorkspacePlaybackLayout` from `client/ui/.../workspace`.
Surface tokens belong to `client/theme/WorkspaceTokens.kt`.

| Meaning                          | Token                                   |
| -------------------------------- | --------------------------------------- |
| Workspace canvas/navigation      | surfaceContainer                        |
| Working panel                    | surface/onSurface                       |
| Subordinate meaningful group     | surfaceContainerLow                     |
| Raised control/transient surface | surfaceContainerHigh                    |
| Selected item                    | secondaryContainer/onSecondaryContainer |

The shell owns destination identity, navigation, global status, system insets, and contextual creation.
Composition owns fit, ordering, hinges translated into content coordinates, and panel placement.
Panels own surface, placement-aware corners, framing, and measured local bounds. Features own
content/actions/state and must respond to panel bounds, never global window classes or hinge splits.
Headers inherit their panel. Focus does not recolor a whole panel. Use 16dp framing/gutters,
24dp sections, 8dp related elements, and 12dp groups through existing `Spacing` tokens.
Where the bottom navigation bar shows, panels have no outer gutter: they run to the sides of the screen, beside any
cutout, and down to the bar, so rounded corners never cut into their content. Gutters stay between panels.
Journal covers keep `AspectRatios.JOURNAL_COVER` at every size. Shrink a cover or shorten its words to fit; never stretch or squash it.
Do not wrap a whole Home route/navigation shell in another panel or add a competing destination app bar.
Extend the shared primitive for new visual behavior; narrowly document reviewed exceptions in
`config/workspace/home-allowlist.txt`. Register new route/panel roots in `home-roots.txt`.

The shared workspace is the only Home presentation: no flag or composition local selects an
alternative, so feature code renders panels directly and never branches on a presentation switch.
Presentation never changes data or recording settings. Run `checkHomeWorkspaceContract` for
relevant changes.

UI acceptance requires inspecting populated renders at matching phone/tablet sizes and a consolidated
comparison sheet, plus compact phone, landscape, book/tabletop, dark/dynamic colors, RTL, 200% text,
and reduced motion. Empty media fixtures or successful render tasks with reported render errors are
not acceptance. Native Google Maps must be verified on an emulator/Managed Device; deterministic
preview geometry proves layout only. Required map attribution must remain visible above supporting content.

WorkspaceRouteFrame supplies shared safe insets and adaptive placement for direct links and nested immediate details. Inside WorkspaceScaffold it is a pass-through; route decorators must not create a second host. LocalWorkspaceHosted indicates actual ownership, separately from feature enablement.

An opened day, journal or other activity outside Home is one panel from `ActivityRouteFrame`. On phones its surface
fills the screen behind the status bar and the gesture bar, and its content stays clear of both. A panel whose content
scrolls passes `scrollsBehindGestureBar` and adds `LocalWorkspaceBottomInset` to its list's bottom padding. On windows
wider than the panel's maximum it sits in the middle. Home's own bounded collections stay at the leading edge.

Workspace search uses `WorkspaceAppBar` and `WorkspaceSearchBar` outside the panels. Search aligns with the leading content edge on phones and wider workspaces; the account action stays at the trailing edge. Navigation and the accessible pane title identify the destination without a competing header label. The default search action opens the existing unified search route. Collection filters remain panel content; never add another destination search bar inside a collection or viewer. Omit redundant headings such as “Your days,” “Your latest story,” and “Previous stories”; retain meaningful dates and individual story titles.

Use `WorkspaceSearchScope` for a bounded contextual search in the single shared header (Your places),
and release it on disposal; do not introduce a second panel field. Default search opens unified search.
Keep search and account actions on one app-bar row, including compact screens and large text.
On phones, where navigation is the short bar, the shell hides the app bar and navigation bar while
the destination's content scrolls into itself and shows them again on any scroll back, at the top,
or on a new destination (`WorkspaceChromeScroll`). Rails and wide layouts keep their chrome in place,
and so does a phone with a screen reader on. `WorkspaceChromeScroll` covers Home's two bars only. Bars on
other screens decide for themselves when to show.
Use `WorkspaceSectionSwitch` as a compact selector in the supporting panel header. Use the shared
`WorkspaceSupportingSheet` header/actions slots; never put day/place modes in a separate row above
the map or stretch them into full-width tabs. The Home destination label is Places; preserve its
existing location-history route keys. `PanelContainment.Collection` supplies measured panel bounds without painting
another surface behind already contained objects. Retain a working surface for Locations > Your day,
for reading, for the Journals collection, and for the panel or sheet over a phone's map. On phones a map fills the screen
behind the app bar and status bar (`WorkspaceBackdrop`), and the supporting panel sits over it; keep controls on the map clear
with `clearOfSupportingOverlap`. Rails and wide layouts keep the map in its own panel. `workspaceControlBackdrop` paints a raised sticky-control background only while
content overlaps it. Expanded navigation uses the expanded wide navigation rail from 1200dp in standard posture;
intermediate widths use the rail, phones use the short navigation bar (icons beside labels in tabletop posture
and in landscape, where height is under 480dp), and book posture retains compact navigation. Standalone Timeline uses `PanelConstraints.ReadingCollection` (560dp maximum);
beside an opened day it uses the shared browse constraints. Composition must enforce panel maxima
instead of leaving an oversized empty surface around bounded content, except that each half of a
vertical hinge is filled so neither the navigation nor the fold has a gap beside it.

Use `WorkspaceAccountAction` for the shared account target and quiet status marker. Backup status,
recovery actions, streak, and settings belong to its on-demand menu. Do not add separate streak/sync
buttons or permanent backup banners to the shared header. Visual/supporting composition must fit
both minimum widths and a useful dominant visual area; medium portrait should use the transforming
supporting sheet rather than forcing two narrow columns. Grid/media sizes respond to panel-local
bounds. Preserve each destination's established browsing and playback interactions while migrating framing.

## Compose visibility contract

UI never appears, disappears, or swaps on a single frame. A bare `if`, `when`, or `?.let` that emits UI is
banned in every client and app source set; `checkComposeVisibilityContract` fails CI on it. Use `Presence`
(show/hide, or show while a value exists) and `ContentSwap` (replace) from `client/ui/.../motion`, and
`PresenceArrangement.spacedBy` in a spaced row or column that holds them. Dialogs, sheets, and popups keep
plain branches because their window animates itself. `@StaticBranch(reason)` is only for inputs that cannot
change on screen, and `config/compose/static-branch-budget.txt` caps it. Read
[Compose visibility](docs/reference/standards/compose-visibility.md) before adding UI state.

## Accessibility contract

Everyone can use every feature with a screen reader, a switch, a keyboard, or 200% text. Build with the
shared pieces, which already get it right, instead of raw Material or Foundation:

| Need                         | Use                                                                       |
| ---------------------------- | ------------------------------------------------------------------------- |
| Tappable row, card, picture  | `Modifier.clickableButton`; `buttonRole` on a Material `onClick` surface  |
| Screen, dialog, section title | `Modifier.headingText`, or `AppBarTitle` in an app bar                    |
| Checkbox with its label      | `LabeledCheckbox`                                                         |
| Spinner with no words beside it | `Modifier.loadingDescription`                                          |
| Link in text                 | `TextLink`                                                                |
| Slider                       | `Modifier.sliderValue`; `PlaybackSlider` for videos                       |
| Recording                    | `SoundScrubber`, `PlayPauseButton`, `formatPlaybackTime`                  |
| Photo or video               | `mediaDescription`, with the person's `altText` before the caption        |
| Handwriting                  | `handwritingDescription`                                                  |
| Text on a color you computed | `readableInkOn` or `readableOn` (4.5:1)                                   |
| Controls that hide           | `AutoHidingControls`, which stays put while a screen reader is on         |
| Watch prompts that time out  | `TimeToAct`                                                               |

Repeated controls name what they act on ("Remove lake from recent searches"). Touch areas are at least
48dp. Give text room with `heightIn`, never a fixed `height`. Every drag has a button or custom action
that does the same. `scripts/check_accessibility_contract.py` fails CI on unlabeled taps, checkboxes, and
sliders.

## Audio UI contract

An audio note can hold a voice, music, rain, or a whole room, and it may have no words. Call it an audio note, never a
voice note, and never tell someone that a recording has nothing in it because nobody spoke. Every screen that records
or plays one uses the shared waveform, play button, time format, and theme colors from `client/ui`. Never draw another
waveform or give a recording its own palette. `scripts/check_audio_ui_contract.py` fails CI on it. The pieces are listed
in [Audio presentation](docs/reference/architecture/audio-presentation.md#shared-pieces).

## Persistent state budgets

Background work that rewrites an ever-growing file freezes the app: sync diagnostics once grew to
10 MB and were re-encoded on every event until Android killed LogDate for running out of memory.

- Bound every persisted history, log, queue, or cache by count and by bytes, and trim the oldest.
- Encode a bounded store once per change; never re-encode it in a loop to find a size that fits.
- Keep records that scale with the library (one per entry, photo, place, or upload) in Room, not in
  the shared preferences DataStore. Small per-item sync values can use `SyncRecordStorage` (the
  `SyncRecords` Koin qualifier); add their key prefix to its `LEGACY_PREFIXES` if older builds wrote
  them to preferences. DataStore copies and rewrites the whole file on every edit, and
  `PreferenceBudget` logs a `StorageBudget` warning past 1,000 keys or a 64 KiB value.
- Register each store that persists a collection in `config/persistence/bounded-stores.txt` with
  its bound. `scripts/check_persistence_budgets.py` fails CI on unregistered or stale entries.

## Database queries

`python3 -B scripts/check_sqlite_queries.py` fails CI when a Room query does more work as its table
grows but returns no more rows. Fix the query, or add an index in a migration. When a query has to
read everything, list it in `scripts/check_sqlite_queries.txt` with the reason.

- Run it after changing a DAO, an entity's indexes, or the search tables.
- An update trigger names the columns it uses, in `UPDATE OF` and in its `WHEN`. Sync stamps rows
  often, and a trigger without them runs on every stamp.
- Do not run `ANALYZE` or `PRAGMA optimize`. Statistics taken while a table is nearly empty make
  SQLite read whole tables later.

## Visual media contract

Every photo and video has exactly two modes, and no others: **Framed** (a print: paper borders the
picture and the caption sits on the paper under it) and **Edge to edge** (the picture fills the frame
and the caption is laid over its bottom edge on a shade). Never put an edge-to-edge caption below the
media, and never invent a third layout such as a card with a caption row. Draw editor media through
`MediaFrame` (`client/feature/editor/.../ui/common/MediaFrame.kt`), whose `MediaFrameTest` checks
both modes, and take its colors from the theme's `mediaPaper`, `onMediaPaper`, `mediaScrim` and
`onMediaScrim` tokens.

## Settings UI contract

Before changing settings UI, read [Settings UI composition](docs/reference/standards/settings-ui.md)
and compare the main Settings page's existing composition. Emit individual rows directly inside
`SettingsSection`; a `Column` around multiple rows suppresses the container's automatic gaps.
Use functional wrappers (`SettingsNavigationItem`, `ToggleSettingsItem`, `SettingsChoiceItem`,
`LinkedToggleSettingsItem`, `SimpleSettingsItem`) before their shared `SettingsRow` base.
Only `SettingsRow` implements Material 3 `ListItem` for settings; supporting text inherits its
`bodyMedium` role. Use theme tokens. Extend shared state fixtures and inspect
matching renders, including visible platform-specific rows, before accepting screenshot references.
Run `:client:feature:core:checkSettingsUiContract` for settings changes.
