# App actions and edit mode

What a long press on an app does on every surface, and the edit mode every surface shares:
lifting and dragging apps and widgets, drop targets, pages, widgets, pinned shortcuts, pinning,
hiding, renaming and undo. Surfaces draw items; this spec owns what happens once a finger holds
one.

## Jobs, by how often

1. **Open an app's shortcut** (new message, scan QR, navigate home): a few times a week.
   Long press, tap a shortcut.
2. **Move an app** to a better place, or put one from the drawer on home: a few times a month,
   in bursts while setting up.
3. **Get rid of something**: remove from home, hide from lists, uninstall. Monthly.
4. **Pin a Frequent slot** so muscle memory holds: once per app, rarely after.
5. **Place, resize or remove a widget**; accept a shortcut an app offers: rare, mostly at setup.
6. **Add, remove or reorder pages**; rename an app: rare.
7. **Undo a mistake**: rare, but it must always work, at once.

Job 1 is the only frequent one, so the long-press popup is tuned for it: shortcuts sit nearest
the finger and appear the moment the press is recognised. Everything else may take one more step.

## Decisions

- **Keep the Android pattern.** A long press lifts the item with a tick and opens a popup of the
  app's shortcuts plus launcher actions. Moving the finger without lifting turns it into a drag
  and closes the popup. Lifting the finger in place leaves the popup open. This is what Launcher3,
  One UI and Microsoft Launcher all teach; nothing to relearn.
- **No modal "edit mode" to enter or leave.** Edit mode is two states that start from a gesture
  and end by themselves: the **drag state** (while an item is held) and the **arrange view**
  (pages zoomed out, for pages and widgets). No jiggle mode, no Done button.
