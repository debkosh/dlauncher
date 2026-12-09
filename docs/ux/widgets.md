# dlauncher's own widgets

Sudipta: "we need some widgets like stuff which we can add from page edit screen... first few
widgets are world clock... show image single or a list which gets rotated on each home page
show... widgets can be expanded into the whole page".

Mocks: `mocks/widgets.html`, rendered as:
- `w-picker.png`: the picker from the pages view;
- `w-home.png`: a clock and a photo on a page;
- `w-resize.png`: a selected widget with its bar;
- `w-fullphoto.png` and `w-fullclock.png`: the two widgets filling a page.

These are dlauncher's own widgets, plain Views drawn by us. Android app widgets share the same
picker and every gesture, so there is one model; see "Android app widgets" below.

## Adding one

- The pages view's bottom bar gains **Widgets**, first in the row (`pages-view.md` planned this):
  Widgets, Wallpaper, Calm, Settings.
- It opens a sheet, **Add a widget**, with one card per widget: a live preview, a name, a line on
  what it does, and its sizes as chips ("2×1  4×1  5×2  Page").
- **Tap a card:** the widget goes on the centred page at its default size, in the first free area
  that fits, top-left first. If none fits, it goes on a new page after it. The view zooms in to
  that page, and the widget is selected (see Selected) so he can resize it at once.
- **Hold and drag a card:** the sheet fades out (150 ms) and the widget is in the drag state over
  the thumbnails, with the same rules as an app (`pages-view.md`). A drop snaps it to cells.
- Each widget that needs a choice asks right after it lands: the clock opens its city list, and
  Photos opens the system photo picker. Backing out of that choice still leaves the widget, in its
  empty state, which explains itself ("Tap to pick photos").

## Selected (resize and actions)

Mock: `w-resize.png`.

- **Long press a widget:** tick, lift. Moving 12 dp starts a drag; releasing in place selects it.
  This is the same as `app-actions.md`.
- **Selected** shows:
  - a 2 dp white frame with four 18 dp handles;
  - a bar above the frame (below it when the widget is in the top rows), holding:
    - **Fill page** (filled button);
    - the widget's settings: "Cities" for the clock, "Photos" for Photos;
    - **Remove**.
- **Drag a handle:** the frame snaps to whole cells with a light tick per cell. It stops at the
  widget's minimum size, at the page edge, and at occupied cells; nothing is pushed.
- **Fill page:** the widget grows to the whole page.
  - If apps or widgets are in the way, they move, in order, to a new page after this one.
  - The Undo bar says "3 apps moved to a new page", and Undo puts it all back.
  - On a page that is already full-page, the button reads **Shrink** and returns to the last
    size. Shrink also brings back the apps that Fill page moved, if they are still untouched on
    that overflow page and their cells are free; an overflow page left empty is removed.
- Tap outside, Back or Home deselects it.

## Full page

Mocks: `w-fullphoto.png`, `w-fullclock.png`.

- A full-page widget takes the whole grid area. It is drawn **edge to edge**: under the status bar,
  the page dots and the dock, which stay on top. The page is the widget.
- A full-page Photos page is a photo frame. The photo fills the screen, so it works like a
  wallpaper for that one page.
- The page still behaves as a page:
  - swiping turns it;
  - a long press anywhere on it selects the widget, since there is no empty space left, and the
    bar offers Shrink;
  - a long press on the page dots or the dock band opens the pages view.

## World clock

| Size | Shows |
|---|---|
| 2×1 | One city: time, name. |
| 4×1 | Up to 3 cities in a row: time, name. |
| 5×2 (default) | His local time large (44 sp, light), "Bengaluru · Wed 9 Dec", then up to 4 cities: time, name, and the difference ("+3:30", "−10:30"). |
| Page | Up to 6 rows: name, "Today · 5 h 30 m behind" or "Tomorrow · 3 h 30 m ahead", and a 46 sp time on the right. His local time is first, marked "here". |

