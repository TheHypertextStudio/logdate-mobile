# `:client:feature:print`

**Prints and mails things made in LogDate: postcards, sticker sheets and books.**

## Overview

For a postcard, someone picks a photo, or a card finished in the canvas editor, and writes a message. For a sticker
sheet, they tap the stickers they want and choose a size for each. A book starts from a year or a journal, already laid
out, and they change its pages and cover. Then they add who it goes to and order it. Orders shows what happened to it,
and lets them cancel it, change the address, send it again or see the receipt.

The feature is in testing behind `FeatureFlag.PRINTING`, which is off until it is turned on in LogDate Labs on Android.
The flag only hides the ways in. Orders go to `PretendPrinter`, so nothing is printed, mailed, uploaded or charged.

## Architecture

```
commonMain/
  product/      what can be printed, and its size, bleed and safe area
  card/         the card itself: draft, layout, the painter used on screen and in print, and the PDF
  stickers/     a sticker sheet: draft, how stickers are placed, their cut lines, and the PDF
  book/         a book: draft, how it is laid out on pages, how one is made from entries, and the PDF
  address/      mailing addresses and what is wrong with one
  order/        PrintProvider, the interface a printer implements, and the pretend one
  photos/       other photos from the same day
  theme/        colors taken from the thing being printed
  ui/           making and ordering each thing, the full-screen previews, and Orders
  navigation/   PostcardMailRoute, StickerSheetRoute, BookRoute and PrintOrdersRoute (Navigation 3)
  di/           Koin wiring
```

The screens only use `PrintProvider`. A real printer replaces `PretendPrinter` in `di/PrintFeatureModule.kt`.
`PostcardPainter` draws the card everywhere, so the card on screen and the print file always match.

`PrintFlowViewModel` and `PrintFlowContent` hold what every order has in common: address, review, payment and what comes
after. A new kind of product adds a `PrintedItem`, a `PrintProduct`, and its own making step.

`SheetPacker` places stickers in the order they were added, a quarter inch apart, and starts another sheet when one is
full. The same stickers always land in the same places, so nothing about the layout is saved. In the PDF, cut lines are
drawn in a spot color named `CutContour`, which cutting machines read.

`BookMaker` makes the first version of a book. A year gets 40 pictures in even steps and a few words from each month. A
journal gets everything in order, up to 80 pages, and says how much was left out. `BookDraft` turns the items into pages:
at least 24, and always an even number, because that is what printers bind. The PDF has the front cover first and then
every page.

## Ways in

| Where                         | What it opens                                    |
| ----------------------------- | ------------------------------------------------ |
| Print postcard, on an open photo | `PostcardMailRoute` with the photo and its day |
| Mail a postcard, when sharing a canvas postcard | `PostcardMailRoute` with `isFinished = true` |
| Print, once a sticker is saved | `StickerSheetRoute` with the sticker, or back to the sheet the maker was opened from |
| Sticker sheet, in Orders      | `StickerSheetRoute`, where stickers can be made |
| Print book, in a journal's menu | `BookRoute` with the journal                |
| Book, in Orders               | `BookRoute`, which starts from the latest year   |
| Orders, in the account menu   | `PrintOrdersRoute`                               |

## Trying each outcome

A real order can go wrong in ways that are hard to cause on purpose, so the pretend printer reads the ZIP code:

| ZIP code | What happens                                 |
| -------- | -------------------------------------------- |
| `00000`  | The address can't be found                   |
| `00001`  | The address needs an apartment or unit number |
| `00002`  | The card is returned to sender               |
| `00003`  | The card is reported as arrived              |

"Test card 1" is always accepted and "Test card 2" is always declined.

## Storage

Test orders are kept on the device under one preferences key. `PretendOrderCodec` keeps the newest 20, and at most 48 KB. An order that
is larger than that by itself, like a long book in a script that takes more bytes, is gone after the app closes.

## Testing

```bash
./gradlew :client:feature:print:desktopTest
```

`PrintScenesTest`, `StickerSheetScenesTest` and `BookScenesTest` draw every screen at phone, foldable, tablet and desktop
sizes into `build/reports/print`. Set `LOGDATE_SCENE_PHOTOS` to a folder of photos, and `LOGDATE_SCENE_STICKERS` to a folder of cut out PNG pictures, to draw them with real pictures.