- **One placement rule everywhere:** dragging from a *place* (a home page, the dock, the dock's
  row, a pinned Frequent slot) moves the item. Dragging from a *list* (drawer, Frequent's
  automatic slots, recents, search results, Calm's drawer) places a copy; the list is unchanged.
  **An app already on the target page moves rather than duplicating:** dropping a list copy of
  Calendar on a page that already holds Calendar moves that icon to the drop cell. One app shows
  once per page; other pages and the dock may hold it too.
- **One collision rule everywhere:** dropping on an occupied cell sends the occupant to the
  dragged item's old cell if that cell is in the same container, otherwise to the nearest free
  cell in that container. **If the container is full, the drop still lands** and the occupant
  makes way to the overflow: from the dock, the dock row's first free slot; from the dock row or
  a page, the first free cell on the page he is on, then the next page with room, then a new page
  after the last. Sudipta dragged Calculator onto a full dock and expected it to land; the dock
  starts full of role apps, so refusing would make the most common dock change fail.
  Widgets are never displaced; a drop on a widget is the only refused drop.
- **"Hold to open what is behind"**: holding a dragged item at a page edge flips the page;
  holding it over the dock opens the dock's row. Same time for both.

## Thresholds

All owned by the gesture engine, in dp and ms, the same on every surface.

| What | Value | Why |
|---|---|---|
| Touch slop (before a long press is recognised) | system `ViewConfiguration` touch slop (8 dp) | Moving past it first means scroll or swipe, and the long press is cancelled. |
| Long press | **300 ms**, or the system long-press timeout if the person set it longer (Samsung: Accessibility > Interaction > Touch and hold delay) | Android's default 400 ms feels slow for the most common job; 300 ms is still well clear of a tap (taps end under 150 ms). Respecting a longer system value keeps accessibility working. |
| Drag start (after the lift) | **12 dp** from where the long press was recognised | Larger than the drift of a resting thumb, small enough that a drag feels immediate. |
| Edge zone | **32 dp** from the left or right screen edge, measured at the finger | Reachable without the thumb leaving the glass on a tall screen. |
| Edge hold to flip a page | **400 ms** in the zone, then again every **600 ms** while held | Short enough to feel responsive, long enough that passing through the zone does nothing. Leaving the zone resets the timer. |
| Hold over the dock to open its row | **400 ms** | Same rule as the edge. |
| Hover before an occupant moves aside | **150 ms** on the same cell | Stops cells shuffling while the finger is merely passing over. |
| Undo bar | **5 s**, or until the next change | Long enough to read and reach; short enough not to linger. |

## Layout

The popup, anchored to the pressed item, above it when there is room, else below. Shortcuts are
nearest the finger; the action row is at the far end.

```
        +-------------------------------+
        | (pin) (edit) (wdg) (i) (trash)|   action row, icons only
        |-------------------------------|
        | [ic] Scan any QR              |   app shortcuts, up to 4,
        | [ic] New chat                 |   top-ranked nearest the finger
        | [ic] Search                   |
        +---------------v---------------+
                     [ App ]               pressed item, lifted 1.1x
```

The drag state: drop targets replace the top of the screen, the page stays live underneath.

```
 +--------------------------------------+
 |  Remove     App info     Uninstall   |   56 dp bar under the status bar
 |--------------------------------------|
 |::  [A]  [B]  [ ]  [D]            ::  |   :: = 32 dp edge zones
 |::  [E]  [*]  [G]  [H]            ::  |   [*] = drop cell outline
 |::  [ ]  [J]  [K]  [L]            ::  |
 |::              (o)               ::  |   item under the finger
 |--------------------------------------|
 |  [d1]  [d2]  [d3]  [d4]  [d5]        |   dock: hold 400 ms opens its row
 +--------------------------------------+
```

The arrange view: pages at 60 % scale, side by side, the current one centred.

```
 +--------------------------------------+
 |  Undo                                |   only when there is something to undo
 |                                      |
 |   +------+  +----------+  +------+   |
 |   |Freq. |  |  page 1  |  |  +   |   |   x on each own page; + adds one
 |   |      |  |        x |  |      |   |
 |   +------+  +----------+  +------+   |
 |                                      |
 |   Widgets     Wallpaper     Settings |
 +--------------------------------------+
```

## The popup

### What it holds

**Shortcuts:** the app's static and dynamic shortcuts and its own pinned ones (`LauncherApps`),
up to 4, in the app's rank order. Tap launches. Touch a row and move it 12 dp to lift that
shortcut and drag it onto home as a pinned shortcut (same drag state as an app). No shortcuts:
the popup is the action row alone.

**Action row,** icons only, in this fixed order, each shown only where it applies:

| Action | Shown on | Does |
|---|---|---|
| Pin / Unpin | Frequent slots | Pin keeps this app in this slot; Unpin returns the slot to ranking. A pinned slot shows a small dot under its label. |
| Rename | everywhere | Opens the rename sheet (below). |
| Widgets | apps that have widgets | Opens the widget picker filtered to this app. |
| Remove | places (home pages, dock, row, pinned shortcuts) | Removes the item from this place. Undo bar. |
| Exclude | Frequent's automatic slots | Keeps the app out of Frequent; undone in Settings > Frequent. Undo bar. |
| Hide | lists (drawer, recents, search, Calm's drawer) | Hides the app (below). Undo bar. |
| App info | everywhere | System app info for this app and profile. |
| Uninstall | apps the person can uninstall | System uninstall prompt (below). |

At most six icons (a Frequent slot: Pin, Rename, Widgets, Exclude, App info, Uninstall), 48 dp
each, which fits the narrowest supported width. A long press on an icon shows its name as a
tooltip; TalkBack reads the name.

**Calm** uses the same popup drawn in its own style: text rows for shortcuts and the action row as
words, not icons, since Calm shows no icons anywhere.

### Gestures

| Gesture | Result |
|---|---|
| Long press an app (300 ms) | Tick, item lifts to 1.1x, popup opens, drop targets do *not* show yet. |
| ...then release in place | Popup stays open; item settles back. |
| ...then move 12 dp | Popup closes, drag state starts, drop targets show. |
| Tap a shortcut | Launch it; popup closes. |
| Tap an action | Do it; popup closes. |
| Touch a shortcut row and move 12 dp | Lift the shortcut as a pinned shortcut; drag state. |
| Tap outside, back, home | Popup closes. Nothing else. |
| Long press another item while the popup is open | Popup closes, the new item's popup opens. |
| Swipe on the popup | Nothing (it never scrolls). |

Releasing on a shortcut after sliding onto it (Launcher3's slide-to-select) is left out: moving
past 12 dp always means drag, so the finger never has two meanings.

## The drag state

### Start

From any surface, the lifted item follows the finger exactly (no lag, no easing). The source
reacts so the target is visible:
- **Home page, Frequent:** the origin cell shows a faint outline; the page stays.
- **Dock's row:** the row stays open while the finger is inside it; leaving it upward closes the
  row (150 ms) to show the page.
- **Drawer, search results:** the drawer slides down out of the way (150 ms), showing the home
  page the person last saw. The drawer does not come back after the drop.
- **Calm's app list:** a place, see Agreements.

Drop targets slide in at the top: **Remove** (Exclude from a Frequent automatic slot; absent when
dragging from a list), **App info**, **Uninstall** (absent when the app cannot be uninstalled).
For a widget: Remove and App info. For a pinned shortcut: Remove and App info.

### While dragging

| Where the finger is | Result |
|---|---|
| Over a free cell | Outline on the cell the item will land in (a widget's outline is its full span). |
| Over an occupied cell for 150 ms | The occupant slides to where the collision rule sends it; the outline shows the freed cell. Moving off before the drop slides it back. |
| Over an occupied cell in a full container for 150 ms | White outline on the cell as usual; the occupant shrinks to 0.7x and fades to 40 % in place, to show it will make way. Moving off restores it. |
| Over a widget | Outline in the error colour. |
| In an edge zone for 400 ms | Tick, page flips (250 ms). Repeats every 600 ms while held. Past the last page, a new blank page appears; it is removed if the drop lands elsewhere. Frequent is the leftmost page, so no flip past it. |
| Over the dock | Dock slots open a gap where the item will go. Held 400 ms: tick, the dock's row slides up and becomes a drop area. |
| Over a drop target | Tick on entry; the target fills with its colour and the item shrinks to 0.8x over it. |
| Over the status bar or anywhere with no target | No outline. Dropping there cancels. |

### End

| Drop | Result | Command | Undo bar |
|---|---|---|---|
| On a free or freed cell | Item glides into the cell (200 ms). | move or place | No (it is in sight). |
| On a Frequent slot | Pins that app at that slot. From a place, the origin is emptied; from a list, it is a copy. | pin | No. |
| On an occupied cell in a full container | Item takes the cell; the occupant flies to its overflow place (200 ms), or fades out if that place is on another page. | move or place, plus move | Yes, when the occupant left the screen: "Chrome moved to the dock row" or "Chrome moved to page 3". Undo puts both back. |
| On a widget, or no target | Item flies back to its origin (200 ms); from a list it fades out. Reject haptic. | none | No. |
| On Remove | Item shrinks into the target (150 ms). | remove, or exclude | Yes: "Removed Maps". |
| On App info | Item flies back; app info opens. | none | No. |
| On Uninstall | Item flies back; the system uninstall prompt opens. | see Uninstall | No. |

A drag is cancelled, with the item flying back, by: the screen turning off, a call, a second
finger touching the screen, the home button (three-button navigation), or the app being
uninstalled mid-drag (then the item fades out instead).

An extra page left empty when a drag ends is removed at once, unless it is the only own page.

## Frequent

The Frequent page shows ranked apps; its order changes only while home is not in front, so a
drag on it is never fighting a reshuffle.
- **Pin:** popup Pin, or drop any app on a Frequent slot. The app holds that slot until unpinned;
  the ranking fills the others around it.
- **Unpin:** popup Unpin. The slot goes back to ranking at the next reorder (not while looking).
- **Move a pinned app:** drag it to another Frequent slot: re-pinned there (it is a place).
- **Drag an automatic app to an own page:** a copy is placed; Frequent is unchanged.
- **Exclude:** popup or Remove target. The app never appears in Frequent until restored in
  Settings > Frequent > Excluded.

## Hide

Hide is for apps the person never opens from the launcher (carrier apps, bloat that cannot be
uninstalled). Hidden apps leave the drawer, recents, Frequent and Calm's drawer. Apps the person
placed on a page or the dock stay there (they put them there on purpose; the popup offers Remove
for that). A hidden app still opens from search when its name is typed, marked as hidden, and its
popup there offers **Unhide** in place of Hide. Settings > Hidden apps lists them all, each with
Unhide. Hiding shows the undo bar.

## Rename

Rename is per app: the new name shows on home, in the drawer, in Calm and in search, and search
matches both names. A pinned shortcut is renamed on its own.
- A bottom sheet rises (200 ms) with one text field holding the current name, all selected, and
  the keyboard up. **Done** on the keyboard saves. **Reset** in the sheet restores the app's
  own name. Back or a tap outside cancels.
- An empty name saves as Reset. Names are one line; long ones ellipsize where shown.

## Uninstall

The system prompt confirms; dlauncher adds no dialog of its own. If the person confirms, the app's
slots are removed (they chose to remove it here, so no placeholder). If they cancel, nothing
changes. An app removed by other means (Play Store, settings, another phone) leaves placeholders,
as the design says. Uninstall has no undo; the system prompt is the guard. Work-profile apps go
through the same prompt for their profile; system apps show no Uninstall at all.

## Widgets

### Picking

From the arrange view's **Widgets** button, or an app's popup **Widgets** (filtered to that app).
A full-screen list grouped by app, A to Z, with a search field at the top (keyboard down until
tapped). Each widget shows its preview and its size in cells ("4 x 2").
- **Tap a widget:** placed on the page under the arrange view (or the page last seen) at the
  first free area that fits, top-left first; if none fits, on a new page after it.
- **Long press a widget (300 ms):** the list fades out (150 ms) and the widget is in the drag
  state over the pages, with the same rules as an app.
- Back closes the list.

### Binding and configuring

After the drop, the widget's frame sits in its cells with a quiet spinner.
1. **Bind:** if dlauncher is not yet allowed to bind this provider, Android's allow prompt shows
   (with "Always allow"). Deny: the frame disappears, nothing is recorded.
2. **Configure:** if the widget has a configure screen, it opens. Back or cancel: the frame
   disappears, nothing is recorded.
3. The widget fills in, and the place command is recorded. It is then selected with resize
   handles until the next touch elsewhere.

### Resizing and its popup

- **Long press a widget:** tick, lift. Move 12 dp: drag state. Release in place: resize frame
  with a handle on each edge, plus a small bar above it: **Remove**, **Settings** (only if the
  widget can be reconfigured), **App info**.
- **Drag a handle:** the frame follows the finger and snaps to whole cells, with a light tick per
  cell. It stops at the widget's minimum and maximum sizes, at the page edge, and at occupied
  cells (nothing is pushed). The widget re-lays out at each new size. Release records one resize.
- Tap outside, back or home closes the frame.

## Pinned shortcuts and widgets an app sends

When an app asks to add something to home (`requestPinShortcut`, `requestPinAppWidget`, for
example a browser's "Add to home screen"), dlauncher shows a bottom sheet over that app:

```
 +--------------------------------------+
 |  [ic]  Scan any QR                    |
 |        from Google Lens               |
 |                                       |
 |  Touch and hold to place it           |
 |                          [ Add ]      |
 +--------------------------------------+
```

- **Add:** placed at the first free cell of the last own page seen (a new page if all are full),
  the sheet closes, the person stays in the app, and the next time home shows, the undo bar says
  "Added Scan any QR". A widget goes through bind and configure as above.
- **Long press the preview:** home comes to the front in the drag state with the item; the drop
  decides where it goes. A cancelled drag drops nothing and declines the request.
- **Back, or a tap outside:** declines the request.

The request is accepted only when the item lands, so a cancel never leaves a half-made item.

## Pages and the arrange view

**Open:** long press empty space on any own page or on Frequent, or pinch in with two fingers.
Pages zoom out to 60 % (200 ms).

| Element | Gesture | Result |
|---|---|---|
| Page thumbnail | tap | Zoom in to that page; arrange view closes. |
| | swipe sideways | Scroll between pages. |
| | long press, drag sideways | Reorder pages; others slide aside. Frequent stays first. |
| | x | Remove the page with its items. Undo bar: "Removed page (6 items)". An empty page goes silently. |
| + page | tap | Add an empty page there and open it. |
| Undo | tap | Undo the last change (below). |
| Widgets | tap | Widget picker. |
| Wallpaper | tap | The system wallpaper picker. |
| Settings | tap | dlauncher settings. |
| Empty space | tap | Close, back to the centred page. |
| Back, home | | Close. |
| Items on a thumbnail | long press | Nothing; items are moved on the full-size page. |

Frequent has no x; turning it off is a setting (home-quick's call). The last own page has no x.

## Undo

Every change is a named command, and undo applies its inverse as a new command, so sync carries
an undo like any other change.
- **The undo bar** appears for changes that take something out of sight: remove, exclude, hide,
  remove a page, a shortcut added from another app. It sits just above the dock, says what
  happened and has **Undo**. It goes after 5 s, on the next change, or on a sideways swipe.
  Tapping Undo puts the item back where it was, animating into place (200 ms).
- **The undo stack** keeps the last 20 commands of this session, in memory, for everything,
  moves included (a move can shuffle other items, and the person may not remember where they
  were). It is reached from the arrange view's Undo, once per tap. It is lost when the launcher
  process ends; the layout itself is already saved.
- Not undoable: uninstall, a bind or configure the person cancelled (nothing was recorded), and
  changes that came in through sync from another phone.

Commands this spec relies on: move, place, remove, resize, pin, unpin, exclude, hide, unhide,
rename, add page, remove page, move page. The design names the first seven verbs; the rest must
be added to the layout model.

## Other items

| Item | Long press | Notes |
|---|---|---|
| Pinned shortcut | Popup: Rename, Remove, App info (of its app). Drag as usual. | Its app's shortcuts are not listed. |
| Placeholder (app not installed) | Popup: Play Store (its page, or a search by name), Web search, Remove. Drag as usual. | |
| Work-profile app | Same popup; App info and Uninstall act on the work profile. Its shortcuts come from the work profile. | Work apps paused: popup shows actions only; a tap launches nothing and the system's "turn on work apps" prompt shows. |
| Disabled or suspended app | Same popup without shortcuts. | |

## Edge cases

- **App uninstalled while its popup is open:** the popup closes. While dragged: the drag ends and
  the item fades out.
- **Shortcuts change while the popup is open:** ignored until the next open.
- **Full page and full dock:** the drop lands and the occupant moves to the overflow (see the
  collision rule), with an Undo bar when it leaves the screen. A full dock row overflows to the
  page he is on.
- **1 app or 400 apps:** nothing here depends on the count. The widget picker for 400 apps is a
  plain list with search.
- **Large font:** popup rows grow to fit one line of text and ellipsize; the action row stays
  icon-sized. Drop target labels ellipsize; their icons stay.
- **One hand on a tall phone:** shortcuts are nearest the finger; drop targets are at the top
  because the finger is already travelling with the item, and the edge zones sit under the thumb.
  Everything in the arrange view is in its lower half except Undo.
- **Gesture navigation:** a long press near the left or right edge still works, since Android
  gives the touch to the launcher until it moves sideways. During a drag the finger started on
  the screen, so system edge gestures do not fire; dragging to the bottom edge does nothing.
- **Dark and light:** the popup, drop targets, sheets and undo bar follow the system theme.
  Portrait only.

## Accessibility

- TalkBack: double-tap and hold acts as long press and opens the popup; each shortcut and action
  is a labelled button. Every item also carries custom actions, so nothing needs a drag: **Move
  to page...** (pick a page, lands in its first free cell), **Add to home** (from lists),
  **Remove**, **Pin**/**Unpin**, **Hide**, **Rename**, **App info**, **Uninstall**. Widgets add
  **Resize...** (wider, narrower, taller, shorter).
- Drop targets, popup actions and resize handles are at least 48 dp. Handles are drawn smaller
  but touched at 48 dp.
- Removed, hidden and undone announce themselves ("Maps removed. Undo available.").

## Motion

Every animation ends under the finger or at the item's new place, and a touch interrupts it
(jumping it to its end).

| Animation | Explains | Time |
|---|---|---|
| Item lifts to 1.1x with a soft shadow | It is now held | 150 ms |
| Popup grows from the item and fades in | Where it came from | 150 ms |
| Popup closes | | 100 ms |
| Drop targets slide down | They appeared because of the drag | 150 ms |
| Drawer slides down on drag | Home is underneath | 150 ms |
| Occupant slides aside, or back | Where it went | 200 ms |
| Page flip | Which way the page went | 250 ms |
| Dock row slides up or down | Where it lives | 150 ms |
| Item glides into its cell | Where it landed | 200 ms |
| Item flies back to origin | The drop was refused | 200 ms |
| Item shrinks into Remove | It is gone, and where to | 150 ms |
| Arrange view zoom out or in | Pages are the same pages, smaller | 200 ms |
| Resize snap per cell | The new size | 100 ms |
| Sheets (rename, add, undo bar) slide up | From the bottom edge | 200 ms (undo bar 150 ms) |

Left out: wobbling icons, a lift bounce, drop-target pulses, page-flip parallax.

## Haptics

Ticks only where a threshold is crossed:
- Long press recognised (the lift): `LONG_PRESS`.
- Page flip and dock row opening: `CLOCK_TICK`.
- Entering a drop target: `CLOCK_TICK`.
- Each cell step while resizing: `CLOCK_TICK`.
- Refused drop: `REJECT` (Android 11+; nothing on older).

No tick on a normal drop, on opening the popup beyond the lift, or on taps.

## Speed

- On touch down on an app, its shortcuts are fetched on the background executor (cached per
  package and profile, cleared on package and shortcut change events), so the popup shows in the
  frame the long press is recognised. If they are not back yet, the popup shows actions and the
  shortcuts fill in a frame later without moving the action row.
- The drop target bar and the popup are built once and reused.
- A command is applied to the model and drawn in the same frame; the disk write follows on the
  background executor.
- The widget picker shows names at once; previews load as rows scroll in.
- The arrange view draws thumbnails from the live pages, scaled; no screenshots.

## Left out, and why

- **Slide to select a shortcut** (Launcher3): gives movement two meanings. Tap instead.
- **Multi-select and moving several apps at once** (One UI "Select items"): rare, and drags at
  setup are a burst of single moves; a restore covers new-phone setup.
- **Folders:** left out by the design.
- **Fling to remove:** too easy to do by accident; drop on the target instead.
- **Pushing neighbours while resizing a widget:** complex and surprising; the frame stops at
  occupied cells.
- **A "Done" button or jiggle mode:** every state ends on its own.
- **Notification dots and notification previews in the popup:** badges are left out by design.
- **Lock layout setting:** undo covers accidents.

## Agreements with other screens

Assumptions the other specs must match; if one disagrees, this spec changes with it.

- **All surfaces:** a long press on an app means this popup, and moving 12 dp means this drag.
  No surface gives the long press another meaning. A long press on empty space opens the arrange
  view (Calm: see below).
- **home-quick.md:** pages are a grid of cells; Frequent is the leftmost page and cannot be
  removed or reordered here (switching it off is a setting there). The dock has 5 slots and a
  slide-up row; the row opens with a swipe up on the dock, and in a drag by holding over the dock.
  The home button returns to a default page that home-quick defines; edit mode never changes it.
  Pinch in on a page is free for the arrange view. The undo bar sits above the dock.
  A tap on a placeholder opens its Play Store page.
- **drawer.md:** a long press in the drawer, recents row or search results opens this popup with
  Hide; a 12 dp move slides the drawer away and continues the drag on home. Search finds hidden
  apps by typed name and marks them. Renamed apps sort and match by the new name, and also match
  the original.
- **calm.md:** Calm's app list is a place (the person chooses its apps), so dragging inside it
  reorders it vertically with the same collision rule, and dragging out of it to Remove takes an
  app off it. Calm's drawer is a list (copies, Hide). Calm has one page, so no edge flip and no
  arrange view; a long press on Calm's empty space opens Calm's own menu (Calm decides), which
  must include Settings. The popup is drawn as text in Calm's style with the same actions.
  Hidden apps are shared with Quick.
- **Layout model:** needs the commands unpin, exclude, hide, unhide, add page, remove page and
  move page, alongside the design's move, place, remove, resize, pin, hide, rename.

## Open questions for Sudipta

1. **Long press at 300 ms instead of Android's 400 ms?** Recommended: yes, 300 ms, and the system
   value when the person set a longer one in accessibility settings.
2. **Uninstalling from dlauncher removes the app's slots, rather than leaving placeholders?**
   Recommended: yes; placeholders are for apps that are not here yet, not ones you just removed.
3. **Rename per app (everywhere at once) rather than per slot?** Recommended: per app; one name
   for one app is the simpler model, and search matches both names.
4. **Hidden apps still found by search when typed?** Recommended: yes, marked as hidden; hiding
   is for clutter, not secrecy (that is the focus app's job).
5. **Dropping on an occupied cell: occupant moves to the old cell, rather than the whole grid
   reflowing?** Recommended: yes; only two items move, so nothing else jumps.
6. **Long press on empty space opens the arrange view (One UI's way) rather than a small menu
   (Microsoft Launcher's way)?** Recommended: the arrange view; it holds widgets, wallpaper and
   settings like the menu does, and also shows the pages being arranged.
7. **Keep an Exclude action for Frequent?** Recommended: yes; without it, an app you open from
   elsewhere (dialer from a notification) can hold a Frequent slot you want for something else.
8. **Undo stack lost when the launcher process ends?** Recommended: yes; the layout is saved at
   every change, and undoing yesterday's move is not a real need.
