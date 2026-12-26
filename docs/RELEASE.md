# Release and recovery

This is the overview of how each part of LogDate reaches users and how to back a release out. Each
section names the candidate and production path, and links the detailed reference that maintainers
follow. Every release starts from `main`: a change ships only after its pull request is merged and
CI passes.

The Play and App Store publishing paths stay off until a maintainer enables each one with a
repository variable, so `main` stays shippable before signing keys and store access exist. `./run setup production` creates the
secrets, environments, and variables these paths need; [Release secrets](runbook/release-secrets.md)
and [Staging and production configuration](runbook/staging-production-configuration.md) are the
operating contracts.

## Release paths

| Part                      | Candidate                   | Production                                         | Trigger for production                                           |
| ------------------------- | --------------------------- | -------------------------------------------------- | ---------------------------------------------------------------- |
| Server                    | Self-hosted bundle, locally | Self-hosted bundle on one machine                  | Running `deploy.sh` on that machine                              |
| Android phone and Wear OS | Play internal testing track | Play production, in stages                         | Manual workflow run naming a tested `android-v*` tag             |
| iOS                       | TestFlight internal build   | App Store review                                   | `ios-v*` tag, after approval in the `ios-production` environment |
| AT Protocol libraries     | Local publication           | GitHub Packages, and Maven Central when configured | `atproto-v*` tag                                                 |
| Desktop                   | Local packages only         | Not published                                      | None                                                             |

### Server

The server releases through the [self-hosted bundle](../infra/selfhost/README.md), because Google
Cloud billing is off and Cloud Run cannot serve `cloud.logdate.app` without it. On the host, run
`./backup.sh`, update the checkout to a commit on `main` that passed CI, and run `./deploy.sh`. The
script builds the server image, restarts the server, and waits until the health check reaches the
database. The server applies database migrations as it starts and is unavailable for a few seconds.

The bundle has no staging environment. Before a risky change, run the bundle on another machine with
its own secrets and an empty database.

