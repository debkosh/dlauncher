# Quick: the home screen

The home screen of the Quick surface: the Frequent page, the person's own pages after it, page
switching, the five-slot dock, and the dock's slide-up row. The drawer, the Calm surface, and app
actions with edit mode have their own specs (`drawer.md`, `calm.md`, `app-actions.md`).

## Jobs, most frequent first

1. **Launch an app he uses often.** Many times an hour. One tap on Frequent or the dock, with
   home already on Frequent.
2. **Launch any other app.** Several times a day. One swipe up (drawer, keyboard up), then type
   or tap.
3. **Run a placed shortcut or read a widget** ("Scan any QR", "Tap & Pay", world clocks). A few
   times a day. One swipe sideways, then a tap or a glance.
4. **Launch a rarely used but needed app** (Photos, Maps, calculator). Daily or less. Swipe up
   on the dock, then tap.
5. **Pull down notifications.** Often, but the system's own top-edge pull already works; ours is
   a shortcut.
6. **Arrange things** (pin a Frequent slot, place an app, add a widget). Weekly at most. Long
   press, then drag; owned by `app-actions.md`.
7. **Open dlauncher settings.** Rare. The gear in the dock's row, or the long-press menu on
   empty space.

## Layout

Portrait only. Tall phone, gesture navigation. Status bar and navigation area are transparent
and drawn over the wallpaper.

```
+-----------------------------------+
| status bar (system)               |
|                                   |
|  [A]   [B]   [C]   [D]   [E]      |  Frequent page:
|  Name  Name  Name  Name  Name     |  5 columns, rows to fit
|  [F]   [G]   [H]   [I]   [J]      |  (8 on his phone),
|  ...                              |  filled by rank,
|  ...                              |  left to right, top down
|  [ ]   [ ]   [ ]   [ ]   [ ]      |
|                                   |
|            o  .  .                |  page dots (24 dp strip)
| - - - - - - - - - - - - - - - - - |  <- dock band starts 12 dp above icons
|  [Ph]  [Msg] [Play] [Web] [Cam]   |  dock: 5 slots, icons only
| (system gesture area)             |
+-----------------------------------+

Dock row open (slid up):
|            o  .  .                |
| +-------------------------------+ |
| |                          (gear)| |  panel, 24 dp top corners
| |  [Pho] [Map] [Calc] [ ]   [ ]  | |  row: 5 slots, icons only
| |  [Ph]  [Msg] [Play] [Web] [Cam]| |  dock rides on top of the panel
| +-------------------------------+ |
```

- **Cell:** 1/5 of the usable width by about 88 dp tall: a 52 dp icon and one line of label
  (12 sp, ellipsized at the end). Rows = usable height divided by cell height, rounded down;
  leftover height is shared as equal gaps. Columns are a setting (4 to 6), default 5.
- **Page dots:** one dot per page, current one filled, centred in a 24 dp strip above the dock.
  Hidden when there is only the Frequent page. Not interactive (too small to be a target).
- **Dock:** 5 slots, icons only, no labels, no background. It sits above the system gesture
  inset. A slot holds an app or a shortcut, never a widget.
- **Dock row:** one row of 5 slots on a solid panel (surface colour, follows dark and light),
  the dock riding on its top edge so the dock keeps its place relative to the row, and a gear
  (24 dp glyph, 48 dp target) at the panel's top right. The panel overlays the bottom of the
  page; the page does not move or dim.
- **The dock row always slides up, even when empty** (Sudipta). Empty slots show as 1.5 dp
  dashed rounded squares at icon size, and an empty row says "Drag apps here" in on-surface-variant
  across the slots. The gear is always there.
- **No visible dock handle.** The row's apps are also in the drawer and the gear's settings are
  also in the long-press menu, so the swipe is a shortcut, which the UX role allows hidden.
