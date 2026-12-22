# `:client:feature:print`

**Prints and mails things made in LogDate. Postcards come first.**

## Overview

Someone picks a photo, or a postcard finished in the canvas editor, writes a message, adds who it goes to and orders
it. Orders shows what happened to the card, and lets them cancel it, change the address, mail it again or see the
receipt.

The feature is in testing behind `FeatureFlag.PRINTING`, which is off until it is turned on in LogDate Labs on Android.
The flag only hides the ways in. Orders go to `PretendPrinter`, so nothing is printed, mailed, uploaded or charged.

## Architecture

```
commonMain/
  product/      what can be printed, and its size, bleed and safe area
  card/         the card itself: draft, layout, the painter used on screen and in print, and the PDF
  address/      mailing addresses and what is wrong with one
  order/        PrintProvider, the interface a printer implements, and the pretend one
  photos/       other photos from the same day
  theme/        colors taken from the thing being printed
  ui/           making a card, the full-screen preview, and Orders
  navigation/   PostcardMailRoute and PrintOrdersRoute (Navigation 3)
  di/           Koin wiring
```

The screens only use `PrintProvider`. A real printer replaces `PretendPrinter` in `di/PrintFeatureModule.kt`.
`PostcardPainter` draws the card everywhere, so the card on screen and the print file always match.

## Ways in

| Where                         | What it opens                                    |
| ----------------------------- | ------------------------------------------------ |
| Print postcard, on an open photo | `PostcardMailRoute` with the photo and its day |
| Print and mail, when sharing a canvas postcard | `PostcardMailRoute` with `isFinished = true` |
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

Test orders are kept on the device under one preferences key. `PretendOrderCodec` keeps the newest 20, and at most 48 KB.

## Testing

```bash
./gradlew :client:feature:print:desktopTest
```

`PrintScenesTest` draws every screen at phone, foldable, tablet and desktop sizes into `build/reports/print`. Set
`LOGDATE_SCENE_PHOTOS` to a folder of photos to draw them with real pictures.
