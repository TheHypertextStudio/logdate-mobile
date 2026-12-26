# Audio presentation

How an audio note looks and behaves wherever LogDate shows one: the timeline, a day's detail, the editor and the
full-screen player. Read this before changing an audio card, the waveform, or the way a recording expands.

A recording is treated as an object with its own identity, not as a row in a media player. An audio note
can hold a voice, music, rain on a tent, or a whole room, so no screen may assume that it has words. Three ideas follow.
Each recording says what is in it before anyone plays it: its words when someone spoke, and the sounds in it when nobody did. Each
recording looks like itself, because its waveform is drawn from its own audio, in the colors of the person's theme. And the design is restrained: expanding a recording changes the size of its container and lets the content reflow. It does
not scale content, because scaling distorts text and waveforms, and it adds no decoration such as pulsing rings.

## Where the data for a card comes from

Every audio surface draws the recording's own amplitudes. `AudioContextProcessor` (in `:client:ui`) produces an
`AudioContext` for a recording URI: the amplitudes and the daylight period.

- **Amplitudes.** An `AmplitudeExtractor` decodes the audio and returns 300 `SoundSample`s by default. Each has a `level`,
  how loud it is from 0 to 1, and a `lift`, how far the sound is from its usual pitch, from -1 for low to 1 for
  high. The Android extractor emits partial snapshots while it decodes, so a long waveform fills in from
  the left; other platforms emit the finished list once. The result is cached by `WaveformStorage`, which keeps the packed
  floats (about 2.4 KB per recording) in a cache directory rather than in the database.
- **Pitch.** `PitchTracker` (in `:client:media`) hears the pitch of raw audio as a `HeardPitch`: the pitch of
  a voice, or how bright any other sound is. Birds and rain sit high, traffic and thunder low. `soundLifts` turns the pitches
  of a whole recording into its rise and fall, with one usual pitch for voices and another for everything else. When voices are less than a
  quarter of a recording, the beads follow the other sounds. The usual pitch isn't known until the recording has been read to the end, so
  partial snapshots are level and the beads move into place with the last one. A waveform cached before LogDate listened for
  pitch shows as it was until the recording has been read again. iOS doesn't listen for pitch yet, so its waveforms are level.
- **While recording,** the recorder reports loudness ten times a second, and live transcription, which hears the raw audio,
  reports the pitch as `currentPitch`. `LiveSoundLift` follows the speaker's usual pitch as it goes. Without live
  transcription the beads show loudness alone.
- **Extraction is lazy.** Nothing is computed when a recording is saved. The first card that shows a recording asks the
  processor, which loads the cache or decodes the file and then writes the cache. The first emission carries the daylight period
  and any cached amplitudes so the card paints immediately. Reading `WaveformStorage` directly gives an empty waveform for a
  recording that has not been shown yet, so cards always go through the processor.
- **The processor reaches the card through `LocalAudioContextProcessor`**, which `AudioPlaybackProvider` supplies. Cards read
  it from the composition rather than from Koin so that previews and screenshot tests, which have no Koin graph, still
  compose. Without a provider the waveform stays a flat line.

## Color comes from the theme

Audio surfaces take every color from `MaterialTheme.colorScheme`, so they follow dynamic color, dark mode and contrast
settings. Played beads use `primary`, the bead under the playhead `tertiary`, and the rest the surface's own content color at
reduced strength (`SoundWaveformDefaults.colors`). Cards sit on `surfaceContainerHigh`; the full-screen player, the finished
recording in the editor and Rewind's audio note use `primaryContainer`. Do not give a recording its own palette.

## Time of day

The full-screen player says when in the day a recording was made, next to its time.

`DaylightClassifier` (in `:client:awareness`) chooses the period. With coordinates it uses that day's sunrise, sunset and
solar noon, so a winter morning that is still dark at 8 a.m. is not called morning:

| Period      | When                                          |
| ----------- | --------------------------------------------- |
| Dawn        | Thirty minutes either side of sunrise         |
| Morning     | After dawn, until two hours before solar noon |
| Midday      | Two hours either side of solar noon           |
| Afternoon   | After midday, until one hour before sunset    |
| Golden hour | The last hour before sunset                   |
| Evening     | Sunset until two hours after                  |
| Night       | Everything else                               |

Without coordinates it falls back to fixed clock hours: 5 to 6 dawn, 7 to 10 morning, 11 to 13 midday, 14 to 16 afternoon,
17 to 18 golden hour, 19 to 21 evening, and night otherwise.

## The four presentation states

`AudioExpansionState` names four ways to present one recording, in two groups, and `AudioExpansionController` is the state
machine that moves between them.

- **Inline** states sit in the flow of the timeline or editor: `COLLAPSED` (the transcript excerpt with a compact waveform,
  a play button and the duration) and `SPATIAL_EXPANDED` (the full transcript, a taller waveform to move through, the
  time heard so far and the duration). They toggle in both directions.
- **Overlay** states sit above the content: `ELEVATED` (a floating card on a dimmed scrim) and `IMMERSIVE` (the full-screen
  player).