- **Home ink: labels, page dots, the dock row's hint and status bar icons** are dark or light,
  one choice for the whole home screen:
  - **Dark ink** when the system's `WallpaperColors` carries `HINT_SUPPORTS_DARK_TEXT`. Our own
    scenes report it themselves on the light scheme (`wallpapers.md`), so there is one mechanism
    for every wallpaper.
    Labels `#1F1F1F` with a soft white glow (2 dp blur, white at 35 %); dark status bar icons
    (`APPEARANCE_LIGHT_STATUS_BARS`).
  - **Light ink** otherwise: white labels with a soft black shadow, as now; light status bar icons.
  - It is re-read on `onColorsChanged`, so a new wallpaper flips it at once.
  - Measured on our Light scenes (dark labels): Hills min APCA Lc 46, median 76 to 80; Lake min 40
    to 43, median 66 to 73. White labels on the same scenes scored a median of about 30, which is
    why one fixed ink can't work.
  - Dark and light theme follow the system and only change the row panel and menus.

## The Frequent page

- Always the first page, cannot be moved or removed on Quick.
- Filled from the Usage ranking (design.md), left to right, top row first, with as many apps as
  the grid holds (40 on his phone). Apps only, no widgets or shortcuts.
- **Excluded:** apps in the dock (already one tap away), apps hidden in Calm, and dlauncher
  itself. Apps in the dock's row and on his own pages are not excluded: if one becomes frequent,
  it belongs on Frequent.
- **Pinned slots** keep their app in that cell whatever the ranking; the ranked apps flow around
  them into the free cells. Dragging an app to a cell on Frequent pins it there (placing is
  pinning; there is no other way to move a Frequent app). "Unpin" is in its long-press actions.
  No pin marker in normal view; the actions menu says "Unpin" and edit mode shows a small pin.
- **When the order changes:** the ranking is read and the new order laid out on the background
  executor at the moment home leaves the front (an app launches, the screen turns off). It is
  shown the next time home comes to the front. If it is not ready by then, the old order stays
  until home leaves again. The grid never reshuffles while he is looking at it.
- **Damping:** an unpinned app overtakes the one above it only if its score is at least 15%
  higher. Stops two similar apps swapping every hour and breaking muscle memory.
- **Not installed:** an app an import is still waiting for ranks by the other phone's usage and
  shows as a placeholder. Any other app that is not installed is skipped, unless pinned.
- **Without Usage Access:** ranking counts launches made from dlauncher. A one-line strip at the
  bottom of the page says "Frequent is partial. Allow usage access" with a close cross; a tap
  opens the system's Usage Access screen for dlauncher. Closing it hides it for good; the same
  link stays in settings. Before any launches the grid is empty except pinned slots, and the
  strip is shown.

## His own pages

- Pages 2 onward, as many as he makes, in the order he made them. Same grid as Frequent. A page
  holds apps, shortcuts (pinned shortcuts such as "Scan any QR", shown with the app's small
  badge) and widgets of any cell size.
- A new page is created by dragging an item past the right edge of the last page in edit mode;
  a page left empty is removed when edit mode ends (`app-actions.md`).
- Newly installed apps are never added to any page.

## Which page home shows

**Home always comes to the front on Frequent.** When home leaves the front, the pager is snapped
to Frequent off screen, so the return from any app is one tap away from job 1. Pressing home
while already home also goes to Frequent (see the table).

## Gestures

Shared thresholds (one gesture engine, `design.md`):

| Thing | Value |
|---|---|
| Touch slop | the system's `scaledTouchSlop` (about 8 dp) |
| Long press | the system's long-press timeout (400 ms default, follows the accessibility setting) |
| Axis lock | decided once, when movement first passes slop: horizontal if \|dx\| > \|dy\|, else vertical. Never changes within the gesture. |
| Fling | release speed at least 500 dp/s along the locked axis |
| Double tap | second tap within the system double-tap timeout (300 ms) and 24 dp |

Moving past slop before the long-press timeout cancels the press: the touch becomes a swipe, and
an icon under the finger neither launches nor lifts.

### App or shortcut icon (Frequent, own pages, dock, dock row)

