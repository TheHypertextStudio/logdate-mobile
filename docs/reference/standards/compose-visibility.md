# Compose visibility and content swaps

UI in LogDate never appears, disappears, or swaps on a single frame. A bare branch that emits UI
(`if (shown) { Banner() }`, `error?.let { ErrorRow(it) }`, `if (loading) Spinner() else List()`,
`when (state) { ... }`) is banned in every client and app source set. `checkComposeVisibilityContract`
enforces it in the lint job of CI.

All primitives live in `client/ui/.../motion/Presence.kt` and share one motion language from the theme's
expressive motion scheme.

## Choose a primitive

| The UI                                                               | Use                                                                         |
| -------------------------------------------------------------------- | --------------------------------------------------------------------------- |
| shows and hides on a Boolean                                         | `Presence(visible = shown) { ... }`                                         |
| shows while a value exists (error, selection)                        | `Presence(value = error) { e -> ... }`                                      |
| replaces other UI (loading/content/error, empty/filled, icon states) | `ContentSwap(targetState = state, contentKey = { it::class }) { s -> ... }` |
| never changes while on screen                                        | `@StaticBranch(StaticBranchReason.X)`                                       |

- `Presence` grows and shrinks vertically by default, so siblings in a column move smoothly. Pass
  `axis = PresenceAxis.Horizontal` in a row, and `axis = PresenceAxis.None` for an overlay in a `Box`
  that should fade and scale in place without pushing anything.
- `Presence(value)` keeps the last value on screen while it leaves, so exiting UI never renders blank.
- Inside `ContentSwap`, branch on the lambda's state (`s`), never the outer value. The outgoing
  content must keep rendering the state it was shown for. Key by type (`{ it::class }`) when the
  content should stay in place while its data updates.
- Scope modifiers (`weight`, `align`, `matchParentSize`) move from the child onto the primitive's
  `modifier`, because the content is no longer a direct child of the row, column, or box.

## Rows and columns with spacing

`Arrangement.spacedBy` gives a child its full gap from its first frame to its last, even while it is zero
pixels tall, so siblings jump by the gap when a `Presence` starts entering and again when it finishes
leaving. A spaced `Row`, `Column`, `FlowRow`, or `FlowColumn` whose direct children include `Presence`,
`ContentSwap`, `AnimatedVisibility`, `AnimatedContent`, or `Crossfade` must use
`PresenceArrangement.spacedBy`, which grows each gap with its child. A settled layout is identical to
`spacedBy` unless a child is thinner than the gap (a divider): that child gets a proportionally smaller
gap, so put dividers inside the neighbouring content or give them their own padding.

## Dialogs, sheets, and popups

A branch that opens a window (`AlertDialog`, `Dialog`, `ModalBottomSheet`, `Popup`, `DropdownMenu`,
`PlatformSheet`, or a project composable whose body only opens one of those) stays a plain `if` or
`?.let`. The window manager animates the window. Wrapping it in `Presence` only keeps the dismissed window
on screen, still accepting taps, for the length of the exit.

Side effects (`LaunchedEffect`, `DisposableEffect`, `BackHandler`, any `*Effect` or `*Handler`) are not
UI and may sit behind a plain branch.

## Hand-placed layouts

A custom `Layout` that places children itself cannot host `Presence`. Give it the same motion the way
the editor document does (`EditorBlockPresence`): fade new children in, glide moved children with the
effects spring, and keep a recorded `GraphicsLayer` of a removed child so it fades out in place.

## Motion rules

- Size changes use the critically damped effects springs. A bouncy size spring overshoots past zero on
  exit and is clamped, which reads as a snap on the last frames.
- Entrances scale in on the spatial spring so they still feel springy.
- With reduced motion everything only fades.
- Do not hand-roll `AnimatedVisibility` or `AnimatedContent` specs for ordinary presence. Extend
  `presenceTransitions` or `contentSwapTransform` when a new kind of motion is needed, so every
  surface stays consistent.

## Static branches

`@StaticBranch` accepts a branch only for inputs that cannot change while the UI is on screen:

| Reason            | Example                                                      |
| ----------------- | ------------------------------------------------------------ |
| `OptionalSlot`    | `if (onDelete != null)` for a callback the caller fixes      |
| `Platform`        | an OS version, or whether the device has a camera            |
| `Inspection`      | `LocalInspectionMode.current`                                |
| `Navigation`      | route registration in a navigation graph builder             |
| `LayoutStructure` | a posture or pane count, where the workspace owns the reflow |

`config/compose/static-branch-budget.txt` caps each reason. Raising a cap is a reviewed decision:
explain in the pull request why the branch can never change on screen. Anything driven by state,
data, user input, permission results, or loading is not static.

Previews and test source sets are not checked.
