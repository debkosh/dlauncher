# Drawer

The list of every app, opened by a swipe up from home. One drawer with two looks: **icons**
(Quick surface) and **names only** (Calm surface). Behaviour is the same in both; only the cells
differ, and the Calm differences are listed in their own section.

## Jobs, by how often

1. **Open an app that is not on home or the dock.** Usually one opened recently ("something which
   is not frequent"), else one found by name. Target: one swipe plus one tap, or one swipe plus a
   few letters plus Enter.
2. **Open an app found by its place in A to Z**, when the name is half remembered or the icon is
   easier than spelling. The letter strip gets there in one touch.
3. **Place an app on home** (long press, drag). Weekly at most.
4. **App actions** (info, uninstall, hide, shortcuts). Rare.
5. **Reach hidden apps, missing apps, drawer settings.** Rare; one menu away.

## Decision: the keyboard stays down on open

The drawer opens with the keyboard **down**; one tap on the search bar brings it up. A setting,
"Keyboard on open", turns it up by default, and onboarding sets it when the answer to "How do you
find an app?" is "by typing".

Why, from his actual use:
- His frequent apps are already one tap away on the Frequent page and the dock. The drawer is for
  the rest, and the most common case of "the rest" is an app he opened recently from somewhere
  else. That case is the recent row: swipe, tap, done. A keyboard would spend 200 ms or more
  sliding up for nothing, and on Samsung the keyboard often comes in late and shifts the layout
  under the finger that is already moving to the recent row.
- His second habit is the letter strip. With the keyboard up, the lower half of the strip (about
  N to Z) and most of the grid are covered, so both of his habits would first need the keyboard
  dismissed.
- Searching costs one extra tap, on a bar that is in plain sight. When he does type, Enter
  launches the top match, so the keyboard trip still ends in one gesture.

The design doc's line "search at the top with the keyboard up" becomes this setting, default off.

## Layout (Quick, icons)

```
 status bar
┌──────────────────────────────────────┐
│ 🔍 Search apps                    ⋮  │  search bar, 48 dp, 12 dp from top
├──────────────────────────────────────┤
│  [M]   [P]   [W]   [S]   [Y]         │◷  recent row: 5 most recent, not on
│ Maps  Paytm  Wise  Swiggy YouTube    │A    home's Frequent page or dock
│──────────────────────────────────────│B  divider
│ ⓘ 12 apps to install              ›  │C  only after a restore, while any missing
│  [ ]   [ ]   [ ]   [ ]   [ ]         │D
│ Adobe  Airtel Amazon Authy  Axis     │E  A to Z, 5 columns, one-line labels
│  [ ]   [ ]   [ ]   [ ]   [ ]         │…
│ Bank  BHIM  Bolt  Brave  Calc        │Z
│  ...                                 │#
└──────────────────────────────────────┘
 gesture bar
```

- **Search bar:** a search glyph, the hint "Search apps", the query, a clear button (x) when the
  query is not empty, and a menu (⋮). No mic (see Left out).
- **Recent row:** one row, as many cells as columns (5), most recent first. Hidden apps, the
  launcher itself and apps that are on the dock or the Frequent page are skipped, because those
  are already one tap from home and the row is for the not-frequent ones. Fewer than 5 left: the
  row is shorter, not padded. None: the row and its divider are not shown.
- **Missing apps row:** one slim line, shown only while a restore has left apps uninstalled.
  Tap opens the missing-apps list (owned by the restore spec). Long press offers "Hide this
  reminder"; the list stays in the menu.
- **A to Z grid:** every launchable activity of every profile, minus hidden apps. Sorted by the
  shown label (a renamed app sorts by its new name), case and accents ignored, by the phone's
  locale collation. Names starting with a digit or symbol go under # at the end. No section
  headers: the strip and its bubble carry the letters. Columns are a setting (4, 5 default, 6).
  Labels are one line, ellipsized at the end.
- **Letter strip:** down the right edge, from just under the search bar to just above the gesture
  bar: ◷ (recent, meaning top), A to Z, #. Letters with no apps are drawn dimmed and kept in
  place, so a letter is always at the same height. Visible width 20 dp, touch width 48 dp. Shown
  only when the list is longer than one screen. A setting, on by default in Quick.
- The drawer always opens scrolled to the top with an empty query.
- Background: the surface colour at 94% over the wallpaper, no blur (blur costs frames on older
  phones). Light or dark follows the system.

### Search results

A non-empty query replaces the recent row, the missing row and the A to Z grid with one results
grid, same columns. The top match is first and has a filled highlight behind it: that is what
Enter opens. Results update on every keystroke with no animation.

Below the installed matches, in this order: hidden apps that match (dimmed, with a small
eye-off mark), then missing apps that match (greyed, "Not installed"; tap opens its Play Store
page). If nothing at all matches: the line "No apps named 'xyz'" and one row, "Search Play Store
for 'xyz'". No web search.

### Matching

Case, accents and punctuation ignored. A query matches an app's shown label, and its original
label if it was renamed. Ranked in tiers; within a tier, by usage score, then A to Z:

1. **Name prefix:** "goo" finds Google, Google Maps.
2. **Word prefix:** any word start, where words split at spaces, punctuation and lower-to-upper
   case changes. "maps" finds Google Maps; "app" finds WhatsApp.
3. **Initials:** the query equals the first letters of consecutive words from the first word.
   "gm" finds Google Maps, "wa" finds WhatsApp, "gpay" does not (it is a prefix match on GPay).
   Two letters or more.
4. **Substring:** three letters or more, anywhere in the name. "ube" finds YouTube.
5. **One typo:** only when tiers 1 to 4 found nothing, and only for queries of four letters or
   more: one insertion, deletion, substitution or swap against a word prefix. "whatapp" finds
   WhatsApp.

Not matched: package names, app descriptions, shortcuts, contacts, settings, files.

### Type to launch

Enter (the keyboard's Go key) opens the top match. Empty query, or no installed match: Enter
does nothing (it never opens a hidden-only, missing or Play Store row, so a fast typist cannot
land somewhere unexpected). There is no launch on a single match without Enter.

## Gestures

### Opening (from home; agreed with home-quick.md and calm.md)

| Gesture | Result |
|---|---|
| Swipe up on home | The drawer rises under the finger, 1:1. Release past 25% of the screen height, or a fling up faster than 1000 dp/s: it completes. Otherwise it falls back. Keyboard down (unless the setting is on). |
| The gesture table's "search" action | Opens the drawer with the keyboard up, whatever the setting. Not bound by default. |

### Search bar

| Gesture | Result |
|---|---|
| Tap field | Keyboard up, cursor at the end of the query. |
| Long press field | The system's text menu (paste). |
| Type | Results replace the list (see Search results). |
| Enter | Launch the top match. |
| Tap x | Clear the query; keyboard stays as it was. |
| Tap ⋮ | Menu: Hidden apps, Missing apps (n) when any, Drawer settings (columns, letter strip, keyboard on open), Launcher settings. |
| Swipe down on the bar | Same as swipe down on the list at its top: close. |
| Anything else | Nothing. |

### App cell (grid, recent row, results)

| Gesture | Result |
|---|---|
| Tap | Launch, with the system's open animation from the cell. The drawer closes behind the app, without animation, so home is what comes back. In Calm, a paused app gets the pause first (calm.md). |
| Long press (400 ms, under 8 dp of movement) | Haptic tick, app actions open (app-actions.md). |
| Long press then drag past 8 dp | The actions close, the icon lifts under the finger, the drawer fades out over 150 ms showing home, and the drop places it (app-actions.md). |
| Tap on a work app while work is paused | The system's "Turn on work apps?" prompt; on yes, launch. |
| Tap on a missing app (results only) | Its Play Store page. |
| Tap on a hidden app (results only) | Launch. Long press shows the actions, with "Unhide". |
| Double tap, swipe sideways | Nothing special: the second tap launches nothing new; sideways is ignored. |
| Swipe up / down | Scroll the list (see List). |

### List (grid area and empty space)

| Gesture | Result |
|---|---|
| Swipe up / fling up | Scroll down through A to Z. If the keyboard is up, it goes down; the query stays. |
| Swipe down, list not at top | Scroll up. |
| Swipe down with the list at its top | The drawer moves down under the finger, 1:1. Release past 72 dp or a flick down faster than 300 dp/s: closes to home. A flick back up, or less than 72 dp, springs back. A scroll that reaches the top mid-swipe carries on as a close from that point. |
| Tap, long press, double tap, pinch on empty space | Nothing. |
| Swipe sideways | Nothing (no pages, no tabs). |

### Letter strip

| Gesture | Result |
|---|---|
| Touch down on a letter | The list jumps (no smooth scroll) so that letter's first app is at the top; a bubble with the letter, 64 dp, appears level with the finger and 72 dp to its left; haptic tick. Keyboard goes down if up. |
| Slide along the strip | Each time the finger enters a new letter that has apps: jump and tick. Dimmed letters: the bubble shows the letter, the list stays, no tick. |
| Slide off the strip sideways while scrubbing | Keeps scrubbing by height until lift; horizontal movement is ignored. |
| Lift | The bubble fades over 100 ms. The list stays where it is. |
| Touch ◷ | Jump to the very top (recent row). |
| Long press | Same as touch down (scrubbing starts at once, no long press meaning). |

### System

| Input | Result |
|---|---|
| Back, keyboard up | The keyboard goes down (system). Query stays. |
| Back, keyboard down | Close to home; the query is cleared. One back from a browsing drawer, two at most from typing. |
| Home button or home gesture | Close to home at once, query cleared. |
| Recents | Normal system recents; the drawer is closed when home next shows. |
| Notification shade pulled down | Drawer stays as it was. |
| Screen off and on | Drawer stays as it was (the person may be mid-search); closed after 1 minute in the background. |
| Rotation | Portrait only. |
| Hardware keyboard typing while the drawer shows | Starts the query, as if the bar had been tapped. |

## Conflicts and thresholds

- **Touch slop 8 dp; long press 400 ms; fling 1000 dp/s; open commits at 25% of height; close at 72 dp or 300 dp/s.**
  All come from the gesture engine, so they match home.
- **Scroll against close:** decided at touch down by whether the list is at its top. Never
  switched mid-gesture, so a fast fling to the top does not slam the drawer shut.
- **Scroll against long press:** movement past 8 dp before 400 ms is a scroll; the long press is
  cancelled. After the long press, movement is a drag, never a scroll.
- **Letter strip against the system back gesture (right edge):** back needs a horizontal pull
  from the edge; scrubbing is vertical, and the strip ignores horizontal movement once started,
  so they rarely meet. The strip's letters sit 4 dp in from the edge and the touch area extends
  inward to 48 dp, so a touch begun 24 dp or more from the edge is always the strip's. Test on
  Samsung's gesture settings; if back still steals scrubs, ask for a system gesture exclusion
  rectangle of 200 dp (the system maximum) centred on the strip.
- **Letter strip against list scroll:** a touch that starts on the strip belongs to the strip for
  its whole life.
- **Cancelled halfway:** an open or close released short of 25% springs back in 150 ms; a scrub
  cancelled by the system leaves the list where it was; a drag cancelled returns the icon to its
  cell in 150 ms (app-actions.md).

## Edge cases

- **No apps match:** the "No apps named" line and the Play Store row. Enter does nothing.
- **An app installed or uninstalled while the drawer shows:** inserted or removed in place; a
  removal closes its gap over 150 ms. If the finger is on that cell, the gesture is cancelled.
  The recent row does not reorder while the drawer shows; it refreshes when home comes back.
- **Work profile:** work apps are in the same A to Z and results, with the system's briefcase
  badge on the icon (Calm: a small "work" after the name). Same name in both profiles: personal
  first. Work paused: work icons greyed, tap asks to turn work on. No separate tab.
- **Hidden apps:** never in A to Z or the recent row. In search, after the visible matches,
  dimmed, never the Enter target. All of them listed under menu > Hidden apps, where each can be
  opened or unhidden.
- **Missing apps after a restore:** the missing row above A to Z, plus greyed matches in search.
  Not in A to Z (A to Z is what is on the phone). As each installs it joins A to Z and the count
  drops; at zero the row goes.
- **No Usage Access:** the recent row lists apps opened from the launcher only, and its first
  time shows a one-line note under it, "Only apps opened here. Allow usage access", tapping which
  opens the system screen. The note goes once access is granted or after it is dismissed.
- **Very long name:** one line, ellipsized; the full name is in TalkBack and in app actions.
- **1 app:** no strip, no recent row; the grid has one cell. **400 apps:** the strip makes any
  letter one touch away; scrolling is a plain fling.
- **Large font:** labels grow and stay one line; cell height grows with them; columns stay as
  set. At the largest font scale the label may show only a few letters; that is accepted, and
  the 4-column setting is the fix.
- **One-handed reach on a tall phone:** the strip is under a right thumb; the recent row is high,
  but the swipe that opened the drawer leaves the thumb in the upper half. The search bar is the
  only far target, and typing ends with Enter, which is near the thumb.
- **Accessibility:** every cell is at least 48 by 48 dp. TalkBack reads "Maps", "Chrome, work",
  "Uber, not installed, opens Play Store", "Tinder, hidden". The recent row is a group called
  "Recent apps". The strip is a list of buttons, "Jump to M"; dimmed letters are skipped.
  The highlighted top match is announced as "Top match, Maps, press Enter to open".

## Calm (names only)

The same drawer, with these differences only:
- Cells are names, one column, left-aligned, 18 sp, rows 52 dp high. No icons anywhere.
- No recent row: Calm home already shows the frequent names, and a row of recently used apps
  invites going back to them.
- The letter strip is off by default (setting); with it off, typing is the way to jump.
- The search bar has no glyph: the hint "Search" and the ⋮.
- Work apps: "work" in small text after the name. Missing: "not installed". Hidden: "hidden".
- The top match is marked by weight (bold), not a filled highlight.
- Calm's pause before chosen apps applies to launches from the drawer and from Enter
  (calm.md).

## Motion

| Animation | Explains | Duration | Finger during it |
|---|---|---|---|
| Drawer rises / falls with the finger | Where the drawer comes from and goes | Follows the finger; release settles in at most 200 ms, decelerating | Can catch it and reverse |
| Spring back after a short open or close | The gesture did not commit | 150 ms | Can start a new gesture |
| App opening from its cell (system) | Which app opened | System | Nothing |
| Letter bubble fade out | The scrub ended | 100 ms (appears instantly) | Can scrub again |
| Gap closing after an uninstall | Something left | 150 ms | Normal use |
| Drawer fading as a dragged icon lifts | Home is where it will land | 150 ms | Dragging |
| Keyboard (system) | | System | Normal use |

No animation for: results changing, letter jumps, the recent row changing, the drawer closing
behind a launched app.

## Haptics

- Letter strip: one tick per new letter that has apps (`CLOCK_TICK`).
- Long press lifting an app (shared with app-actions.md).
- Nowhere else: not on open, close, launch, Enter or clear.

## Speed

Ready before the first frame of the drawer:
- The sorted catalog, the label of every app, and the icons of the first two screens, in memory
  from the moment home starts.
- The drawer's view laid out off screen when home starts, so the swipe only moves it.
- The search index (normalised words, initials) built on the background executor whenever the
  catalog changes, so each keystroke is a filter over a few hundred entries, under one frame.
- The recent row from the last Usage read (taken when home came to the front).

May fill in a frame later: icons below the second screen, from the disk cache; never a blank
label.

## Left out

- **Mic in the search bar:** the keyboard has voice typing, and voice search is the assistant's
  job; a mic button would open something other than the drawer.
- **Web, contacts, settings and file search:** the drawer finds apps. Other searches belong to
  apps that do them well.
- **Sort options (by install date, by usage) and category tabs:** A to Z with a strip covers
  finding; usage already orders the Frequent page.
- **A personal and work tab:** a merged list with badges is one step shorter.
- **Launching on a single match without Enter:** lands on the wrong app when typing is fast.
- **Fuzzy subsequence matching** ("gmp" for Google Maps): noisy at a few hundred apps; initials
  cover the useful part.
- **Section headers, pinch to change columns, folders, badges:** no frequent use.
- **Suggested apps beyond the recent row:** the Frequent page is the suggestion.

## Agreements with other screens

- **home-quick.md and calm.md:** a swipe up on home opens the drawer, following the finger, with
  the thresholds above. Coming back to home closes the drawer. The gesture table's "search"
  action exists and opens the drawer with the keyboard up; this spec assumes no default binding.
- **home-quick.md:** the recent row skips apps on the dock and the Frequent page, so it reads
  those two lists from the layout model.
- **app-actions.md:** a long press on any app cell in the drawer opens the same actions as on
  home, with the same 400 ms and haptic. Dragging past slop starts placement: the drawer fades
  and the drop lands on home. Actions in the drawer include Hide / Unhide and Rename; a rename
  re-sorts the drawer.
- **calm.md:** Calm's pause runs for launches from the drawer too. Calm owns which apps are
  hidden; the drawer only reads that.
- **Restore (not yet specified):** owns the missing-apps list; the drawer links to it and shows
  missing apps in search.
- **Gesture engine:** owns the 8 dp slop, 400 ms long press, 1000 dp/s fling and 25% commit.

## Open questions for Sudipta

1. **Keyboard on open: off by default, one tap to search?** Recommended: yes, off. Your drawer
   use is mostly the recent row and the strip, which the keyboard would cover or delay; Enter
   still makes a search one gesture.
2. **Should the recent row skip apps already on your dock and Frequent page?** Recommended: yes,
   so it holds only the not-frequent apps you described.
3. **Hidden apps in search: shown last and dimmed, or only on an exact full name?** Recommended:
   shown last and dimmed, in both surfaces; hiding is for tidying, and Calm's pause handles
   temptation.
4. **Search bar at the top as today, or at the bottom for reach on a tall phone?** Recommended:
   the top, as you have it; Enter launches, so the far bar is only tapped once per search.
5. **Work apps merged into one list with a badge, or a separate tab?** Recommended: merged.
6. **Should the "search" action have a default gesture on home?** Recommended: no default; you
   can bind one in the gesture table if one-tap search turns out to be too slow.
7. **Letter strip in the Calm drawer: off by default?** Recommended: off; Calm leans on typing.
