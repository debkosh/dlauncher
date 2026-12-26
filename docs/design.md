# dlauncher design

dlauncher is a fast, minimal Android launcher, and the first app of a suite whose settings sync,
so that a new phone is set up in minutes. It is a platform: the hard parts are solved once, and
each look on top of them (a surface) stays thin.

## Goals

- **Fast:** home is on screen within 100 ms of a cold start, the drawer opens within one frame,
  and search filters a few hundred apps within one frame. The APK stays in the hundreds of KB.
- **Touch first:** swipes, long presses and drags, not click-click. One gesture engine, tuned
  once, so every surface feels the same.
- **A new phone in minutes:** install dlauncher, import, and the layout comes back with
  placeholders for the apps still to install.
- **Easy new looks:** a new kind of home screen is one new surface; edit mode, drag and drop,
  placeholders, gestures, export and sync already work for it.

## Stack

Plain Kotlin and platform Views. No AndroidX, no Compose, no coroutines, no runtime libraries
except our own (amarit for updates, synckosh for sync). Widgets are Views anyway (AppWidgetHost).
minSdk 26, targetSdk 35. Work runs on one background executor; the main thread only draws.

## Layers

### 1. Core services (no UI)

- **Catalog:** every launchable activity of every profile (LauncherApps), kept current from
  package events, with icons cached on disk.
- **Usage:** ranks apps for the Frequent page and the recent row, from Usage Access
  (`UsageStatsManager` events), read when home leaves the front and shown at the next return, never
  in the background.
  Without the permission it counts launches made from the launcher and says the numbers are
  partial. The score favours recent use, so a dropped app fades out within a week or two.
- **Shortcuts:** app shortcuts and pinned shortcuts (`LauncherApps.PinItemRequest`), such as a
  "Scan any QR" shortcut.
- **Widgets:** an AppWidgetHost that binds (with the system's allow prompt), runs configuration
  activities, resizes, and comes back after a reboot.
- **Settings**, and **export, import and sync** of all of the above.

### 2. The layout model

One source of truth for pages, slots, the dock, the dock's slide-up row, and placeholders.
Surfaces only read it. Every change is a small named command (move, place, remove, resize,
pin, hide, rename), which gives undo, and the same commands are what sync carries.

- Each node is stored as a synckosh-shaped item (collection, datatype, guid, timestamp, public,
  private), so export is those items written out and turning sync on later needs no conversion.
- Removing a package never deletes its slot: the slot becomes a placeholder, and a reinstall, or
  the same app on a new phone, fills it back in.
- Every change is saved to disk at once, so after the system kills the launcher, home comes back
  instantly in its last state.

### 3. The gesture engine

One recogniser for tap, double tap, long press, long press then drag, swipes in four directions
with velocity, flings, pinch, two-finger swipes and edge swipes. It arbitrates (a sideways page
scroll against a swipe up, a drag against a scroll), owns the thresholds and the haptics, and is
tested by replaying recorded touch sequences in JVM unit tests.

Gestures map to named actions in a table the person can change, and the table syncs: open the
drawer, search, switch surface, open the dock's row, pull down notifications, lock the screen.
Two limits: locking needs an accessibility service, and pulling down notifications uses a hidden
platform call that most phones allow, Samsung included, but is not guaranteed.

### 4. Surfaces

A surface draws part of the layout model and handles only its own gestures (dragging to reorder
inside a grid); everything else falls through to the gesture table. Small differences, such as
grid size, text size and dock slots, are settings, not new surfaces. There is no DSL for surfaces
until writing them in Kotlin turns out to be the slow part.

Edit mode is shared: a long press lifts an item with a haptic tick, dragging moves it, holding at
an edge flips the page, drop targets remove, uninstall or open app info, and widgets get resize
handles.

## The first surfaces

- **Quick** (efficient, his Microsoft Launcher setup): a Frequent page filled from usage, with
  slots that can be pinned so they never move, and an order that only changes while home is not
  in front. Then the person's own pages of apps, shortcuts and widgets (world clocks and the
  like). A five-slot dock with a slide-up row for things needed now and then. The drawer: recent
  apps on top, A to Z below, an optional letter strip to jump, search at the top (keyboard down
  on open, one tap away; a setting brings it up).