| Gesture | Result |
|---|---|
| Touch down | icon dims to 85% at once (no scale, no ripple), restores on up or cancel |
| Tap | launch, with the system scale-up from the icon's bounds |
| Long press | actions menu and lift for drag, haptic tick (`app-actions.md`) |
| Long press then drag | move; on Frequent, dropping on a cell pins it there |
| Swipe in any direction | the gesture of the area it started in (below); the icon does nothing |
| Double tap | two launches would be wrong: the first tap launches, the second lands in the app |

Placeholder (greyed: no colour, 40% opacity, label kept): tap opens its Play Store page, or a
Play Store search if it did not come from there; long press opens Play Store, Web search, Remove. Disabled shortcut (its app removed or the shortcut disabled):
greyed the same way; tap shows the system's disabled message as a short toast.

### Widget (own pages)

| Gesture | Result |
|---|---|
| Tap and the widget's own touches | go to the widget |
| Vertical swipe | the widget scrolls if it can scroll in that direction (`canScrollVertically`); otherwise the page gesture applies (up: drawer, down: notifications) |
| Horizontal swipe | always switches page; widgets never get horizontal swipes |
| Long press | actions and lift, haptic tick (`app-actions.md`) |

### Empty space on a page

| Gesture | Result |
|---|---|
| Tap | nothing |
| Double tap | lock the screen if he has turned it on (needs the accessibility service); off by default, nothing otherwise |
| Long press | home menu: Edit home, Add widget, Wallpaper, Settings (`app-actions.md`), haptic tick |
| Swipe up | open the drawer (keyboard up), the drawer following the finger |
| Swipe down | pull down notifications (hidden call); if the phone refuses the call, nothing, and the gesture table shows it as unavailable |
| Swipe left / right | next / previous page |
| Pinch, two-finger swipes | nothing (left out) |

### Page switching

- The page follows the finger 1:1 once the axis locks horizontal.
- On release it moves to the neighbour page if dragged at least a third of the width, or flung
  toward it; otherwise it settles back. One page per gesture, however fast the fling.
- No wrap. Past the first or last page the content stretches at most 1/8 of the width with
  resistance and settles back. Swiping right on Frequent shows nothing to its left (no feed).
- A touch during the settle catches the page where it is and continues from there.

### Dock (closed)

| Gesture | Result |
|---|---|
| Tap / long press an icon | as above |
| Tap an empty slot | nothing |
| Swipe up starting in the dock band | open the dock row, the panel following the finger |
| Swipe down | pull down notifications (same as the page) |
| Swipe left / right | switch page (the dock itself does not move) |

### Dock row (open)

| Gesture | Result |
|---|---|
| Tap an icon | launch; the row is closed when home next comes to the front |
| Long press an icon | actions and lift; can be dragged to the dock or a page |
| Tap the gear | open dlauncher settings |
| Swipe down on the panel | close the row, following the finger |
| Swipe up anywhere | open the drawer; the row closes under it |
| Tap anywhere above the panel | close the row; the tap does nothing else |
| Swipe left / right anywhere | close the row only; the page does not change |

### System keys and other events

| Event | Result |
|---|---|
| Back | close the row if open; otherwise nothing (back never changes page) |
| Home, while home is in front | close the row if open and go to Frequent, in one 200 ms settle. On Frequent with nothing open: nothing |
| Home returning from an app | Frequent, row closed, already laid out (no animation of ours) |
| Rotation | none; portrait only |
| Keyboard | home never shows one; the drawer owns search |

## The competing swipe up: dock row or drawer

**Where the touch starts decides, and it is decided at touch down, not by the path.**

- **Dock band:** from 12 dp above the top of the dock icons down to the top of the system
  gesture inset, full width. A swipe up that starts here opens the dock row.
- **Everywhere else on home** (the pages, the page dots, widgets that cannot scroll up), a
  swipe up opens the drawer.
- The bottom edge below the dock belongs to the system's home gesture; dlauncher never sees it.

Why: it is the rule he already learned on Microsoft Launcher, it needs no timing or distance
guess, and the dock is a separate, clearly drawn strip. The 12 dp margin above the icons is
there because a thumb aiming at the dock often lands just above it.

