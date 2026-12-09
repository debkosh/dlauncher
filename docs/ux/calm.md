# Calm: home screen and switching surfaces

Calm is the text-only home for focus time. It draws the same layout model and Frequent list as
Quick with names instead of icons, so switching in either direction loses nothing and needs no
setup. It adds three things: hidden apps, a short pause before chosen apps, and a schedule.

## Jobs, most frequent first

1. Open one of the few apps I use most, with one thumb, without seeing anything else.
2. Find any other app (swipe up to the names-only drawer, or search).
3. Glance at the time.
4. Get a moment to change my mind before opening an app I chose to slow down.
5. Notice that Calm is on because of the schedule, and step out of it for a while.
6. Switch between Calm and Quick by hand.
7. Set the list length, the pause, the background and the schedule (settings, rare).

## Decisions

- **Which apps:** the first 6 entries of the Frequent page, in its order, leaving out hidden
  apps. Pinned slots stay where they are, so a person who wants a fixed list pins those apps at
  the top of Frequent and the rest fill from usage. Length is a setting from 4 to 8. No dock is
  drawn: phone, messages and camera are near the top of Frequent for nearly everyone, and the
  drawer is one swipe away.
- **Order never moves under the finger:** the list changes only while home is not in front (the
  same rule as Quick's Frequent page), so a name is where the thumb remembers it.
- **Size and reach:** names 26 sp, regular weight, one line, in 56 dp rows anchored to the bottom.
  The last row sits 40 dp above the system gesture inset. Six rows end about 380 dp above the
  bottom edge, inside the thumb's arc on a 6.7 inch phone; eight rows still end under 500 dp.
- **Alignment:** text left-aligned at a 28 dp margin by default (a setting flips it right). The
  tap target is the whole row, edge margin to edge margin, so reach does not depend on how long a
  name is or which side it sits on.
- **Clock:** the only extra, at the top left: time 56 sp light, date 16 sp below it. Tapping the
  time opens the clock app (alarms are the usual reason to touch it); tapping the date opens the
  calendar app. It is out of thumb reach on purpose: it is for looking at.
- **Switching by hand:** the home menu (long press on empty space) has one item, "Calm" or
  "Quick", for the surface you are not on. A Quick Settings tile, "Calm", turns it on or off from
  anywhere. The gesture table has the "switch surface" action, unbound by default; a person may
  bind it to a gesture they like. Onboarding picks the first surface.
- **On a schedule:** the look itself says Calm. When the schedule turned it on, one dim line under
  the date says "Calm until 18:00". Tapping it opens a short sheet at the bottom: "Quick for 15
  minutes" and "Quick until 18:00". That is how a person steps out for a moment.
- **The pause:** for apps marked "Pause before opening", a launch from the launcher keeps the
  tapped name where it is, clears everything else, and runs a thin line under the name that
  shrinks to nothing over 5 seconds, then opens the app. "Not now" below it, back, home or a tap
  on empty space cancels. It works only while Calm is on.

## Layout

```
 ┌──────────────────────────────┐
 │                              │
 │  10:42                       │  time 56 sp, tap: clock app
 │  Tue 9 December              │  date 16 sp, tap: calendar app
 │  Calm until 18:00            │  only when the schedule started Calm; tap: step-out sheet
 │                              │
 │                              │  empty space
 │                              │
 │                              │
 │  Phone                       │  ┐
 │  Messages                    │  │
 │  Chrome                      │  │ 6 rows x 56 dp, names 26 sp,
 │  Mail                        │  │ whole row is the target
 │  Maps                        │  │
 │  Camera                      │  ┘
 │                              │  40 dp
 │ ──────── gesture bar ─────── │
 └──────────────────────────────┘
```

Background, a setting: **plain** (default; near black in dark theme, near white in light, from
the system theme) or **dimmed wallpaper** (the system draws the wallpaper under a 70 percent
black scrim, text always light). Text colour is one tone at 90 percent; the status line and the
"work" tag are 55 percent.

## Gestures

### An app name (a row)

| Gesture | Result |
|---|---|
| Tap | Launch, animated from the row's bounds. If the app is marked for a pause, the pause runs first. |
| Long press | App actions (app-actions.md), with the shared lift tick. |
| Long press then drag | Edit mode: the name lifts and moves within the list; dropping it pins it in that Frequent slot. Dragging out of the list area shows the shared drop targets. |
| Swipe up | Drawer (swipe starts on a row count the same as empty space once past slop). |
| Swipe down | Notification shade. |
| Swipe left or right | Nothing. Calm has one page. |
| Double tap | Launches once (the second tap lands on the already-launching app). No separate action. |

### The clock

| Element | Tap | Long press |
|---|---|---|
| Time | Clock app (the default handler of `AlarmClock.ACTION_SHOW_ALARMS`) | Same as empty space |
| Date | Calendar app (`CalendarContract` view of today) | Same as empty space |
| Status line | Step-out sheet | Same as empty space |

Each is at least 48 dp tall. If no clock or calendar app exists, the tap does nothing.

### Empty space

| Gesture | Result |
|---|---|
| Tap | Nothing. |
| Double tap | The gesture table's action (lock screen if the person bound it), same as Quick. |
| Long press | Home menu (owned by home-quick.md); its surface item reads "Quick". |
| Swipe up | Drawer, names-only form. |
| Swipe down | Notification shade (gesture table). |
| Swipe left or right | Nothing. |
| Pinch, two-finger swipes | The gesture table's action, same as Quick. |

### System keys and the rest

- **Back on home:** nothing. With the sheet or the pause open: closes it.
- **Home while home:** closes the sheet, cancels a pause, or closes the drawer. Otherwise nothing.
- **Hardware keyboard:** typing a letter opens the drawer with search holding that letter.
- **Rotation:** portrait only.
- **Dark and light:** follow the system theme for the plain background; dimmed wallpaper is
  always dark.

## Switching surfaces

- **By hand** (home menu item or the tile): the surface changes at once with a 180 ms crossfade,
  the only motion, so the person sees home change rather than glitch. Switching by hand during a
  scheduled block counts as "Quick until the block ends".
- **The schedule:** a list of blocks, each a start time, an end time and days of the week (for
  example 09:00 to 18:00, Monday to Friday). Set in settings; none by default.
- **When a scheduled switch happens:** only while home is not in front (the screen off counts).
  The launcher checks the clock when home comes to the front and when the screen turns on; there
  is no alarm and no background work. A person looking at Quick at 09:00 keeps Quick until they
  leave home or the screen sleeps. No animation: the next home they see is Calm.
- **Stepping out:** the sheet's "Quick for 15 minutes" switches to Quick now; Calm returns at the
  next home after 15 minutes. "Quick until 18:00" ends this block; the next block starts as
  usual. During a 15 minute break Quick shows one dim line, "Calm at 14:35" (home-quick.md); a
  tap on it returns to Calm now.
- **The tile** shows on or off from the same check (computed when the shade opens).

## The pause

- **Which apps:** each app's actions carry "Pause before opening", a toggle. Nothing is marked
  by default. Onboarding's third answer ("a gentle pause") leans the surface choice toward Calm
  and tells the person where the toggle is; it does not guess which apps to mark.
- **When it runs:** a launch from the Calm home, the drawer, drawer search, or the app's own
  shortcuts in its actions, while Calm is on.
- **When it is skipped:** Calm is off; the launch came from outside the launcher (a notification,
  recents, another app), which the launcher never sees; the same app was opened through a pause
  in the last 3 minutes (coming back after a call or a quick switch is not a new decision).
- **What it looks like:** the tapped name stays exactly where it was. The other rows and the clock
  fade out (150 ms). A 2 dp line, the width of the name, appears under it and shrinks linearly
  to nothing over the pause length (5 s default; 3, 5 or 10 in settings). "Not now", 18 sp, sits
  in a 48 dp target 24 dp below the line. When the line ends, the app opens from the name's
  bounds. From the drawer or search, the drawer closes first and the name takes its row
  position on the Calm list if it has one, otherwise the bottom row.
- **During it:** tapping the name again does nothing (no skipping ahead). "Not now", back, home,
  a tap on empty space or the screen turning off cancels: the rows and clock fade back (150 ms).
  Long press on the name does nothing.
- **TalkBack:** announces "Opening Instagram in 5 seconds. Not now, button." and does not count
  aloud.

## Hidden apps

Hidden is one flag in the layout model, shared by both surfaces: a hidden app leaves the Calm
list, the Frequent page, the drawer and its recent row. Search still finds it when the typed text
matches, with a dim "hidden" tag, so nothing is lost. Hide and unhide are in the app's actions;
settings has the full hidden list. To slow down a distracting app in Calm, the person uses the
pause; hiding is for apps they do not want to see at all.

## Conflicts and thresholds

- Tap against swipe: the gesture engine's touch slop. A touch that moves past slop on a row is a
  swipe, never a launch.
- Long press timeout: the engine's shared value. Moving past slop before it cancels the long
  press.
- Swipe up from the bottom row near the gesture bar: the system's gesture inset wins below it; the
  40 dp gap above the inset keeps the last row clear of it.
- A schedule boundary while a pause runs: the pause finishes or is cancelled first; the switch
  waits for the next home.
- A swipe cancelled halfway (finger returns): nothing happens, the drawer settles back.

## Edge cases

- **Fewer apps than rows:** show what there is; the list stays bottom-anchored. With one app, one
  row.
- **No usage yet:** Calm shows whatever Frequent holds (home-quick.md seeds it from the dock).
- **Placeholder** (restored, not installed): the name at 40 percent; tap opens its Play Store
  page; no pause.
- **Uninstalled while shown:** a pinned slot turns into a placeholder at once; a usage-filled slot
  drops out the next time home is not in front, and the next app fills in.
- **Work profile:** the name followed by a dim "work", for example "Chrome  work". A paused work
  profile shows its apps at 40 percent; tap offers to turn work apps on (the system prompt).
- **Long name:** one line, ellipsis at the end. The full row width is available.
- **Large font size:** rows grow with sp. Rows that no longer fit under the clock are dropped
  from the end of the list (the least used), so the bottom rows stay put.
- **Usage Access missing:** Frequent is partial; Calm says nothing about it (settings and Quick
  do).
- **Accessibility:** each row's label is the app name, plus "opens after a pause" when marked.
  Time: "10:42, opens clock". Status: "Calm until 18:00, double tap to step out". All targets at
  least 48 dp.

## Motion

| Animation | Explains | Duration | Finger during it |
|---|---|---|---|
| Launch from the row's bounds (system clip reveal) | Where the app came from | System | System |
| Pressed row: name dims to 60 percent | The touch landed | Instant, no tween | Can slide off to cancel |
| Manual surface switch crossfade | Home changed on purpose | 180 ms | Touches go to the new surface |
| Pause: others fade out, line shrinks, others fade back | What is about to open, and how long | 150 ms, pause length, 150 ms | Cancel at any time |
| Step-out sheet slides up from the bottom | Where the choices came from | 200 ms | Swipe down or tap outside closes it |
| Drawer | Owned by drawer.md | | |

Nothing else moves. Scheduled switches and list changes do not animate.

## Haptics

The shared lift tick on long press. Nothing else: not at the pause start, not at its end, not on
a surface switch.

## Speed

Calm is the cheaper surface: no icons are loaded. Before the first frame: the Frequent order
from disk, hidden flags, the surface choice and the schedule check (a time compare). The
wallpaper, when dimmed, is drawn by the system behind a scrim, so no bitmap is read. Usage
ranking is read when home comes to the front and applied the next time home is not in front, as
in Quick.

## Agreements with other screens

- **drawer.md:** swipe up opens the drawer in both surfaces; in Calm it opens names-only. Search
  and drawer launches go through the pause while Calm is on. Hidden apps are left out of the
  drawer and recent row and found by search with a "hidden" tag.
- **app-actions.md:** long press on an app opens its actions in both surfaces. The actions carry
  "Hide" and "Pause before opening" (always shown; the pause applies only in Calm). Long press
  then drag on a Calm name reorders within the list and pins the Frequent slot, using the shared
  edit mode.
- **home-quick.md:** owns the Frequent page: its order rule, pinned slots, and seeding from the
  dock when there is no usage. Owns the home menu on long press of empty space, which holds the
  "Calm" or "Quick" item. Quick shows "Calm at 14:35" during a 15 minute break, and a tap on it
  returns to Calm.
- **Gesture table:** Calm uses the same table as Quick for empty-space gestures (double tap,
  swipe down, pinch, two-finger swipes). "Switch surface" is an action in it, unbound by default.

## Left out

- Icons, widgets, pages, a dock row, corner shortcuts: Calm is a short list of words.
- A sideways swipe to switch surfaces: it does not move anything the finger touches, so it is not
  obvious, and switching is rare.
- Seconds counting down in numbers, messages asking "are you sure", typing the app's name to
  open it: the line and "Not now" are enough; anything heavier belongs to the focus app.
- Session limits, blocking, greyscale, notification filtering, screen time numbers: the focus app.
- Custom fonts, colours, text sizes beyond the list length and alignment: settings stay few.
- A notification or alarm at a schedule boundary: the switch happens at the next home, which is
  the only place it matters.

## Open questions for Sudipta

1. **Should the Calm list be the top of Frequent, or its own hand-picked list?** Recommended: the
   top of Frequent, with pins for anything that must stay. One list, nothing to maintain twice,
   and switching loses nothing.
2. **Is "hidden" one flag for both surfaces, or Calm only?** Recommended: one flag. For apps that
   should only be quieter in Calm, the pause does that job.
3. **Should the pause also work in Quick?** Recommended: no. Quick is the fast surface; the pause
   belongs to the calm one.
4. **Default pause length?** Recommended: 5 seconds, with 3 and 10 as choices.
5. **Default background: plain or dimmed wallpaper?** Recommended: plain, following the system
   dark or light theme. It is the quietest and costs nothing to draw.
6. **Should the launcher ship a Quick Settings tile for Calm?** Recommended: yes. It is the most
   obvious switch Android already teaches, and it works from inside any app.
7. **Should stepping out of a scheduled block be harder, for example behind its own pause?**
   Recommended: no. The launcher nudges; enforcing belongs to the focus app.
