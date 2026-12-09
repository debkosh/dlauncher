# Launcher settings

This replaces the single plain list in `SettingsActivity`. It follows Microsoft Launcher's model (a
main page of sections, each with a coloured icon and a one-line subtitle, opening a sub-page) and
the rules in `principles.md` section 8.

Mocks: `mocks/settings.html`, rendered as `mocks/main-dark.png`, `home-dark.png`, `drawer-dark.png`,
`style-dark.png`, `about-dark.png` and `main-light.png`.

## Jobs, most frequent first

1. Change how home looks: columns, rows, icon size, the Frequent page. Weekly at first, then rarely.
2. Change the drawer: the letter strip, the keyboard, unhiding an app.
3. Switch between Quick and Calm.
4. Jump to Android settings or the wallpaper picker. Both are shortcuts to other apps.
5. Check the version, the channel and updates.

## How to get here

- The pages view's **Settings** button (`pages-view.md`).
- The gear in the drawer's top bar (`drawer-top-bar.md`).
- The gear in the dock's row.

There is no launcher icon for settings. The app icon in the drawer opens home, as it does now.

## Main page

```
 status bar
 Launcher settings                 28 sp, 96 dp bar, title bottom-aligned, 16 dp side margin
 ┌───────────────────────────────┐
 │ dlauncher isn't your home yet │ banner, only while not the default home
 │ The home button still ...  [Set]
 └───────────────────────────────┘
 (◉) Home screen                   72 dp rows
     Grid, icon size, Frequent page
 (◉) App drawer
     Letter strip, keyboard, hidden apps
 (◉) Style
     Quick: icons, dock and Frequent      <- current state
 (◉) Wallpaper
     Pick a photo or a system wallpaper
 (◉) Phone settings
     Opens Android settings
 (◉) About and updates
     0.0.14 dev, updates automatically    <- current state
```

| Section | Hue (dark glyph / light glyph) | Glyph (Material Symbols) | Subtitle | Tap |
|---|---|---|---|---|
| Home screen | blue `#7FADFA` / `#1F63D6` | home | Grid, icon size, Frequent page | Home screen sub-page |
| App drawer | amber `#F7B955` / `#B86E00` | apps | Letter strip, keyboard, hidden apps | App drawer sub-page |
| Style | violet `#BB97F5` / `#7240D6` | palette | "Quick: icons, dock and Frequent" or "Calm: names only" | Style sub-page |
| Wallpaper | red `#F48A8A` / `#C93B3B` | image | Pick a photo or a system wallpaper | `Intent.ACTION_SET_WALLPAPER` chooser |
| Phone settings | grey `#B4B7BF` / `#5D6069` | settings | Opens Android settings | `Settings.ACTION_SETTINGS` |
| About and updates | green `#5FCB8B` / `#1E8A4A` | info | "<version> dev, updates automatically", or "... updates off" | About sub-page |

- **Row:** 72 dp tall, 16 dp side padding. A 40 dp circle filled with the hue at 16 % alpha
  (`0x29`), holding a 24 dp glyph in the hue. 16 dp gap, then the title (16 sp, on-surface) over the
  subtitle (14 sp, on-surface-variant). Ripple on press. No dividers and no chevrons.
- **Banner** (only while dlauncher is not the default home): a 20 dp-corner card in the
  primary-container colour, with a title, a subtitle, and a filled **Set** button that calls
  `DefaultHome.request`. Once dlauncher is home, the banner is gone, with no row left in its place.
- **Colours:** dark background `#111318`, light `#F8F9FC`. Follow the system theme. The status bar
  and navigation bar are drawn over the page (edge to edge), with icons that match the theme: light
  icons on dark, dark icons on light. The list scrolls under the navigation bar, with bottom padding
  equal to its height.
- **Order:** as in the table. Home screen first, since it is used most. The two shortcuts out of
  the launcher come after the launcher's own sections.

## Sub-pages

All sub-pages share one frame:
- a 64 dp top bar with a 48 dp back arrow and a 22 sp title;
- 56 dp rows, or 72 dp when there is a subtitle;
- a 24 dp glyph in on-surface-variant at 16 dp, with the text starting at 56 dp.

A section header (12 sp, primary colour, 0.06 em tracking) appears only where a page has a second
group. Changes apply at once: no Save, no snackbar.

Controls:
- **Segmented** for 2 to 5 short values: 36 dp tall, 20 dp corners, segments at least 44 dp wide,
  the selected one filled with secondary-container. A tap selects and applies.
