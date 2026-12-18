# Development

This guide takes you from a fresh clone to a running LogDate app and server, and lists the
commands that build and test them. Every command goes through `./run`, which wraps Gradle,
Docker, and the helper scripts; `./run help` lists all of them. Deeper references are linked from
each section.

## Developer mode

In About LogDate, tap the app version seven times to reveal Developer Tools and Labs.
This choice is saved on this installation and survives app restarts. Choose **Hide developer mode**
on the same screen to hide both entries again, including after a restart. You can repeat the
seven-tap unlock later. Developer mode starts hidden on installations that have never enabled it.
Hiding the entries does not change diagnostic, location, or feature-preview preferences.

## Places beta

Enable **Places (beta)** in Settings to show Places in Home. The opt-in is saved across
app restarts and starts off. Turning it off returns an open Places view to Home and
removes Places links from the main navigation. Location recording, permission choices,
saved places and Rewind maps are unchanged. Developer mode is not required.

## People in Labs

People is turned off on every installation until someone turns it on in Labs. Labs offers the
People switch on Android only, and it is the only control that turns People on or off. To try
People on an Android emulator:

1. Open Settings, then About LogDate, and tap the app version seven times to turn on developer
   mode.
2. Open **Labs**, which now appears on the same screen.
3. Turn on **People**.

A People row then appears on the Settings overview, and a People category appears in the Settings
category list on layouts that show that list. Both open the People page, which leads to the
directory, the names waiting for review, and contact import. Names are found on the device in text
entries and voice note transcripts. A name is suggested only after it has at least two mentions,
and a suggested name joins the directory only when it is confirmed.

Turning People off in Labs removes the row and the category, and a People page that is opened
afterward closes at once. The directory, the suggestions and any imported contacts stay stored on
the device and are shown again when People is turned back on. The switch is saved on the
installation and survives app restarts, and hiding developer mode leaves it as it was.

## Toolchain

LogDate is a Kotlin Multiplatform project built with Gradle. Install these before setting up:

- **JDK 17 or newer** to launch the Gradle wrapper. The wrapper pins Gradle 9.4.1, and the Gradle
  daemon runs on JDK 21, which Gradle downloads by itself from the daemon JVM criteria in
  `gradle/gradle-daemon-jvm.properties`.
- **Android Studio** (latest stable) with the Android SDK, emulator, and platform tools (`adb`).
  On macOS, `brew install --cask android-platform-tools` installs `adb` on its own.
- **Docker and Docker Compose** for the local PostgreSQL the server uses.
- **Xcode**, only for iOS work.
- **Node.js and pnpm**, only for `./run lint:lexicons`, `./run lint:conformance` and
  `./run conformance:update`.

## Set up

One command prepares a fresh clone or worktree: tools, Git hooks, `local.properties`, Firebase
configuration, and test dependencies. It is safe to re-run at any time.

```bash
./run setup            # set up this machine
./run setup --check    # report what is missing without changing anything
```

[Project setup](reference/project-setup.md) explains every step, including the environment
setup (`./run setup staging` and `./run setup production`) that only release maintainers need.

### Configuration

No production credentials are needed for ordinary development. Configuration lives in files Git
ignores, and each setting is read from exactly one place:

- `local.properties` holds settings that Gradle reads while building the client. `./run setup`
  creates it with `sdk.dir`, the Android SDK location. Two optional properties are read from it:
  `logdate.googleMapsApiKey`, the Maps and Places key the Android app needs for maps (the
  `LOGDATE_GOOGLE_MAPS_API_KEY` environment variable and the `-Plogdate.googleMapsApiKey` Gradle
  property take precedence, in that order), and `logdate.metaAppId`, the Meta app id for sharing.
  Server settings placed in this file have no effect.
- `.env` holds settings for processes that `./run` starts. `./run` first sources
  [`docs/environment/.env.example`](environment/.env.example) and then `.env`, exporting everything,
  so a value in `.env` wins. Copy the example to `.env` and change what you need. The server reads
  `DATABASE_URL`, `DATABASE_USER` and `DATABASE_PASSWORD` from its process environment,
  so start it with `./run server`. The example's values match the PostgreSQL container that
  `./run start` creates, on port 15432 with the user and password `logdate`. Those container
  settings are fixed in `docker-compose.yml` and do not follow `.env`. [Server environment variables](../server/docs/environment-variables.md) lists every server
  setting and its default.
- `OPENAI_API_KEY` enables the cloud features in the intelligence module. The server also reads it
  from its environment for cloud transcription, which stays disabled while it is unset, so a server
  started with `./run server` gets the placeholder described below. The app reads it from the
  process environment or a JVM system property at runtime, so for the desktop app export it before
  `./run desktop`. It is not read from `local.properties`, no build step packages it into an app, and
  iOS never reads it. Without a key the cloud features report that they are unavailable. The example
  file sets a placeholder value that `./run` exports; until you replace it in `.env`, requests reach
  OpenAI with the placeholder and fail as unauthorized.

