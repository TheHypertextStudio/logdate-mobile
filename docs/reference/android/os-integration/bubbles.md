# Bubbles

Status: the entry bubble is on by default, behind `RECORDING_BUBBLE`, and verified on Android 16
and 17 emulators. App Bubble readiness
ships without a flag and is verified on Android 17.

## What it is

A bubble is an app window that floats above other apps. It can be collapsed to an icon at the screen
edge and expanded into a small window. Android has two kinds:

| Kind                    | Who starts it                                                            | What it shows                             | Android version |
| ----------------------- | ------------------------------------------------------------------------ | ----------------------------------------- | --------------- |
| **App Bubble**          | The person, by long-pressing the app's launcher icon and choosing Bubble | The whole app, in a small floating window | Android 17      |
| **Notification bubble** | The app, by attaching `BubbleMetadata` to a notification                 | One activity the app chooses              | Android 11+     |

On large screens, Android 17 also adds a **Bubble Bar** to the taskbar, where bubbles collect and can
be switched between.

LogDate uses both kinds:

- **App Bubble readiness.** Because people can bubble any app, Home and the editor must work in a
  bubble-sized window, and resizing must not restart them.
- **The entry bubble.** An entry in progress floats over other apps in its own window, in whatever
  mode it is in: writing, voice (the recording keeps going), photo or video.

## What the person sees

- **Bubbling LogDate:** the timeline and the editor fit in the bubble. Nothing important is clipped,
  and controls stay reachable.
- **Floating an entry:** **Float** in the entry's options menu, or on the recording notification
  while recording, moves the entry in progress into a bubble. The same entry continues there, with
  everything already in it, and the main app's copy closes. The bubble is the whole entry in a small
  window: write, record, take a photo or video, and switch with the dock. Saving or leaving it closes
  the bubble. There is no launcher shortcut for it.

Captured on Android 17 emulators (`./run screenshots:os`):

| The Float action                                                                                                                             | The floating recorder                                                                                                                   | Collapsed, with the Live Update chip                                                                                                         |
| -------------------------------------------------------------------------------------------------------------------------------------------- | --------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------- |
| ![The recording notification with Pause, Float, and Stop](../../../screenshots/android-os-integration/bubbles/float-action--phone-api37.png) | ![The recorder bubble expanded over the editor](../../../screenshots/android-os-integration/bubbles/recorder-expanded--phone-api37.png) | ![The recorder bubble collapsed at the screen edge](../../../screenshots/android-os-integration/bubbles/recorder-collapsed--phone-api37.png) |

| LogDate as an App Bubble                                                                                                     | The recorder in the tablet Bubble Bar                                                                                                                |
| ---------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------- |
| ![LogDate Home in an Android 17 App Bubble](../../../screenshots/android-os-integration/bubbles/app-bubble--phone-api37.png) | ![The recorder bubble open from the Bubble Bar on a tablet](../../../screenshots/android-os-integration/bubbles/recorder-expanded--tablet-api37.png) |

The captures above predate the entry bubble, which now shows the entry itself; re-record them with
`./run screenshots:os`.

## How it works

### App Bubble readiness

- `configChanges` on `MainActivity` and `EditorActivity` covers screen size, smallest screen size,
  screen layout, orientation, and density. Resizing a bubble then recomposes the UI instead of
  recreating the activity, so scroll position and in-progress text survive.
- Layouts are checked at bubble sizes, about 360×480dp and 320×400dp. The `Bubble` configuration in
  `@OsIntegrationPreviewMatrix` renders every OS-integration scene at that size.

### The entry bubble

A notification bubble must belong to a **conversation**: a notification with `MessagingStyle`, linked
to a long-lived sharing shortcut with a `Person`. An entry is not a conversation, so the design works
within that rule:

1. **One window for entries.** `NewEntryBubbleActivity` is the new-entry flow's own entry point,
   separate from `MainActivity` and the multi-window `EditorActivity`. It hosts `NewEntryFlow` with
   the draft the bubble intent names (`EXTRA_BUBBLE_DRAFT_ID`), or an empty entry in the mode it
   names (`EXTRA_BUBBLE_LAUNCH_MODE`). It is declared with `android:allowEmbedded="true"`,
   `android:resizeableActivity="true"`, and `android:documentLaunchMode="always"`, which bubbles
   require, and closes the bubble on Back or save.
