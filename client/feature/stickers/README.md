# :client:feature:stickers

**The sticker maker: one photo in, one saved die-cut sticker out**

The maker opens on a photo, finds its main subjects, cuts one out, shows it with its outline and
saves it. Outlines, drawing and baking live in [`:client:sticker-kit`](../../sticker-kit/README.md).

## Where it opens from

The host app owns the entry points. `rememberMakeStickerAction` in `:app:compose-main` returns the
`onMakeSticker` callback that the photo viewer, the Library's right-click menu, a photo note and a
photo in the editor take. It returns null, which hides the action, when either of these is true:

- The `STICKERS` flag is off. It is off by default. Labs turns it on, and so does an Android build
  made with `-Plogdate.stickersDefault=true`, as Play testing builds are.
- The segmentation engine reports that this device cannot make stickers.

While the flag is off the engine is never resolved, so Android does not check Google Play services
at startup.

## Platforms

- **Android** finds subjects with ML Kit. Google Play services downloads the model once, starting
  when a screen with Make a sticker first appears.
- **iOS** finds subjects with Vision, through `:client:feature:stickers-vision`. Nothing is
  downloaded.
- **Desktop** has no engine, so Make a sticker never appears there.

## Saving

`StickerSaver` writes the artwork and its mask, then creates the sticker through
`StickerRepository`. If the sticker cannot be created, it removes the files it wrote and keeps any
file that another sticker uses. If the source photo was deleted meanwhile, it saves the photo again
so the sticker keeps a source.
