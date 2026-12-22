# `:client:sticker-kit`

**Sticker outlines, drawing and baking, the same on every platform**

## Overview

A LogDate sticker is two things: its artwork (a transparent image) and its style (shape,
outline color and width, shadow, tilt). The style is data, not pixels, so restyling a sticker
changes it everywhere at once. This module turns the two into what people see. It builds for
Android, iOS and desktop, and depends on nothing heavier than Compose, Coil and okio, so the
Library, Timeline, sharing and export can all use it without pulling in ML Kit.

It answers three questions:

- **Where is the die-cut edge?** `StickerContour.compute(mask, outlineWidthFraction)` returns
  the closed polygon the white border is drawn from.
- **What does the sticker look like?** `StickerImage(artwork, style, contentDescription)` shows
  it in Compose; `drawSticker` is the one function that paints it.
- **What file do I share or export?** `StickerBaker.bake(artwork, style, sizePx, format)`
  returns PNG or WebP bytes.

## How the outline is made

The outline is computed in pure Kotlin, so a sticker made on an Android phone has the same edge
on an iPhone and on a Mac.

1. The artwork's alpha is reduced to a grid of at most 256 cells on its long edge. A cell is
   filled when any pixel it covers is at least half opaque, so thin parts survive.
2. Tiny specks are ignored. An exact distance transform (Felzenszwalb and Huttenlocher) tells
   every empty cell how far it is from the artwork; every cell within the outline width becomes
   border. A small closing step fills narrow notches.
3. Separate pieces are joined by short bridges, and holes are filled, so a sticker of two cats
   gets one border around both and a donut gets no border inside its hole.
4. Marching squares traces the edge, Ramer-Douglas-Peucker removes points that add nothing,
   sharp corners get an extra point near the tip so smoothing cannot cut them deeper than the
   outline allows, and two rounds of Chaikin smoothing round the corners.

Every step that decides the shape uses whole numbers. Floating-point rounding can differ
between the JVM and Kotlin/Native; integers cannot. Golden tests in `commonTest` run on the
desktop JVM, the Android host and the iOS simulator and must all agree bit for bit.

The outline's points are fractions of the artwork's width (x) and height (y). They reach past
0 and 1 by the outline width, because the border sits outside the artwork.

## How a sticker is drawn

`drawSticker` paints, bottom to top:

1. a flat paper shadow, 18% black, offset down and right by 2.5% of the sticker;
2. the backing in the outline color: the die-cut outline, a circle, a rounded square (22%
   corners) or a 16-bump scallop, or nothing;
3. the artwork.

Circle, rounded square and scallop stickers grow until the shape contains the artwork's whole
rectangle, so a shape never cuts the subject: a circle's diameter is the rectangle's diagonal,
a scallop's valleys reach that same circle (its bumps only add outward), and a rounded square
is the smallest one whose rounded corners still hold the rectangle's corners. The artwork is
still drawn through the shape's clip as a safeguard, and the clip removes nothing.

The whole sticker is then tilted around its center. Room for the outline, tilt and shadow is
reserved inside the drawing area, so you size a `StickerImage` exactly like an `Image`.
Finishes and printed labels are part of the style but are not drawn yet.

## Caches

- **Outlines** are kept in memory, keyed by artwork, outline width (in hundredths) and
  algorithm version. They are cheap to recompute, and grids use baked images instead.
- **Baked images** are files in `<platform cache>/stickers/baked`, named from the artwork,
  a hash of the style, the size, the renderer version, the contour algorithm version and the
  format (`.png` or `.webp`). They can always be rebuilt, are trimmed to 64 MB and are never
  exported. A file that does not start like a PNG or WebP is deleted when it is read and the
  sticker is baked again. Style values drawing cannot use (an outline width that is not a number,
  a tilt that is not finite) are hashed as the values drawing uses instead, so they never stop a
  sticker from baking.

Artwork is identified by its SHA-256. Stickers migrated from the old table have none, so they
are identified by a hash of their URI instead; nothing in the kit relies on their recorded size.

## Loading artwork

A sticker's artwork URI is a stored media reference, usually `logdate-media://library/<path>`
(see [`docs/reference/media-references.md`](../../docs/reference/media-references.md)). The kit
never turns it into a file path itself. It asks the app's Coil image loader, which every
platform builds with `addLocalMedia(MediaFileResolver)`, so a sticker's artwork is found
exactly the way every other photo in LogDate is, including files written by an earlier install.
Artwork is decoded to at most 1024 pixels on its long edge and never enlarged; the baker and
`StickerImage` decode it the same way, so a baked sticker and the outline drawn on it come from
the same pixels. The requests use their own memory-cache key, so Coil never hands them a
full-size decode of the same file that another screen cached.

`StickerImage` draws the sticker's backing shape in a surface color while the artwork loads
and keeps drawing it when the artwork cannot be decoded or its outline cannot be computed; the
failure is logged. When the outline width changes it keeps the previous outline if that one is
no wider, and drops the die-cut backing until the new outline arrives otherwise, so the backing
never overruns the room reserved for it.

## Formats

PNG is lossless everywhere and is the right choice for sharing and export. WebP is lossless on
Android and lossy on iOS and desktop, where Skia has no lossless option. Artwork itself may be
WebP (made on Android) or PNG (made on iOS); both load everywhere.

## Same look on every platform

Two kinds of tests keep Android, iOS and desktop in step. Golden fingerprints check that the
outline is identical, bit for bit, on all three. Shared pixel probes (`StickerRenderingChecks`)
render the same stickers through Skia on desktop and iOS and through Android's own renderer
(Robolectric) and check that the artwork, border and shadow land in the same places.

## Changing the algorithm or the drawing

- Changing the outline for any mask: bump `StickerContour.ALGORITHM_VERSION` and re-record the
  fingerprints in `StickerContourGoldenTest` from `desktopTest` in the same commit.
- Changing what `drawSticker` paints: bump `StickerRenderer.VERSION` so old baked files are not
  reused.
- Changing how artwork is decoded (for example the 1024 pixel cap): bump `StickerRenderer.VERSION`
  too. Baked files are made from the decoded pixels, so a different decode makes different files.

## Testing

```bash
./gradlew :client:sticker-kit:desktopTest :client:sticker-kit:testAndroidHostTest :client:sticker-kit:iosSimulatorArm64Test
STICKER_KIT_STRICT_PERF=1 ./gradlew :client:sticker-kit:desktopTest --rerun --tests '*BakePerformanceTest*'
```
