# The long-press popup

Sudipta: "the card placement is odd". In the current build, the popup opens below the label with no
arrow. On home it covers the next rows and sits apart from the pressed icon, and it puts the action
row far from the finger. This spec replaces the popup section of `app-actions.md` for placement, order
and look; the list of actions stays as it is there. Principles: section 7, and sections 3, 5 and 6
for thresholds and motion.

Mocks: `mocks/popup-above.png` (the usual case) and `mocks/popup-below.png` (top row, no room above).

## Placement

1. **Above** the pressed item when `itemTop − 8 dp − 10 dp arrow − popupHeight ≥ statusBarInset + 8 dp`.
2. Otherwise **below**: the popup starts 8 dp under the label, with the arrow on top.
3. If neither fits (this needs a very large font), put it above anyway, clamped to the top inset,
   and let it cover the item's label but never its icon.
4. **Horizontally:** when the item is in the left half of the screen, the popup's left edge sits 8 dp
   left of the cell's left edge; in the right half, its right edge sits 8 dp right of the cell's
   right edge. Either way it is clamped to 8 dp from the screen edges.
5. **Arrow:** 12 × 10 dp, pointing at the icon's centre x. It always points at the icon.
6. **The pressed icon stays visible**, lifted to 1.06, above the popup's shadow.

## Order

The content is mirrored so that the order always runs from the finger outward:
- **Above:** the shortcuts are at the bottom (nearest the icon) and the action row is on top.
- **Below:** the shortcuts are at the top and the action row is at the bottom.

Shortcuts appear in the app's own rank order, nearest first, at most 4. An app with no shortcuts
shows the action row alone.

## Look

| Part | Value |
|---|---|
| Width | 280 dp |
| Corners | 20 dp |
| Surface | dark `#2B2C30`, light `#F3F3F6`; 8 dp elevation shadow |
| Shortcut row | 52 dp: a 32 dp round icon at 16 dp, 16 dp gap, 16 sp label; a 24 dp drag grip (two lines) at the end in on-surface-variant |
| Action row | 64 dp, equal-width buttons with a 24 dp glyph over an 11 sp label, at least 52 dp each; a 1 dp divider between it and the shortcuts. All actions show, with no overflow: with 6 actions (Remove on home) the popup widens to 312 dp. An overflow button would hide one tap behind another, and 6 fit. Labels never ellipsize: they step down from 11 sp to 9 sp, then the popup widens up to the screen width minus 16 dp, and at very large fonts the actions wrap into two rows of three. |
| Pressed row | 10 % on-surface state layer |
| Scrim | none; the page stays visible |

## Gestures

| Gesture | Result |
|---|---|
| Long press an app (0.75 × system timeout) | `LONG_PRESS` haptic, icon lifts to 1.06, popup opens (150 ms, scale 0.9 → 1 from the arrow, plus fade, emphasized decelerate) |
| ...keep holding and slide onto a shortcut | That row highlights. A `CLOCK_TICK` haptic marks each new row entered. |
| ...release on a shortcut | The shortcut launches and the popup closes. One gesture. |
| ...release on an action button | The action runs (same as a tap). |
| ...release on the icon, or outside the popup within 12 dp | The popup stays open and the icon settles to 1.0. |
| ...move 12 dp from the press point, not into the popup | Drag starts: the popup closes (100 ms fade), the icon follows the finger, and the drop targets show |
| Long press a shortcut row in an open popup | Drag that shortcut out, onto home, the dock or its row (already built) |
| Tap a shortcut / action | Run it; popup closes |
| Tap outside, back, home | The popup closes (100 ms). Nothing under the tap fires. |
| Scroll or swipe on the page while the popup is open | The first touch only closes the popup. |

**Slide versus drag.** A slide counts as selection, not a drag, while the finger is inside the
popup's bounds, or inside the 18 dp gap between the icon and the popup (counting the arrow). Once a
row is highlighted, leaving the popup by more than 24 dp starts a drag of the app from there.

## Drawer and dock

The same popup and rules apply in the drawer and the dock. In the dock, it always opens above.
In the drawer, the letter strip stays clear: the popup is clamped 8 dp left of the strip.

## Left out

- Notification dots or notification previews in the popup: they need notification access, which a
  launcher should not ask for.
- A Widgets button: it comes when widgets ship.