## Run

Start the local services first, then run the part of LogDate you are working on.

### Start the development services

```bash
./run start     # PostgreSQL and dev tools in Docker
./run status    # show what is running
./run stop      # stop them; data is kept
```

### Run the server

```bash
./run server    # Ktor server on the local database
```

### Run the Android app

Run the Android app on an emulator or a test device. `./run android` installs on whatever device
`adb` selects, so name the target explicitly with `ANDROID_SERIAL`. Physical devices are allowed;
commands that erase app data are limited to emulators and devices listed in
`LOGDATE_TEST_DEVICE_SERIALS`. See "Android devices" in [AGENTS.md](../AGENTS.md).

```bash
adb devices                                  # find the emulator serial, such as emulator-5554
ANDROID_SERIAL=emulator-5554 ./run android   # install and open the debug build
ANDROID_SERIAL=emulator-5556 ./run run:wear  # the Wear OS app, on a Wear OS emulator
```

### Run the desktop app

```bash
./run desktop
```

## Build

Build only the targets you changed. The pre-push hook already compiles the Android app, so a full
build of every module is rarely needed.

```bash
./run build:android          # Android debug APK
./run build:wear             # Wear OS debug APK
./run build:desktop          # desktop package for this OS
./run build:server           # server JAR
./run build:server:docker    # server Docker image
```

Release builds (`./run build:android:release`, `./run build:wear:release`) need the signing setup
from `./run setup production`; see [Release and recovery](RELEASE.md).

## Test

Run the tests for the modules you changed, plus any suite whose contract your change touches. The
pre-push hook re-runs the tests for affected modules before code leaves your machine. It also
compiles their tests for iOS and Wasm, because Kotlin/Native and Kotlin/Wasm reject some code that
the JVM compiler accepts, such as a comma in a backticked test name.

```bash
./gradlew :client:feature:timeline:test :client:repository:test   # tests for the modules you changed
./run test:server                                                 # server tests
./gradlew :integration:server-client-e2e:test                     # API and sync contract tests
./run test:screenshots                                            # Android, desktop, and Wear screenshot references
./run lint:check                                                  # ktlint
./run lint:complexity                                             # detekt size and unused-declaration rules
```

