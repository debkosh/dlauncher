# UX specs

**`principles.md` is the rulebook.** Where any spec below disagrees with it, the principles win. The
newer specs override the older ones on their topics:
- `settings.md`: launcher settings.
- `widgets.md`: dlauncher's own widgets (World clock, Photos), added from the pages view, resizable up to a whole page.
- `wallpapers.md`: soothing wallpapers drawn by code from scene files, coloured by gulal.
- `home-spacing.md`: the home grid, margins and empty space; it overrides home-quick's "rows to fit".
- `popup.md`: the long-press popup's placement, order and look; it overrides app-actions.
- `pages-view.md`: the zoomed-out pages; it overrides app-actions' arrange view and the empty-space menu.
- `drawer-top-bar.md`: the search pill with phone and launcher settings.
- `tiles.md`: quick settings tiles, starting with Auto brightness.

Mocks are in `mocks/`, as HTML rendered to PNG at the reference phone's size.

Calls on the launcher survey (`research/launchers.md`), 2026-12-09:
- **Drawer close stays light** (Sudipta asked), but a flick down anywhere on the list closes it
  when the list is at its top, and a flick is 500 dp/s both ways (`principles.md` section 3).
- **Letter strip: only letters that have apps**, spread evenly over the strip's height, with the
  clock glyph for the recent row at the top. This reverses `drawer.md`'s dimmed letters: a shorter
  strip gives bigger targets, and a dimmed letter does nothing.
- **Dock seeded with 5 by role:** dialer, messages, browser, camera, and the system Settings app,
  only on a fresh install. The dock row starts empty but always slides up, showing empty slots (`home-quick.md`).
- **Popup actions: all of them, no overflow** (`popup.md`).
- **Favourites picker on first run: not now.** It belongs to onboarding (`design.md`), which comes
  later. It must not replace his own home page, which is already set up.

One spec per screen, written in the UX role (`roles/ux.md`) before code. Where the four specs
disagreed, this is what the build follows:

- **Drawer keyboard:** down on open, as `drawer.md` decides; a setting turns it up.
  `home-quick.md`'s "keyboard up" and design.md's line follow the drawer spec.
- **Thresholds:** the drawer opens at 25% of the screen or a 500 dp/s fling. It closes with a
  72 dp pull or a 500 dp/s flick down, also when the list reaches its top mid-swipe, because
  Sudipta found 25% far too long a drag to close (`drawer.md`); short panels such as the dock row use half their height or 500 dp/s
  (`home-quick.md`). Slop and long press come from the system.
- **When usage is read:** when home leaves the front, applied at the next return
  (`home-quick.md`); `calm.md`'s "read when home comes to the front" follows it.
- **Calm's list:** the dock apps first, then Frequent, without hidden apps. Quick keeps dock
  apps off Frequent, so Frequent alone would leave Phone and Messages off Calm.
- **Pages (Sudipta, 2026-12-09):** home starts with two pages: his own home page first (the
  default, where home returns), then Frequent. Frequent is a page he can turn off in settings,
  not the home page. Frequent is ranked, never arranged: it takes no drops and offers no pin.
- **Dock row:** swiping up lifts the whole dock panel, dock icons included, with the row coming
  up under them; the dock does not stay put while a panel slides behind it.
- **Drag and drop:** while an app is dragged the pages shrink toward the dock to clear room for
  the Remove, App info and Uninstall bar. Hovering 150 ms over a filled slot moves the apps
  aside (toward the nearest free slot) to show where the drop lands; the drop does the same.
- **Long press on empty space:** on Quick, the zoomed-out pages view (`pages-view.md`), which
  replaced the small home menu of `home-quick.md`; on Calm, the same bar with Wallpaper, Quick
  and Settings.

## In the first build

Quick: Frequent page, dock, dock row with the gear, swipe up for the drawer, swipe down for
notifications. Drawer: recent row, A to Z, letter strip, tiered search, Enter opens the top
match, hidden apps in search. Calm: clock and names. Actions: the app's shortcuts, pin a
Frequent slot, add to the dock or its row, rename, hide, app info, uninstall. Settings and
automatic updates (dev and stable channels).

## Built since

More own pages, widgets and shortcuts on them, the zoomed-out pages view, undo, wallpapers made
by dlauncher, and Export and Import to a file.

## Next

Calm's pause and schedule (`calm.md`); onboarding.