The Cloud Run workflows remain so that the server can move back. To use them, restore billing on the
staging and production Google Cloud projects and set the repository variable
`LOGDATE_CLOUD_RUN_DEPLOY_ENABLED` to `true`. The server then deploys to staging after CI passes on
`main`, and production deploys from a `server-v*` tag on a commit that already deployed to staging.
[Staging and production configuration](runbook/staging-production-configuration.md) is the contract
for both environments and lists the
[pre-release checks](runbook/staging-production-configuration.md#pre-release-checks).

### Android phone and Wear OS

The phone and watch apps share one Play listing. A maintainer runs **Publish Android to Play** with
the `internal` stage from `main` to put a signed release bundle on the internal testing track; this
is the release candidate. Production never rebuilds: after the candidate passes the
[Android acceptance journeys](#android-acceptance-journeys), the maintainer tags
the tested commit `android-v<major>.<minor>.<patch>` and promotes that exact Play version code
through the `start-5`, `advance-25`, and `complete-100` stages, reviewing crash, ANR, backup,
sign-in, and support signals for at least 24 hours at each stage.

[Google Play publishing](reference/google-play-publishing.md) covers the workflow, versioning, and
Wear OS details. `./run build:wear:release` builds the Wear OS release bundle locally. For a
development install on a physical watch, see the
[Wear OS README](../app/wear/README.md#installing-on-a-physical-watch).

### iOS

Each push to `main` uploads a TestFlight internal build. An `ios-v*` tag re-archives the app from
source, because App Store Connect cannot promote a TestFlight build, and submits it for App Store
review once a reviewer approves the `ios-production` environment. See
[iOS App Store publishing](reference/ios-publishing.md).

### AT Protocol libraries

An `atproto-v*` tag publishes the standalone AT Protocol libraries to GitHub Packages, and to Maven
Central when its signing secrets are configured. See [ATProto publishing](reference/atproto-publishing.md).

### Desktop

No workflow publishes the desktop app. `./run build:desktop` packages the app for the current
operating system, and each platform's installer has its own Gradle task, run from the repository root:

| Platform | Task                                     | Output |
| -------- | ---------------------------------------- | ------ |
| macOS    | `./gradlew :app:compose-main:packageDmg` | `.dmg` |
| Linux    | `./gradlew :app:compose-main:packageDeb` | `.deb` |
| Windows  | `./gradlew :app:compose-main:packageMsi` | `.msi` |

The packaged macOS app uses the bundle identifier `studio.hypertext.apps.logdate`, the same one as
LogDate on iOS and the native Apple app, which are alternative implementations of one app. Read
[Apple identity and data continuity](reference/ios-build-setup.md#provider-registration-and-existing-installations)
before replacing an existing installation or configuring signed distribution. These packages are
local verification artifacts until a signed desktop release path exists.

## Acceptance prerequisites

A release candidate is accepted only when all of these hold:

- The commit is on `main`, its pull request was merged with a rebase, and CI passed for it.
- The candidate was observed working in its candidate environment, not only built: a local copy of the
  self-hosted bundle for the server, the Play internal track for Android, and TestFlight for iOS.
- For Android, every [acceptance journey](#android-acceptance-journeys) was observed on the
  installed Play internal artifact for that exact version code, with no open data-loss or
  release-blocking defect, and internal crash and backup signals are stable.
- The platform's pre-release checks pass, and for Play and the App Store, the publishing path's
  repository variable is enabled.

A successful upload, build, or health check alone does not accept a release.

### Android acceptance journeys

Record the tested commit, Play version code, device or emulator, result, and evidence link for each
journey. Run them on the installed internal Play artifact; a journey that was not observed blocks
promotion.

**Android release acceptance** runs the automated part. Dispatch it from the published commit with
the internal version code: it runs the instrumented tests that each journey maps to in
[`android-release-journeys.json`](../tests/e2e/android-release-journeys.json) on a Gradle Managed
Device, checks that the Play signing certificate for that version code is listed in the
`logdate.app` Digital Asset Links, and uploads the record as the `android-acceptance-record`
artifact. A journey counts as observed only when nothing failed and each mapped class passed at
least one test; a class whose every test skipped leaves it incomplete. Tests that need a host
harness or a server stay in the lanes the manifest names, such as Native Android restore acceptance.
The record covers the debug build of the same commit, so the installed-artifact and physical-device
checks below still need their own evidence.

The merge queue runs the journeys marked `"queue": true` in the manifest, and a change that breaks one
can't merge. Mark another journey once it passes reliably; each one adds an emulator job to every merge.

- **First use.** A fresh offline install opens the production editor, and a saved entry appears on
  Home after a restart. An interrupted edit resumes a durable draft. No account is needed.
- **Every screen.** Each registered destination, opened cold, shows content or its loading,
  not-found or error state within 3 seconds and does not crash. A destination with no smoke case
  fails the run.
- **Journal media.** Text, audio, photo, and video entries can be created, reopened, edited, deleted,
  exported, and restored. Missing media and a denied permission show a recoverable error.
- **Photo import.** The import is offered after the first entry. Only the selected photos become
  dated entries with managed media copies, and a retry does not duplicate completed entries.
- **Library.** Media from entries appears with working search, detail, empty, loading, and retry
  states.
- **Weekly Rewind.** A sparse, a normal, and a media-heavy week each generate on the device. Every
  cited item exists, every emitted panel renders, refreshing works after a failure, and reduced
  motion is respected.
- **Cloud identity and sync.** Local use works while signed out. On two clean emulators the same
  identity signs in, syncs every entry type and its media, retries work done offline, and resolves
  conflicts without silently replacing data. Content from a different identity is rejected.
- **Backup and restore.** Backup state and failures are visible. A new emulator restores every entry
  type and its managed media. Quota and authentication failures are recoverable.
- **Quiet Save.** The scenarios in [Quiet Save](features/quiet-save.md) work on the installed
  candidate.
- **Release artifact.** The Play App Signing certificate matches the Digital Asset Links document,
  passkey sign-in completes, and authenticated production Cloud behavior works. The version code
  tested is the one promoted.
- **Public trust.** Accessibility, screenshots, privacy and deletion behavior, data declarations,
  the support contact, crash and ANR reporting, and backup operations match the shipped behavior.
- **Physical device.** A maintainer repeats the first-use, media, Cloud, restore, and Rewind
  journeys on at least one supported phone. Automated runs use emulators and Gradle Managed Devices
  only.

Before a candidate is promoted, also run the affected multiplatform tests,
`:integration:server-client-e2e:test`, `ktlintCheck`, an Android assembly, screenshot validation,
and `:app:android-main:smokeDevicesGroupDebugAndroidTest` on a Gradle Managed Device. A failure
caused by the environment stays unresolved until the check passes in CI or another valid
environment.

## Recovery

### Server

To back out a release, check out the previous commit on the host and run `./deploy.sh` again. This
does not undo database migrations or the data the newer version wrote, so the previous version must
still work with the migrated schema. If it does not, fix the problem on `main` and deploy that commit.

If the data itself is damaged, restore the backup made before the release by following
[Backups](../infra/selfhost/README.md#backups). Anything saved after that backup is lost.

On Cloud Run, the deploy workflow moves traffic back to the previous revision when a step after the
traffic switch fails. To back out a Cloud Run release that already succeeded, move the traffic back:

```bash
gcloud run revisions list --service logdate-server --project logdate --region us-central1
gcloud run services update-traffic logdate-server --project logdate --region us-central1 \
  --to-revisions <previous-revision>=100
```

### Android phone and Wear OS

Play cannot reinstall an older version code. To stop a bad release, run **Publish Android to Play**
with `halt` and the same tag and version code: new installations stop, while devices that already
updated keep the release. Record the incident and the recovery decision, then either resume the
same release with `resume-5` or `resume-25`, or ship a fix as a new internal candidate with a new
acceptance pass, version code, and tag.

### iOS

A build waiting for review can be withdrawn in App Store Connect. A released build cannot be rolled
back; ship a fixed build with a higher version through a new `ios-v*` tag.

### AT Protocol libraries

Published versions are immutable. Fix a bad release by publishing a new patch version.

## Abort conditions

- **Server:** stop if the backup fails. If `deploy.sh` reports that the server did not become
  healthy, back out with the steps under [Recovery](#server-1).
- **Android:** halt promotion on a data-loss, restore, sign-in, or material stability regression,
  and record the stop decision and recovery action before resuming.
- **iOS:** withhold `ios-production` approval, or withdraw the submission, when the TestFlight build
  for that commit shows the same kinds of regression.