The controller remembers which inline state was showing, so dismissing an overlay returns there. With `expandOnPlayback`
(the default) a collapsed card expands when playback starts and collapses again when playback finishes. A long press moves
an inline state to `ELEVATED`, releasing or dismissing returns to the inline state, and the explicit full-screen action
moves any state to `IMMERSIVE`.

Where each state is rendered:

- **`MomentAudioCard`** is the card used in the timeline, a day's detail and location history. It draws one `AudioNoteCard`
  for both `COLLAPSED` and `SPATIAL_EXPANDED`, which grows in place instead of swapping layouts, driven only by playback through `expandOnPlayback`. The card body is deliberately not
  tappable, because the card sits inside a day that opens when tapped; a card that took that tap would leave a day whose only
  content is a recording with no way to open it.
- **`ImmersiveAudioScreen`** is the full-screen player, shown by the audio note viewer. On a phone on its side the
  controls sit beside the waveform. Controls auto-hide after four seconds of playback, a tap on the background toggles them, and starting to
  scrub shows them again. It rearranges itself for tabletop and book postures through the foldable layouts.
- **The editor's completed audio block** (`AudioBlockContent`) is its own component with a collapsed and an expanded layout
  rather than the expansion controller, because it also carries the caption, a delete action and a timed transcript that seeks the audio.

### Shared elements between states

Where a state change happens inside one composition, the waveform and the play and pause button are shared elements, so
they move between layouts instead of fading. In `AudioBlockContent` their keys are `waveform_<blockId>` and
`play_pause_button_<blockId>`, shared across an `AnimatedContent` that swaps the collapsed and expanded layouts. The block
uses the app-wide `SharedTransitionScope` when one is provided through `LocalSharedTransitionScope`, and creates its own
`SharedTransitionLayout` otherwise. A transition between inline and overlay states has to share a scope that encloses both,
which is why the scope is hoisted to the root rather than created inside a card. See
[Navigation motion](./navigation-motion.md) for the app-wide scope.

## Shared pieces

Build any screen that plays or records with these, all in `:client:ui`, so recordings look and behave the same everywhere.

| Need                                  | Use                                     |
| ------------------------------------- | --------------------------------------- |
| A waveform that only shows progress   | `SoundWaveform`                         |
| A waveform people can move through    | `SoundScrubber`                         |
| The sound of a recording in progress  | `LiveSoundWaveform`                     |
| Play and pause                        | `PlayPauseButton`, in one of three sizes |
| A length or position in time          | `formatPlaybackTime` (`0:42`, `1:02:03`) |
| Amplitudes for a recording            | `rememberWaveform`                      |
| A title from the sounds in it         | `rememberSoundTitle`                    |
| Anything with its own play button     | `Modifier.playsInView`                  |

The waveform is a row of beads. Each bead covers an equal part of the recording: sound stretches it tall and quiet rests as
a dot, so the rhythm of the recording stays readable at any width. A bead sits higher when the sound is high and lower when it
is low. Wider spaces hold more beads instead of stretching them.
Beads near the playhead swell while a recording plays, and new amplitudes grow in from rest. With no amplitudes every bead
rests and playback still works.

`SoundScrubber` is a Material slider, so tapping, dragging, arrow keys, switches and screen readers all move through the
recording, and right-to-left layouts start at the right. It replaces a separate slider; never show both. A recording with no
known length cannot be moved through.

## Recordings without words

`AudioTagRepository` keeps the sounds the on-device recognizer heard. `soundNames` (in `:client:repository`) turns them into
everyday names and leaves out weak guesses, speech and room labels. `rememberSoundTitle` joins the first two, as in "Rain and
birds". Cards, the Library, a journal's page and Rewind show that title where the words would be. With neither words nor known
sounds, a card shows its waveform alone. Never say that no speech was detected.

`ActiveRecordingDisplay` gives the whole page to the waveform until the first words arrive. The words then push the waveform down
to the bottom through every height between, and it gets the page back if transcription fails. Half folded, the
waveform has the upper half until there are words to put there.

## Playback

On Android, `AudioPlaybackService` hosts a Media3 player in a media session service, and `AndroidAudioPlaybackManager`
controls it through a `MediaController`. The player requests audio focus, so playback ducks or pauses for other apps' audio and calls, and it
pauses when headphones disconnect; Media3 also keeps player state consistent across Android versions. Common code
depends only on the `AudioPlaybackManager` interface. Cards read the
shared playback state from `LocalAudioPlaybackState`, so only one recording plays at a time and every card for the playing
recording shows the same progress.

`MiniAudioPlayer` keeps the playing recording in reach while someone browses Home. It arrives when the recording's own play
button scrolls away or its screen closes, and leaves when that button is back, the recording ends, or someone stops it. For that,
every card and player marks itself with `Modifier.playsInView`. The player sits in the `dock` of `WorkspaceScaffold`: under the
content, above the navigation bar, and never over either. It stays while scrolling hides the navigation bar, and hides with the
navigation in full-screen flows such as a Rewind story.
