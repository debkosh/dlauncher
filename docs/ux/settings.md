# Launcher settings

This replaces the plain list in `SettingsActivity`, whose values cycle on tap. Sudipta's words: "the
setting page looks very unpolished... the controls are unintuitive", and he asked for page dots,
wallpaper, wallpaper sliding with pages, and an icons section (size, shape and so on), and to keep
settings functionally minimal.

It follows Microsoft Launcher's model (a main page of sections, each opening one sub-page) and the
rules in `principles.md` section 8.

Mocks: `mocks/settings.html`, rendered as `mocks/main-dark.png`, `home-dark.png`, `home-undo.png`,
`icons-dark.png`, `wp-gallery.png`, `drawer-dark.png`,
`style-dark.png`, `about-dark.png` and `main-light.png`.

## What makes it feel right

1. **Change things where they live first.** A long press on empty home opens the pages view, with
   Widgets, Wallpaper, Calm and Settings; a long press on an app gives its own actions. Settings
   holds only what has no natural place to touch.
2. **Every control previews its result.** The Home screen and Icons pages keep a live preview pinned
   at the top, which redraws within one frame of a change. The Wallpaper page shows the picture
   sliding behind a page window.
3. **Show, don't name.** Icon size is five squares of growing size; shape is the five shapes.
   Words appear only where a picture can't say it (Auto).
4. **The right control, never cycling.** Switches for on and off; segmented buttons for 2 to 5
   choices (one tap selects and applies); a page of its own for lists (Hidden apps). No dropdowns,
   no dialogs of radio buttons.
5. **Changes apply at once.** No Save and no restart. A change that moves his apps (fewer columns or
   rows) applies, then offers Undo for 4 seconds.
6. **Each subtitle says the current state**, on the main page and on rows where the title alone
   doesn't. Rows whose control already shows the value have no subtitle.
7. **Functionally minimal (Sudipta).** A setting earns its row only if he would change it and the
   launcher can't choose well for him. 19 settings in all. Anything else waits until he asks for it;
   see "Cut to stay minimal" below.

## How to get here

- The **Settings** button in the pages view (long press on empty home).
- The tune icon in the drawer's top bar (`drawer-top-bar.md`).

There is no launcher icon for settings.

## Main page

Mock: `main-dark.png`, `main-light.png`.

| Section | Hue (dark glyph / light glyph) | Glyph | Subtitle (current state) | Tap |
|---|---|---|---|---|
| Home screen | blue `#7FADFA` / `#1F63D6` | home | "5 × 6 grid, page dots, Frequent page" | Home screen page |
| Icons | teal `#66D9E8` / `#0B7285` | a squircle | "Medium, squircle, names shown" | Icons page |
| Wallpaper | red `#F48A8A` / `#C93B3B` | image | "Moves with pages" or "Stays still" | Wallpaper page |
| App drawer | amber `#F7B955` / `#B86E00` | apps | "Letter strip, 3 hidden apps" | App drawer page |
| Style | violet `#BB97F5` / `#7240D6` | palette | "Quick: icons, dock and Frequent" or "Calm: names only" | Style page |
| Phone settings | grey `#B4B7BF` / `#5D6069` | settings | "Opens Android settings", with an "open in new" glyph at the row's end | `Settings.ACTION_SETTINGS` |
| About and updates | green `#5FCB8B` / `#1E8A4A` | info | "<version> dev, updates automatically", or "... updates off" | About page |

- **Title:** "Launcher settings", 28 sp, in a 96 dp bar, bottom-aligned, 16 dp side margin.
- **Row:** 72 dp tall, 16 dp side padding. A 40 dp circle filled with the hue at 16 % alpha holds a
  24 dp glyph in the hue. Then a 16 dp gap, the title (16 sp, on-surface) and the subtitle (14 sp,
  on-surface-variant). Ripple on press. No dividers and no chevrons.
- **Banner**, only while dlauncher is not the default home: a 20 dp-corner card in
  primary-container with a title, a subtitle and a filled **Set** button that calls
  `DefaultHome.request`. Once dlauncher is home, it is gone and leaves no row behind.
- **Colours:** dark `#111318`, light `#F8F9FC`, following the system theme. Edge to edge, with
  status and navigation bar icons that match. The list scrolls under the navigation bar.

## Sub-page frame

- A 64 dp top bar with a 48 dp back arrow and a 22 sp title.
- Rows are 56 dp, or 72 dp with a subtitle. A 24 dp glyph in on-surface-variant sits at 16 dp, and
  the text starts at 56 dp.
- Section headers (12 sp caps, primary colour, 0.06 em tracking) only where a page has two or more
  groups.
- **Pinned preview:** on Home screen and Icons, the preview sits under the top bar and does not
  scroll; the rows scroll under it.
- **Segmented:** 36 dp tall, 20 dp corners, segments at least 44 dp wide, the selected one filled
  with secondary-container. Visual segments are 48 dp wide (44 dp for the five shapes).
- **Switch** at the row's end. Tapping anywhere on the row flips it.

### Home screen

Mocks: `home-dark.png`, and `home-undo.png` after picking 4 columns.