- **Cities** (the bar's settings button, or the first add) opens a full-screen list:
  - his cities in order, each with a drag handle and a remove ✕;
  - an **Add city** search at the top. It searches city names from the time-zone database (ICU's
    exemplar cities for each `ZoneId`) and accepts country names as well ("india" finds Kolkata
    and lists it as "India").
- Up to 4 cities on 5×2, 6 on Page; extra cities show on the larger size only.
- **Look:** white text on a 18 % black, 8 dp-blurred card with 24 dp corners. It has no card at Page
  size, where text sits straight on the wallpaper with a soft shadow and follows the home ink
  (`home-quick.md`). 12- or 24-hour format follows the phone's setting; in 12-hour every time
  carries a small AM or PM (60 % size). On 5×2, a city on another day reads "+3:30 · Thu".
- **Names:** searching a country adds its main city ("Tokyo", subtitle "Japan"). His own line
  shows the country when his zone is its country's only one ("India"), else the city.
- **Tap:** opens the phone's clock app (`AlarmClock.ACTION_SHOW_ALARMS`).
- **Updates** on each minute tick (`ACTION_TIME_TICK` while home is in front), and when the time
  zone or the time changes.

## Photos

| Size | Shows |
|---|---|
| 2×2 (default) | The photo cropped to fill, 24 dp corners. |
| 5×3, any size | The same, at that size. |
| Page | The photo edge to edge, no corners. With more than one photo, a small position strip (5 dots at most) sits above the page dots for 1.5 s after it changes. |

- **Photos** (the bar's settings button, or the first add) opens Android's photo picker
  (`PickMultipleVisualMedia`, images only).
  - It needs no storage permission. Keep each pick with `takePersistableUriPermission`.
  - One photo shows that photo; several make an album.
  - Settings for an album, in a small sheet:
    - **Order:** Shuffle (default) or In order;
    - **Change photos:** opens the picker again, with the current ones kept.
- **Rotation, his words: "a list which gets rotated on each home page show":**
  - The next photo is chosen each time the page comes into view: home comes to the front on that
    page, or he swipes to it.
  - The change happens while the page is out of view, so he never watches it switch; the new photo
    is simply there when he arrives.
  - Shuffle never shows the same photo twice in a row, and goes through them all before repeating.
- **Tap:** opens the photo in the gallery (`ACTION_VIEW` on its URI).
- **Decoding:** at the widget's pixel size with `ImageDecoder` and a target size, off the main
  thread; the next photo is decoded ahead so the change costs nothing.
- **A photo deleted from the phone** is dropped from the album silently. If none are left, the
  widget shows its empty state.

## Android app widgets

Sudipta: "our widgets do not show android widgets". The widgets every app offers (Calendar, Gmail,
Keep, weather, music players) sit in the same picker and follow the same gestures as ours. This
replaces the older picker text in `app-actions.md` ("Widgets"); its binding steps still hold.

### Picker

- **Grouped by app, not one long list.** A long list of 200 widget previews is hard to scan; people
  look for the app first.
- **dlauncher** comes first, expanded, with World clock and Photos. Then one row per app that has
  widgets, A to Z: 40 dp icon, name, and a count ("3 widgets"), collapsed.
- **Tap an app row:** it expands in place (150 ms) to show its widgets as cards: the preview
  (`previewLayout` on Android 12 and up, else `previewImage`, else the app icon on a plain card),
  the widget's label, its description if it has one (Android 12 and up), and a size chip in our
  cells ("4×2"). Only one app is open at a time; opening another closes the last.
- **Search field** at the top, keyboard down until tapped. It filters by app name or widget label;
  while it has text, every matching app is shown expanded.
- **From an app's popup, Widgets** opens the picker with only that app, expanded.
- **Tap a card:** placed as for ours: first free area that fits on the centred page, else a new page
  after it.

### Placing: allow and configure

1. The first time for each provider, Android asks "Allow dlauncher to create widgets and access
   their data?" (`ACTION_APPWIDGET_BIND`), with "Always allow". Deny places nothing.
2. If the widget has a configure screen, it opens next. Cancel places nothing and frees the id.
3. It is then selected, as ours are. (No loading preview: widgets fill in within a frame or two,
   so a dimmed preview only flashed.)

### Size

- Default size: `targetCellWidth` and `targetCellHeight` on Android 12 and up. Otherwise, take
  `minWidth` and `minHeight` and round up to our cells.
- Resize follows `resizeMode`, `minResizeWidth/Height` and, on Android 12 and up, `maxResizeWidth/
  Height`.
- Report every size change with `updateAppWidgetSize` (a list of sizes on Android 12 and up), so
  responsive widgets pick the right layout.
- **Fill page** shows only when the provider's limits allow the whole grid.

### Look

- **No frame of ours.** App widgets draw their own background and corners. On Android 12 and up,
  when the widget marks its background (`@android:id/background`), clip it to the system's widget
  radius, as Launcher3 does. Older widgets draw as they are, with an 8 dp inset inside their cells
  so they don't touch their neighbours.
- Home ink does not apply; app widgets follow the system theme and its dynamic colours.

### Failure states

- **Can't load** (the provider throws, or the host gets the error view): a card in our clock-card
  style with the app icon, "Can't load Gmail widget", and "Tap to try again". The tap rebinds it.
  The long press still selects it, so it can be removed.
- **App uninstalled:** the widget is removed, with "Removed the Gmail widget" and no Undo (the app
  is gone).
- **App disabled or on unmounted storage:** the same card, reading "Not available", greyed; it
  comes back on its own when the app does. Android deletes the old widget id when an app is
  disabled, so it comes back under a new id in the same cells.

### Touch

- Taps, scrolls and buttons go to the widget.
- A long press anywhere on it selects it (frame, handles, bar), as with ours. Its scrolling lists
  still scroll, because only a still press becomes a long press.
- A sideways swipe turns the page, unless the widget scrolls sideways itself.
- The bar's settings button ("Settings") appears only when the widget is reconfigurable
  (`WIDGET_FEATURE_RECONFIGURABLE`); it opens its configure screen.

### Building notes

- One `AppWidgetHost`. It starts listening in `onStart` and stops in `onStop`.
- The layout model stores the `appWidgetId` and the provider. On start, a stored id with no bound
  provider is dropped.
- App widgets are the second implementation of the `Widget` interface, behind the same select,
  resize and drag code.

## Gestures summary

| Where | Gesture | Result |
|---|---|---|
| Widget | tap | Its action: clock app, or the photo in the gallery. |
| Widget | long press, release | Select: frame, handles, bar. |
| Widget | long press, move 12 dp | Drag, as an app (edge-flip, drop bar with Remove). |
| Handle | drag | Resize in whole cells. |
| Bar | Fill page / Shrink | Whole page, or back to the last size, with Undo when apps move. |
| Full-page widget | swipe sideways | Turn the page, as always. |

## Motion

- Select: the frame and bar fade in, 150 ms.
- Resize: the frame snaps cell to cell, 100 ms per step, standard easing.
- Fill page and Shrink: 250 ms, emphasized. Moved apps fade out in 150 ms.

## Building notes

- One `Widget` interface for our own widgets:
  - `kind`, `minSize`, `defaultSize`;
  - `view(context)`;
  - `onShown()`, which Photos uses to advance;
  - `settings(activity)`.
- The layout model records a widget as a placed item with its span and a small JSON of its own
  state: cities, or photo URIs plus order and position.
- `onShown()` fires from the page scroll's settle and from home's onResume, only for the page in
  view.
- Android app widgets are the second implementation behind the same interface (see above).

## Left out

- **Weather, calendar, notes:** later; each is a card in the same picker when it ships.
- **Analog clock faces:** digital reads faster; one look keeps the page calm.
- **Rotation on a timer:** he asked for "on each home page show", which also costs no battery.