Instrumented Android tests run only on Gradle Managed Devices, described in [Devices](#devices).
Never run `connectedDebugAndroidTest`. `./run test` and `./run check` run every test and check in
the project; they take a long time and a lot of disk, so save them for changes to shared tooling or
configuration. The [testing guides](testing/introduction.md) explain each kind of test.

## Lint

Lint finds problems that compile and pass their tests anyway: formatting, oversized functions, and
dead code. Dead code is code no shipped app, server or published library ever runs, such as a local
variable nobody reads, a function nothing calls, a string no screen shows, or a dependency no module
imports. It still has to be read, compiled, tested and reviewed, so LogDate runs the Studio
[dead-code gate](https://github.com/TheHypertextStudio/product-standards/blob/main/docs/reference/android/dead-code.md)
and new dead code fails the check instead of piling up.

```bash
./run lint:check      # ktlint formatting
./run lint:deadcode   # every dead-code layer below
```

`./run lint:deadcode` runs these commands, and `./run check` runs them after the tests:

```bash
./gradlew detekt :app:android-main:lint :app:wear:lint buildHealth
searchdeadcode . --profile ci --unused-extras=false --write-only-dao=false --write-only-prefs=false
```

Every push runs part of this too: the pre-push check compiles with the compiler's checks, runs
detekt on the modules the push changes, and runs SearchDeadCode across the repository.

Each layer looks at the code from a different place, so each finds something the others miss:

- **The Kotlin compiler** fails every compilation, tests included, on unused local variables,
  assignments nothing reads, unused lambda parameters (rename them to `_`), and expressions whose
  value is thrown away. The `app.logdate.dead-code-gate` plugin in `build-logic` turns these on, so
  they fail `assembleDebug`, every test run and the pre-push hook, not only lint. The same plugin
  fails a compilation on every other warning too, such as a deprecated call or a missing opt-in.
  Migrate to the replacement API; when that would change behavior, put `@Suppress` on the smallest
  declaration with a comment that says why and what would let it go. Only the metadata
  compilations of shared iOS source sets, such as `compileIosMainKotlinMetadata`, still just warn.
- **detekt** reads one file at a time and reports unused imports, unused parameters, private
  classes, functions and properties nothing in the file uses, and redundant visibility modifiers
  outside explicit-API modules. Its rules are in `config/detekt/detekt.yml`. `VarCouldBeVal` is
  configured too, but it needs type resolution, which the plain `detekt` task doesn't have, so
  `var`s that are never reassigned are not checked yet.
- **Android Lint** reports Android resources and view IDs nothing references. Each app module lints
  its library modules too (`checkDependencies`), so a string declared in one module and shown by
  another counts as used. Lint cannot see Compose Multiplatform resources under `composeResources`.
- **The Dependency Analysis plugin** (`buildHealth`) reports dependencies a module declares but never
  uses, dependencies it uses without declaring, and dependencies declared on the wrong
  configuration. Its advice is in `build/reports/dependency-analysis/build-health-report.txt`.
- **SearchDeadCode** reads every Kotlin and Java file in the repository at once and follows calls
  between modules from the app's entry points. It reports public and internal declarations that
  nothing reaches, such as a screen nothing navigates to or a repository method only tests call, and
  sealed variants nothing creates. Code only tests use counts as dead: a test that proves unused code
  works is not a reason to keep it. `hypertext setup --repo . --apply` installs the pinned version.
  The three flags turn off its intent-extra, preference and DAO detectors, which report data that
  other apps read rather than declarations nothing reaches.

SearchDeadCode cannot see every caller. It does not parse Swift, Gradle scripts or reflection, and
it does not treat tests as entry points. When it reports a declaration that is in fact used, record
why, where a reviewer can read it:

1. A whole kind of caller it cannot see goes in `.deadcode.yml`: a class or top-level function in
   `entry_points`, or a directory in `exclude`, with a comment above it naming the caller. An entry
   point keeps everything it calls alive too, so use one for a composable that only screenshot tests
   render. SearchDeadCode 0.21.0 does not match a member function there.
2. A single declaration gets `@Suppress("unused")` with the reason on the same line, naming who uses
   it and why the tools cannot see that, for example
   `@Suppress("unused") // Kept: called from iosApp/iosApp/AppDelegate.swift`. Put it on the narrowest
   declaration; never suppress a whole file. SearchDeadCode 0.21.0 does not see that one-argument
   form on some declarations, such as a top-level `fun` or `object` with no other modifier or
   annotation, or some local variables. When it still reports a declaration you suppressed, write
   `@Suppress(names = ["unused"]) // Kept: ...` instead; it means the same thing to Kotlin and detekt.
   A suppressed declaration is only hidden from the report, not treated as a root, so what it calls
   needs its own suppression or an entry point.

Every finding fails the check, so dead code is deleted, or recorded as one of the cases above,
before it lands.

## Devices

LogDate follows the Studio
[device testing standard](https://github.com/TheHypertextStudio/product-standards/blob/main/docs/device-testing.md):
every automated device run uses a Gradle Managed Device declared in the root `build.gradle.kts`.
Gradle downloads the system image, creates the emulator, runs the tests, and removes it, so every
machine and CI lane tests the same devices. Never create an emulator by hand.

| Device                                                    | Role                                                    | Hardware profile    | API level |
| --------------------------------------------------------- | ------------------------------------------------------- | ------------------- | --------- |
| `oldestSupportedPhoneApi30`                               | Oldest supported phone (`minSdk`)                       | Pixel 2             | 30        |
| `phoneApi31`                                              | Behavior boundary: Android 12                           | Pixel 9 Pro         | 31        |
| `phoneApi33`                                              | Behavior boundary: Android 13                           | Pixel 9 Pro         | 33        |
| `phoneApi34`                                              | Behavior boundary: Android 14                           | Pixel 9 Pro         | 34        |
| `flagshipPhoneApi37`                                      | Target phone (`targetSdk`)                              | Pixel 9 Pro         | 37        |
| `foldableApi37`                                           | Foldable                                                | Pixel 9 Pro Fold    | 37        |
| `largeScreenTabletApi37`                                  | Tablet                                                  | Pixel Tablet        | 37        |
| `desktopApi34`                                            | Desktop windowing                                       | Medium Desktop      | 34        |
| `wearSmallRoundApi34` (`:app:wear`)                       | Watch                                                   | Wear OS Small Round | 34        |
| `restorePairApi34` (`:tools:native-restore-driver`)       | Native backup/restore source and destination shards     | Pixel 9 Pro         | 34        |
| `d2dPairApi34` (`:tools:native-restore-driver`)           | Google Play D2D transport source and destination shards | Pixel 9 Pro         | 34        |
| `restoreCallbackApi36_1` (`:tools:native-restore-driver`) | Modern full-restore callback contract                   | Pixel 9 Pro         | 36.1      |

Native transfer acceptance runs through
[`managed-native-restore-acceptance.py`](../tests/e2e/managed-native-restore-acceptance.py).
It pins the app/probe APKs and requires two concurrent Gradle-owned shards with matching
run-generation receipts. Use the [driver instructions](../tools/native-restore-driver/README.md)
for the native transfer, widget, media, and permission scenarios. A standalone emulator or a passing
waiting driver does not verify those journeys. The modern callback uses its separate managed-device
entrypoint and checks the full SDK version, including the minor version.

The phone behavior-boundary devices exist because LogDate's code branches on Android 12, 13, and
14 behavior. When a minimum-SDK raise or a code change removes such a branch, remove its device too.

| Group                           | Devices                                                        | Run it when                                          |
| ------------------------------- | -------------------------------------------------------------- | ---------------------------------------------------- |
| `smokeDevices`                  | Target phone, tablet                                           | Any change to Android UI                             |
| `deviceMatrix`                  | Oldest phone, target phone, foldable, tablet, desktop          | Before a release, and when adaptive behavior changes |
| `apiMatrix`                     | Oldest phone, the three behavior-boundary phones, target phone | When platform-version branches change                |
| `phoneDevices`, `tabletDevices` | Phones only, tablet only                                       | Focused runs                                         |
| `wearDevices` (`:app:wear`)     | Watch                                                          | Any change to the Wear app                           |

```bash
./gradlew :app:android-main:smokeDevicesGroupDebugAndroidTest          # a group
./gradlew :app:android-main:foldableApi37DebugAndroidTest \
  -Plogdate.androidTestClass=app.logdate.client.DeepLinkResolverTest    # one device, one class
./gradlew :app:wear:wearDevicesGroupDebugAndroidTest                    # the watch
```

Two scenario profiles add their own devices, selected with `-Plogdate.managedDeviceProfile`:
`tabletOnly` (a single API 35 tablet) and `recoveryAcceptance` (three API 35 tablets for the
backup and restore journey). Managed-device state is build output; clear it with
`./gradlew cleanManagedDevices` once no session is running managed-device tests.

**Known blocker:** on this Apple silicon host with emulator 37.2.12, API 36 and 37 16 KB-page images
(foldable and resizable profiles) stopped booting with hanging CPU threads, while the API 34 desktop
device boots and passes. Until that is resolved, report results from devices that cannot boot as
unverified, and never substitute another device.

## Inspect the first workflow

Passing tests do not show that the app works. After a change, check the first thing a new user
does:

1. Install the debug build on a managed device run, or on an emulator you start from a managed
   device, with `ANDROID_SERIAL=<emulator serial> ./run android`.
2. Open LogDate, finishing onboarding if it appears.
3. Write an entry with text, then add a photo or a voice recording, and save it.
4. Confirm the entry is on Home, then restart the app and confirm it is still there.

No account or network connection is needed for this workflow. UI changes have a stricter
acceptance bar, described in [AGENTS.md](../AGENTS.md): populated screenshots at phone and tablet
sizes, dark theme, right-to-left layout, and large text.

## Land a change

Every change reaches `main` through a pull request merged with a rebase. The
[Git guidelines](reference/standards/git-guidelines.md#branch-and-pull-request-workflow) describe
the branch, pull request, and merge steps.

### Places supporting-sheet interactions

Places uses the shared `WorkspaceSupportingSheet` for direct finger tracking, velocity-based settling,
content-scroll handoff and Back-to-peek. Its overlay anchors remain distinct at large text sizes;
short windows temporarily use the focused layout and restore the chosen extent when space returns.
Resizing preserves the mounted map and selected content, while explicit collapse/full-view choices persist.
The shared rail separates navigation targets by 8dp while retaining its bounded native widths.
All Home destinations continue to use the same shell search field; contextual Places search replaces
that field instead of adding a second search control.

Run `:client:ui:desktopTest` and `checkHomeWorkspaceContract` for these changes. Native interaction
and capture coverage is `:app:android-main:phoneApi34DebugAndroidTest
-Plogdate.androidTestClass=app.logdate.client.e2e.PlacesSheetGestureE2ETest`. It retains a bounded,
silent interaction video with an explicitly synthetic map viewport. Native map readiness fallback
coverage is `PlacesMapFallbackE2ETest`: cards fill the available area, filtering and place actions work,
and no standalone map error or unavailable map controls remain. Its phone 411x891, foldable-sized
720x960 and landscape-tablet 1280x800 captures use actual native unconfigured-map readiness and
production components with synthetic memories. The real map host remains composed for late ready
callbacks; recovery restores the requested sheet extent and existing selection. Card reading width
remains bounded without reserving an empty map pane.
Resized emulator windows do not certify physical hinges, production Activity system bars or native map tiles.