**Preview (pinned):** a 240 dp card, 16 dp margins, 20 dp corners. It is the real home page drawn
small: his wallpaper, his apps in his grid with names, the page dots and the dock. It redraws on any
change on this page or the Icons page. Tapping it does nothing.

| Group | Row | Control | Values, default first | Subtitle | Pref |
|---|---|---|---|---|---|
| Layout | Columns | segmented | **Auto**, 4, 5, 6 | "Auto fits your screen" | `columns` (0 = Auto) |
| | Rows | segmented | **Auto**, 5, 6, 7 | | `rows` (0 = Auto) |
| | Spacing | segmented | Spacious, **Standard**, Compact | | `spacing` (new) |
| | Page dots | switch | **on** | | `pageDots` (new) |
| Frequent | Frequent page | switch | **on** | "Your most used apps, after home" | `frequentPage` |
| | Usage access | row | | "On: counts every app you open", or "Off: counts only apps opened here"; tap opens `UsageAccess.open` | |
| Wallpaper | Dim | slider | **Off**, up to 100 % | | `wallpaperDim` (0 to 0.6) |
| | Blur | slider | **Off**, up to 100 % | "On dlauncher scenes" | `wallpaperBlur` (0 to 1) |
| | Label shadows | segmented | Off, **Soft**, Strong | "Under names and text on the wallpaper" | `labelShadow` |

- **Fewer columns or rows:** apps that no longer fit move, in order, to a new page after the last
  one. A snackbar says "4 apps moved to a new page" with **Undo** for 4 seconds; Undo restores the
  old value and every app's place. More columns or rows move nothing, so there is no snackbar.
- **Auto and Spacing** (`home-spacing.md`): Auto columns and rows are worked out from the screen
  and the Spacing choice, so Spacing is the one knob for density; a number pins that count.
- **Page dots off:** the dot strip is gone and its 16 dp go to the grid's bottom margin; the row
  count does not change.
- **Usage access** shows only while the Frequent page is on.
- **Dim and Blur** (`wallpapers.md`) are the launcher's, one for every wallpaper. Dim at 100 % is
  60 % black: a dlauncher scene dims itself, and home lays a scrim over any other wallpaper. Blur
  works on dlauncher scenes only. Each is saved once the finger rests.

### Icons

Mock: `icons-dark.png`.

**Preview (pinned):** a 128 dp card with five of his own home apps at the chosen size, shape and name
setting, on his wallpaper. It redraws within a frame of any change, so he can tap through
the shapes and watch them change.

| Row | Control | Values, default first | Pref |
|---|---|---|---|
| Size | visual segmented: five rounded squares at 10, 13, 16, 19 and 22 dp | 40, 46, **52**, 58, 64 dp | `iconSize` (dp; any other value means 52) |
| Shape | visual segmented: "Auto", then a circle, squircle, rounded square and square, each 18 dp | **Auto**, Circle, Squircle, Rounded, Square | `iconShape` (new) |
| Names under icons | switch | **on** | `iconNames` (new) |

- **Shape** applies to adaptive icons: draw the foreground and background layers through the chosen
  path. Circle is a circle; Squircle is a superellipse (n = 4); Rounded is 22 % corners; Square is
  6 % corners. **Auto** uses the system mask (`AdaptiveIconDrawable.getIconMask()`), so it matches
  the phone. A legacy (non-adaptive) icon is drawn shrunk to 80 % on a white plate in the chosen
  shape, so every icon on the page shares one outline.
- **Names under icons off** hides labels on home and Frequent (the dock never has them); the drawer keeps
  its names (it is a list to read). The row pitch does not change, so the grid stays where it is.
- These apply to every place an icon shows on home, the dock, Frequent and the popup header.

### Wallpaper

Mock: `wp-gallery.png` (`wallpapers.md`).

Top to bottom:
1. **Now:** his current wallpaper as a 150 dp card.
2. **Moves with pages:** the switch below.
3. **Made for you:** the scenes drawn by dlauncher in gulal colours (`wallpapers.md`).
4. **Your photos or the phone's:** a row that opens the system chooser (`wallpaperPicker`,
   `Intent.ACTION_SET_WALLPAPER`).

| Row | Control | Values, default first | Subtitle | Pref |
|---|---|---|---|---|
| Moves with pages | switch | **on** | "Slides as you turn pages" | `wallpaperScroll` (new) |

- **Moves with pages on:** on every scroll frame, call
  `WallpaperManager.setWallpaperOffsets(windowToken, x, 0.5f)` with `x = scrollX / (pageWidth ×
  (pages − 1))`, clamped to 0..1, and `setWallpaperOffsetSteps(1f / (pages − 1), 1f)`. With one
  page, x is 0.5. The Frequent page counts as a page. Off: x stays 0.5. Only a wallpaper wider than
  the screen visibly moves (most system wallpapers and live wallpapers are); a screen-width photo
  stays still, which is the system's doing, not ours.
### App drawer

Mock: `drawer-dark.png`.