- **Calm** (minimal, inspired by minimalist phone, our own design): app names only on a quiet
  background, the clock as the only extra, hidden apps, an optional short pause before chosen
  apps (for launches from the launcher), and a schedule that switches to Calm, such as work
  hours. The drawer is names only.
- Later, **Familiar**: a plain stock-style grid.

Calm and Quick read the same layout and Frequent list, so switching loses nothing.

## Onboarding

Three one-tap questions pick a surface:
1. How should your phone feel? Efficient, calm, or familiar.
2. How do you find an app? By its icon, by its name, or by typing.
3. Should the phone slow you down a little? No, or a gentle pause before some apps.

Then a live preview with the person's own apps, swiping sideways to compare surfaces. Then: make
dlauncher the default home (one tap, RoleManager), grant Usage Access (one tap), and optionally
import an export file. All of it can be changed later.

## A new phone

Export writes one file: the launcher's items (the dock and its row, every page, widgets and
settings) and one more about the phone: its name, its grid, and every app with its name, icon,
usage score and where it came from.

On a new phone: install, import, and everything is in place.

- **Apps not here yet** are greyed, with their own icon and name, in their slots, on Frequent by
  the other phone's usage, and in the drawer's A to Z. A tap opens the Play Store page of an app
  that came from there, and a Play Store search by name for any other; long press also offers a
  web search and Remove. Each turns live in place when its install finishes.
- **Apps that came with the other phone** (a Samsung's own dialer or gallery) are not listed to
  install. Their slots take this phone's app for the same job, or go empty.
- **Frequent** starts from the other phone's scores, which fade (half gone every 3 days) as this
  phone's own use takes over.
- **A different grid:** what doesn't fit a page moves to a new page after it.
- **Widgets:** ours come with their settings, except Photos, whose pictures stay on the other
  phone. An app's widget keeps its place and shows after one allow tap.
- **Wallpaper:** one of our scenes comes with its colours, set on the home screen; the lock screen's is left alone. A
  photo is not carried: Android only lets a launcher read it with access to all files.
- Work-profile apps stay behind.

Where Android stops us without root: no data or sign-ins of other apps, no Wi-Fi passwords, no
Google accounts, no install without a tap, one tap per default app. A widget's own settings, such
as a world clock's cities, live in that app. A later Mac-side adb script (over wireless
debugging) can do the heavy setup: install APKs, remove bloat, set secure settings, grant
permissions.

## Sync

Not built, and not needed to move phones: export and import does that with no server.

- **Live sync** would go through synckosh to memd (memd's synckosh branch deploys after Project B ships),
  with the Kotlin client from the synckosh repo (`kotlin/`), which already keeps the layout's
  items on the phone. A phone pairs with memd using a single-use code, as termulaa does.
- **Plain by default.** End-to-end encryption is a switch the person turns on; switching an
  existing bucket in place is being designed in synckosh.
- One bucket for the whole suite, with a collection per app. Whether the apps share one key is
  still open.

## The suite

1. dlauncher.
2. A setup app: the new-phone checklist, plus the Mac-side adb script.
3. A focus app: session limits, blocking, greyscale per app, notification filtering. These need
   permissions a launcher should not carry.
4. etchosts joins later, syncing its hosts list; it keeps its own repo and key.

One repo for the suite, with a shared core module and one APK per app; all apps are signed with
one key, sealed in the kosh, so they can share data through signature-protected providers.

## Releases

Every push to main publishes a signed dev APK on the fixed `channels` pre-release, beside the
`releases.json` the app reads; a `v*` tag publishes a stable release of its own and adds it to
that file. The app updates itself through amarit, the same as etchosts.

## Order of work

1. Core services, layout model, gesture engine; the dock with its row, the Frequent page and the
   drawer (Quick); Calm.
2. The person's own pages, with widgets and shortcuts; edit mode.
3. Export and import, for a new phone. Onboarding.
4. Live sync, if it is ever needed.

Left out: icon packs, folders, notification badges, a feed, themes.