**Escalation instead of a two-stage swipe:** once the row is open, any swipe up opens the
drawer. So from the dock, two quick upward flicks reach the drawer, and from anywhere else one
does. There is no "keep dragging past the row to get the drawer", because it would make the row
gesture depend on distance and open the drawer by accident.

**Dock row thresholds:**
- The panel follows the finger 1:1 from the moment the axis locks vertical, up to its full
  height (row height plus the gear strip, about 136 dp), then stops: further travel does nothing.
- Release opens it if dragged at least half its height or flung up; otherwise it settles closed.
  Closing is the mirror: half way down or a downward fling.
- A swipe down that starts in the dock band while the row is closed is a notification pull, not
  a row gesture.

**Drawer thresholds** (the trigger is home's; how the drawer moves is `drawer.md`): the drawer
follows the finger from its bottom; release opens it if dragged at least 20% of the screen height
or flung up; otherwise it settles back and home is untouched.

**Cancelled halfway:** a system interruption (call, notification shade, the person lifts a second
finger first) settles whatever moved back to where it started, in 150 ms.

## Edge cases

- **One app installed:** Frequent shows it (if not in the dock); the rest is empty space that
  still takes every page gesture.
- **400 apps:** no effect on home; Frequent shows the top 40, the drawer has the rest.
- **Fewer ranked apps than cells:** filled cells first, then empty cells; no filler.
- **App uninstalled while home is in front** (for example from edit mode's drop target): on
  his pages, the dock and the row, and in a pinned Frequent slot, it becomes a placeholder at
  once. An unpinned Frequent cell becomes an empty gap until home next leaves, so nothing shifts
  under his eyes.
- **App updated:** icon and label refresh in place.
- **After an import onto a new phone:** dock, row, pages and Frequent show
  placeholders for missing apps; each turns live in place when its install finishes. A widget
  becomes a widget-sized grey box saying "Tap to show it here" until the one allow tap.
- **Work profile:** work apps carry the system's briefcase badge. The same app in both profiles
  is two entries everywhere, ranked separately. Work profile paused: work icons greyed; tap
  shows the system's "turn on work apps" prompt.
- **Very long name:** one line, ellipsized at the end. Never two lines, never shrinking text.
- **Large font or display size:** cell height grows with the label; rows are recomputed, so the
  grid holds fewer apps (about 6 rows at the largest font). Columns stay as set; if a 5-column
  cell gets narrower than 64 dp, the label hides and the icon stays (TalkBack still reads it).
- **One-handed on a tall phone:** the dock, the row and the bottom rows of Frequent are in thumb
  reach; the drawer swipe works from any height. Top rows need a stretch (see the open
  questions).
- **Touch targets:** every cell is at least 64 by 80 dp; the gear is 48 dp.
- **Missing permissions:** Usage Access (strip above); lock (double tap does nothing until he
  enables the accessibility service from the gesture settings, which explain why); notification
  pull (silently unavailable, shown in the gesture table).
- **TalkBack:** icons read the app name; placeholders read "Name, not installed, opens Play
  Store"; shortcuts read "Shortcut name, App name"; a page change announces "Page 2 of 3";
  home exposes accessibility actions for open drawer, open more apps (the row), notifications
  and lock, so no swipe is required.

## Motion

Every motion follows the finger while the finger is down and settles in 150 to 250 ms with a
decelerate curve after release. Any touch during a settle catches the moving thing.

| Motion | Explains | Duration |
|---|---|---|
| Page follows finger, settles | which page is next and where it came from | 1:1, then up to 200 ms |
| Edge stretch | there is no more page this way | up to 150 ms back |
| Dock row panel rises, settles | where the extra row lives | 1:1, then up to 180 ms |
| Home press snaps to Frequent | that home went back to the first page | 200 ms |
| App launch | which icon opened which app | system scale-up from the icon |
| Icon touch dim | the finger hit this icon | instant |

Not animated: Frequent reorders (done off screen), placeholders turning live (a swap), the
return from an app (home is just there), wallpaper (no parallax).

## Haptics

- A tick when a long press lifts an item or opens the home menu (`app-actions.md`).
- Nowhere else on home. The moving page, panel or drawer is the feedback for swipes, and a
  launch needs none.

## Speed

Before the first frame (budget: home on screen within 100 ms of a cold start):
- the layout model from disk: Frequent order and pins, the dock, page count;
- icons and labels for the Frequent page and the dock, from the disk cache.

In the frame after:
- the other pages and the dock row (icons from cache), so a swipe works on the first touch;
- widgets bind and draw into boxes that were sized from the model, so nothing jumps.

Never on the main thread: reading usage, ranking, loading icons that missed the cache, binding
widgets. The new Frequent order is laid out before home comes back, not after.

## Left out

- **A visible dock handle:** chrome for a shortcut whose contents are also in the drawer.
- **A feed or page left of Frequent:** no frequent, real use (design.md leaves out the feed).
- **Pinch and two-finger gestures on home:** nothing frequent left to map to them.
- **Folders, notification badges, icon packs:** left out by design.md.
- **Auto-adding new installs to a page:** clutters his own pages; they land in the drawer.
- **Wallpaper parallax and wallpaper taps:** decoration.
- **Tapping the page dots:** too small for a 48 dp target; swiping is the way.
- **Returning to the last page after an app:** Frequent every time serves job 1 better.
- **A second dock row:** one row holds what he named (Photos, Maps, calculator); see the open
  questions.
- **Typing on a hardware keyboard to search from home:** not a phone use.

## Agreements with other screens

- **`drawer.md`:** a swipe up from any page (not the dock band) or from an open dock row opens
  the drawer, following the finger from the bottom, keyboard up and search focused. Home hands
  over at axis lock; the drawer owns its own motion and its 20% / fling commit, which home
  reuses as the trigger threshold. Closing the drawer returns to the page it was opened from.
- **`app-actions.md`:** long press on any icon or widget opens its actions and lifts it for
  drag, with the haptic tick. Frequent adds "Unpin" (when pinned) and "Don't show in Frequent";
  dragging onto a Frequent cell pins. Long press on empty space opens the home menu with Edit
  home, Add widget, Wallpaper, Settings. Edit mode owns page creation (drag past the last page's
  right edge), empty-page removal, the dock and row as drop targets, and widget resize.
- **`calm.md`:** Calm reads the same Frequent ranking and pins, and its hidden apps are excluded
  from Quick's Frequent. The surface switch gesture is in the shared gesture table, not taken by
  any Quick home gesture above.
- **`design.md`:** the design says usage is read "when home comes back to the front". This spec
  reads it when home leaves the front, so the new order is ready before he sees home and never
  changes while he looks. Same intent (never in the background, never under his eyes); the
  design line should be reworded to match.
- **Gesture table:** swipe up (drawer), swipe down (notifications), double tap (lock, off by
  default) and the dock swipe (row) are the defaults of named, changeable actions. Taps, long
  presses and page swipes are not remappable.

## Open questions for Sudipta

1. **Should Frequent fill from the top, as today, or from the bottom row up, nearer the thumb?**
   Recommended: from the top, as in Microsoft Launcher, because his muscle memory is there and
   pins keep the key apps fixed anyway. Revisit if the top rows feel far.
2. **Should home always come back on Frequent, or on the page he left?** Recommended: always
   Frequent. The one case it costs a swipe (going back to the QR page) is rare.
3. **Should dock apps be kept off Frequent?** Recommended: yes, so 40 cells hold 40 different
   apps instead of repeating the five he can already reach.
4. **Is one extra dock row enough?** Recommended: yes, five slots for Photos, Maps, calculator
   and two more. Anything rarer is one swipe and a few letters away in the drawer.
5. **Does the dock row need a visible handle?** Recommended: no. He knows the gesture, and its
   contents are also in the drawer.
6. **Double tap to lock, on or off by default?** Recommended: off, offered in the gesture
   settings with the accessibility service explained, because it needs that service and a stray
   double tap on empty space should not lock the phone for someone who did not ask for it.
7. **Is a 15% margin before two Frequent apps swap positions right?** Recommended: start at 15%
   and tune after a week of his own use.