| Row | Control | Default | Subtitle | Pref |
|---|---|---|---|---|
| Letter strip | switch | on | "Jump to a letter from the right edge" | `strip` |
| Keyboard on open | switch | off | "On: type at once", or "Off: tap search to type" | `keyboardOnOpen` |
| Hidden apps | chevron row | | "None", or "3: Bixby, Galaxy Store, Samsung Free" (the first three, then "+N") | |

**Hidden apps page:** one 56 dp row per hidden app, with its 40 dp icon, its name and an **Unhide**
text button. Unhide takes effect at once; the row slides out in 150 ms with a 4-second Undo
snackbar. Empty: one line, "Hide an app from its long-press menu."

### Style

Mock: `style-dark.png`.

- Two choice cards side by side, 20 dp corners, 2 dp outline that turns primary when chosen:
  **Quick** (a 150 dp preview of icons on the wallpaper, "Icons, dock, Frequent") and **Calm** (a
  150 dp black preview with the clock and four names, "Names only, quiet"). A tap switches at once.
- A *Calm* header, then **Names**: segmented 4, 5, **6**, 7, 8 (`calmCount`), and **Names on the
  right**: switch, off, "Easier for the right thumb" (`calmRight`). They always show, so he can set
  Calm up before switching.

### About and updates

Mock: `about-dark.png`.

| Row | Control | Notes |
|---|---|---|
| Automatic updates | switch | "Dev checks every 5 minutes, Stable every 30". Dev checks every 5 minutes while the phone is awake, and also each time home comes to the front if the last check is over a minute old; Stable checks every 30 minutes. |
| Channel | segmented Dev, Stable | "Dev gets every build of main" or "Stable gets tested releases". |
| Export | row | "Saves apps, home and settings to a file". Opens the system save picker with `dlauncher-<phone>-YYYY-MM-DD.jsonl` (one synckosh item per line, design.md "A new phone"); then the snackbar "Exported". |
| Import | row | "Sets up this phone from an exported file". Opens the system open picker, then sets this phone up from the file (design.md). If the other phone used one of our scenes, Android's own wallpaper screen opens to confirm it. Then the snackbar "Imported from Galaxy A55. 12 apps to install" carries **Undo** for 10 seconds, not 4, since it replaces everything; Undo leaves the wallpaper. Files from before exports carried the apps still import. A wrong file: "That file isn't a dlauncher export", and nothing changes. |
| Version `<full version>` | text button **Check** | "Up to date, checked 2 minutes ago", "Checking…", or "0.0.15 ready, installing". |
| Source and licence | row | "github.com/debkosh/dlauncher, MIT"; tap opens the URL. |

When the updater is missing from the build, the first two rows are absent and the version row has
no Check button.

## Gestures on these pages

| Where | Gesture | Result |
|---|---|---|
| Section row | tap | Push the sub-page: 250 ms, 30 % slide from the right plus a fade in, standard easing. |
| Any row | long press | Nothing. |
| Sub-page | back, or the arrow | Pop: 200 ms, reversed. |
| Main page | back | Close settings, back to where he came from. |
| Anywhere | home | Settings closes; home shows his home page. |

## Edge cases

- **Large font (1.3×):** rows grow and subtitles wrap; segmented controls never wrap. If a row's
  title and its control don't fit side by side, the control drops under the title, right-aligned.
- **Usage access revoked while open**: onResume rebuilds the
  rows.
- **Portrait only**, as everywhere.

## Cut to stay minimal

Each was in the first draft. Each comes back only if he asks for it.

| Cut | Why it can go |
|---|---|
| Lock layout | Moving an icon needs a long press and a drag, so accidents are rare, and Undo covers them. |
| Status bar on or off | The phone's own default is right; hiding it saves 24 dp nobody misses. |
| Name size | Follows the phone's font size already. |
| Themed icons | Shape already gives a uniform look; themed is a second look to maintain. |
| Recent row switch | The recent row is what the drawer is for; always on. |
| Gestures section (swipe down choice, double tap to lock) | Swipe down opens notifications as on every phone; lock needs an accessibility service, too much for one gesture. |

## Left out, and why

- **Search:** 19 settings don't need it.
- **Icon packs:** a long list of third-party formats for little gain; Shape covers the
  common wish for a uniform look. Revisit if he asks.
- **Drawer sort and columns:** the drawer is A to Z with a recent row; nobody changes it.
- **Calm schedule, Reset:** not built. Each gets its row when it ships, with no placeholder before.
- **A passphrase on the backup file and live sync** (synckosh): next steps; their rows join About
  when they ship.
- **Dock settings:** the dock is five slots filled by role, changed by dragging; no settings yet.

## Build notes

- Plain Views. One `SettingsActivity`; sub-pages are views swapped in a `FrameLayout` with a small
  back stack, so the push is our own animation.
- Glyphs as vector drawables copied from Material Symbols (Apache 2.0), 24 dp, tinted in code.
- The previews draw with the same `Cell` and `Grid` code as home, at scale, so they can never drift
  from the real thing.
- New prefs: `spacing`, `pageDots`, `iconShape`, `iconNames`, `wallpaperScroll`, `wallpaperDim`,
  `wallpaperBlur`, `labelShadow`. No migration: absent means the default.