2. **Floating.** `NewEntryBubbleNotifier` (app/compose-main androidMain, `client/bubble/`) is the
   app's `EntryFloater` (editor `navigation/`). `MainActivity` provides it through
   `LocalEntryFloater` while `RECORDING_BUBBLE` is on, which shows **Float** in the entry options.
   Float saves the entry as a draft, then the notifier publishes a long-lived "New entry" shortcut
   with a `Person` and posts a `MessagingStyle` notification whose `BubbleMetadata` opens that draft,
   with `setAutoExpandBubble(true)` and `setSuppressNotification(true)`. Closing the bubble removes
   the notification and the shortcut, so nothing stays in the launcher.
3. **One copy of the entry.** The notifier announces each floated draft on `EntryFloater.floated`;
   an editor showing that draft leaves without asking, so the entry is never open in two places.
4. **Recordings.** The recording notification's Float action sends a broadcast to
   `FloatRecorderReceiver`, which floats the recording's draft. The recording service keeps running
   while the editor changes windows, and the bubble's editor reattaches to it
   (`AudioViewModel.attachToRecording`).

The recording keeps its own foreground-service notification. That notification is a
[Live Update](live-updates.md), and a Live Update cannot use `MessagingStyle`, which is why the bubble
needs a notification of its own.

The Float action on the recording notification lives in the media module, which cannot depend on
the app. It reads `RecordingBubbleSwitch` (client/notifications) to decide whether to show the
action, and sends the broadcast by class name. The app binds `FlagRecordingBubbleSwitch`, which
follows the flag.

Where the person has not allowed bubbles, Android shows the same notification in the shade as a
conversation, with the system's bubble button. Where LogDate's notifications are off, the entry opens
in the same window as a regular one instead. The bubble's notification uses its own channel,
"Floating entries", which allows bubbles.

### Spike result

Ship as designed. On the Android 16 and Android 17 phone emulators, Float turns the recorder into a
bubble that opens by itself; on the Android 17 tablet it lands in the Bubble Bar and opens from
there. The captures above come from `OsSurfaceScreenshotsTest#recordingBubble`, which allows bubbles
for LogDate first (`cmd notification set_bubbles`), as a person would in settings.

## Flag and rollout

- App Bubble readiness: no flag.
- Entry bubble: `RECORDING_BUBBLE`, on by default. `NewEntryBubbleActivity` and
  `FloatRecorderReceiver` are declared disabled and enabled by `PlatformComponentToggler` while the
  flag is on. Turning it off in Settings > Advanced > Developer tools > Feature previews removes
  Float from the entry options and the recording notification.

## Privacy

The bubble shows only the entry that was floated, the same content the editor showed. It never shows
other entries. A collapsed bubble shows only the new-entry icon, and bubbles do not appear on the
lock screen.

## Telling a bubble from any other window

Android 17 has one public way for an activity to learn it is in a bubble, `Activity.isLaunchedFromBubble()`, and it only covers bubbles the app opens itself. Measured on the Android 17 phone and tablet emulators:

| Bubble                                                                                  | Phone                      | Tablet                     | `isLaunchedFromBubble()` |
| --------------------------------------------------------------------------------------- | -------------------------- | -------------------------- | ------------------------ |
| An entry, opened by LogDate through a notification (measured with the earlier recorder) | 395 × 480 dp, multi-window | 412 × 668 dp, multi-window | true                     |
| The whole app, bubbled by the person from the launcher                                  | 395 × 718 dp, multi-window | 412 × 650 dp, multi-window | false                    |

So a screen LogDate opens as a bubble can lay itself out for a bubble with certainty. A launcher bubble of the whole app looks to `MainActivity` like any compact multi-window window, split screen included, so Home can respond only to the window it is given. `OsSurfaceScreenshotsTest#appBubble` and `#recordingBubble` record these facts each run in `bubbles/app-bubble-window--*.txt` and `bubbles/recorder-window--*.txt`.

## How to test

- `FloatEntryTest` (editor, desktop) covers Float saving the entry and handing its draft over, and
  an editor leaving when its draft floats from elsewhere.
- `NewEntryBubbleNotifierTest` (app, host test) covers the bubble intent, draft and mode, the
  regular-window fallback, and removing the bubble and its shortcut.
- `PlatformComponentTogglerTest` covers enabling the bubble components with the flag.
- On an API 37 emulator, long-press the LogDate icon and choose Bubble.

## Updating screenshots

- The real bubbles and the Bubble Bar are Lane 2 captures, recorded with `./run screenshots:os`.
  They land in `docs/screenshots/android-os-integration/bubbles/`.