- **Switch** at the row's end. Tapping anywhere on the row flips it.
- **Chevron row** opens a list (Hidden apps).

### Home screen

| Row | Control | Values | Notes |
|---|---|---|---|
| (preview) | none | | A 150 dp card at the top showing the real home page drawn small: the wallpaper and the icons as dots, or as real icons at 22 dp. It redraws when any row below changes. Tapping it does nothing. |
| Columns | segmented | 4, 5, 6 | Default 5. |
| Rows | segmented | 5, 6, 7 | **New.** Default from `principles.md` section 4: 6 on his phone. Subtitle "Fewer rows, more room". |
| Icon size | segmented | S, M, L | S 48 dp, M 56 dp, L 64 dp. Default M. |
| *Frequent* header | | | |
| Frequent page | switch | | Subtitle "Your most used apps, after home". |
| Usage access | row | | Subtitle "On: counts every app you open", or "Off: counts only apps opened here". Tap opens `UsageAccess.open`. Shown only while the Frequent page is on. |

### App drawer

| Row | Control | Subtitle |
|---|---|---|
| Letter strip | switch | Jump to a letter from the right edge |
| Keyboard on open | switch | "On: type at once", or "Off: tap search to type" |
| Hidden apps | chevron row | "None", or "3 apps: Bixby, Galaxy Store, Samsung Free" (the first three names, then "+N") |

**Hidden apps list:** one 56 dp row per hidden app, with its 40 dp icon, its name, and a text
button **Unhide** at the end. Unhide takes effect at once; the row slides out in 150 ms with a
4-second Undo snackbar. When the list is empty, show one line: "Hide an app from its long-press
menu."

### Style

- Two choice cards side by side, each 20 dp corners with a 2 dp outline that turns primary when
  chosen:
  - **Quick**: a 150 dp preview of icons on the wallpaper, subtitled "Icons, dock, Frequent".
  - **Calm**: a 150 dp black preview with the clock and four names, subtitled "Names only, quiet".
- A tap on a card switches at once.
- A *Calm* header, then the Calm rows:
  - **Names**: segmented 4, 5, 6, 7, 8.
  - **Names on the right**: switch, subtitled "Easier for the right thumb".
- The Calm rows always show, so he can set Calm up before switching.

### About and updates

| Row | Control | Notes |
|---|---|---|
| Automatic updates | switch | Subtitle "Installs new builds in the background". |
| Channel | segmented Dev, Stable | Subtitle "Dev gets every build of main" or "Stable gets tested releases". |
| Version `<full version>` | text button **Check** | Subtitle "Up to date, checked 2 minutes ago", "Checking…", or "0.0.15 ready, installing". |
| Source and licence | row | "github.com/debkosh/dlauncher, MIT"; tap opens the URL. |

When the updater is missing from the build, the first two rows are absent and the version row
shows no Check button.

## Gestures

| Where | Gesture | Result |
|---|---|---|
| Section row | tap | Push the sub-page: 250 ms, a 30 % slide from the right plus a fade in, standard easing. |
| Any row | long press | Nothing (no hidden menus). |
| Sub-page | back, or the arrow | Pop: 200 ms, reversed. |
| Main page | back | Close settings, back to where he came from (home, or the drawer). |
| Anywhere | home | Settings closes; home shows his home page. |
| Banner | tap Set | The system's default-home prompt. |

## Edge cases

- **Large font (1.3×):** rows grow to fit and subtitles wrap to two lines; the segmented control
  never wraps.
- **Usage access revoked while open:** onResume rebuilds the rows, so the subtitle updates.
- **Rotation:** portrait only, as everywhere.

## Left out, and why

- **Search launcher settings:** about 15 settings don't need search (principles section 8).
- **Gestures, Dock and Backup sections:** not built yet. No placeholder screens. Each gets its
  section when it ships: Gestures after Style, Backup after About.
- **An "Advanced" page:** nothing is advanced yet.
- **Account or avatar header:** there are no accounts.

## Build notes

- Plain Views, as now. One `SettingsActivity`, with sub-pages as views swapped in a `FrameLayout`
  and a small back stack, so there are no extra activities and the push is our own animation.
- Glyphs as vector drawables copied from Material Symbols (Apache 2.0), 24 dp, tinted in code.
- `Rows` is a new pref, `rows`, an int with a default of 0, meaning "fit by the 104 dp minimum
  pitch, at most 7". Home uses it in place of `Grid.rowsThatFit`.
