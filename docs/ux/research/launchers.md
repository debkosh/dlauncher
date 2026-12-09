# How popular launchers decide: hands-on research

Eight launchers were installed on one emulator (Pixel 6 profile, 1080 x 2400, 420 dpi, Android 14,
API 34 google_apis), set as home one at a time, and walked through: first run, home, drawer,
long-press menus, edit or overview mode, and the settings tree. dlauncher's dev build was measured
the same way for comparison. Done on 2026-12-09.

| Launcher | Version | Source |
|---|---|---|
| Microsoft Launcher | 6.260701.0.1180291 | APKMirror, signed by Microsoft Corporation |
| Nova Launcher | 9.0.6 (90600) | APKMirror, signed by TeslaCoil Software (now owned by Instabridge) |
| Lawnchair | 15 Beta 3 | GitHub release |
| Niagara Launcher | 1.16.37 (free) | APKMirror, signed by Peter Huber |
| Kvaesitso | 2026091500 | F-Droid |
| Olauncher | 114 | F-Droid |
| Fossify Home | 16 | F-Droid |
| Pixel Launcher | system | on the image, used as the stock reference |
| dlauncher | 0.0.1-dev.202612091225 | `channels` release |

Smart Launcher was skipped: APKMirror has no listing under the name it is sold as. Neo Launcher is
not on the main F-Droid repo. Screenshots and raw settings text are in `.research/<launcher>/` on
the machine that ran this (not committed).

How drag distances were measured: `adb shell input swipe` with a slow drag (1.5 to 3 s, so no
fling) of growing length, and a fast flick (100 ms) of growing length, checking with uiautomator
whether the drawer ended open. Percentages are of the 2400 px screen height. 100 px is 38 dp.

## 1. Per launcher

### Microsoft Launcher (his daily launcher)

**First run:** a four-slide welcome carousel with one **Get started** button, then Sign in with
Microsoft (Skip at the bottom left), then a data-sharing consent (Not now or OK), then "You're all
set" with **Let's go**. Home then shows one coach mark: "Swipe right to see your personalized
feed". Five screens, every one skippable in one tap.

**Defaults:**
- One home page, plus the feed (Glance) to its left. Home is the only page.
- Home holds a Time and Weather widget at the top, a Microsoft folder, a Wallpaper icon, a
  **Launcher Settings icon**, and a search bar widget just above the dock.
- Grid 5 columns by 8 rows. Icon size "Default", the middle of five stops. Font Medium. App names
  on. Home screen padding on.
- Dock: 5 icons (Phone, Messages, Chrome, Camera, Settings), no labels, no background, same icon
  size as home. A handle above it. Swipe up on the dock opens a second row of 4 (Maps, Calendar,
  Photos, Contacts) with a gear at its top right; home's other content hides while it is open.
- Drawer: vertical grid, 5 columns, search bar on top with a mic, **keyboard down**. A recent row
  on top (apps opened from the launcher only, most recent first, shorter than 5 when fewer, not
  padded), a divider, then A to Z with no section headers. A letter strip on the right with a clock
  glyph at the top for the recent row, and **only the letters that have apps** (no dimmed letters).
  The drawer's ⋮ menu: Show recent apps (switch), Display layout (Vertical grid, Horizontal grid,
  Alphabetical list), Hidden apps, Add widgets to home screen.

**Gestures (defaults from Settings, Gestures):** swipe up opens the drawer; swipe down opens search;
two-finger swipe down opens hidden apps; double tap locks the screen; double-tap-and-swipe down opens
accounts; pinch in opens overview; pinch out opens recent apps; the Home button on home, two-finger
swipe up and double-tap-and-swipe up do nothing.

**Drag distances:** the drawer is the heaviest of all to drag. A slow drag up opens it only past
about half the screen (1100 px stays closed, 1300 px opens). A quick flick of 250 px opens it (400 px
in 300 ms, about 500 dp/s, also opens). Closing is the same: a slow drag down needs about half the
screen (1200 px no, 1300 px yes); a flick of 200 px closes it. So a deliberate drag must be long,
but any flick works.

**Long press on an app:** a card above the icon. Top part: a row of icon-over-label actions, three
at a time with an arrow to page to the rest. On home: Remove, Uninstall (greyed for system apps),
Select, then Widgets, App info, Edit Icon. In the drawer: Add to home, Uninstall, Select, then the
rest. Bottom part: the app's shortcuts as a list (Chrome: New tab), each draggable.

**Long press on empty home:** overview. The pages zoom out side by side: the feed page on the left,
the home page in the middle labelled "Home page", and a "Create a new page" card on the right. Three
buttons at the bottom: Add widgets, Change wallpaper, Launcher Settings. Pinch in opens the same view.

**Settings tree (3 levels at most):**
- Top: an avatar and a "Search launcher settings" bar, then 13 rows. Each row is a coloured circle
  with a glyph, a title and a one-line subtitle: System settings (Tap to open your device settings),
  Wallpaper (Bing daily images or your own photos), Themes (Light, dark modes), Home screen (Change
  the layout, icons, and notifications), Dock (Set dock mode, layout, and icons), App drawer (Change
  the layout of your apps), Gestures (Set swiping shortcuts), Your feed (Edit Glance), Search (Set
  search bar look and preferences), Help and feedback, Back up and restore, About Microsoft Launcher,
  Advanced settings (Reset).
- Second level uses plain monochrome line glyphs, no coloured circles.
  - **Home screen:** Icon layout and size, Icon appearance, Folder appearance, Notification badges,
    Hidden apps, and a **More** row whose subtitle reads "Scroll up and down to switch pages +7
    more"; tapping it expands the seven switches in place: vertical page scrolling (off), keep page
    header (on), lock home screen (off), page indicators (on), status bar (on), add new apps to home
    (**off**), home rotation (off), sub grid (off).
  - **Icon layout and size** (third level): a **live preview** of the grid on the wallpaper at the
    top, then Columns and Rows drop-downs, an icon size slider with five stops, font size as a
    three-way segmented control, and four switches.
  - **Dock:** Dock mode (Always shown, Hidden, Turned off), Swipe up to expand dock (on), Bottom row
    of dock (2 or 3), Number of columns (5), Show background (off), Show names (off), Match home
    icon size (on).
  - **App drawer:** Show recent apps (on), Display layout, drag-into-folder behaviour, icons.
  - **Back up and restore:** Back up, Restore.
  - **Advanced:** Reset to defaults, Switch to another launcher.

### Nova Launcher 9

**First run:** Welcome (Get started, Restore backup, Skip setup), Choose a theme ("Your first theme
is free"), a subscription paywall (Not now at the top right), then three setting pages with an
orange Next button: Search (search bar under the dock on home, at the top of the drawer), App drawer,
and Icon style (size 125%, round), then "Setup is finished". Six screens.

**Defaults:** one home page. Desktop grid 6 rows by 5 columns, icon size 125%. Top row: Nova Agents,
Themes, Nova Settings icons. Gmail and Photos above the dock. Dock of 5 (Phone, Messages, Maps,
Chrome, Camera), search bar below the dock. Drawer: vertical, **keyboard up on open**, frequently
used apps and shortcuts on top, Smart Folders on.

**Ads:** the free version shows a banner ad inside the drawer and in settings, and a full-screen
video ad appeared after pressing Home. This is the clearest thing Nova now does that a launcher
must not do.

**Drag distances:** opens on a slow drag of about 17% (200 px no, 400 px yes) or a 300 px flick.
Closing with the keyboard up took a much longer slow drag (1300 px no, 1700 px yes), because the
first part of the drag only dismisses the keyboard; a 350 px flick closes it.

**Long press on an app:** Remove, Widgets, App info, Edit, then shortcuts. **Long press on empty
home:** edit mode: the page shrinks, a small house button above it sets the default page, and
Wallpapers, Themes and Settings buttons sit under it, with a Widgets sheet peeking from the bottom.

**Settings:** a search bar, promotional cards, an ad, then about 17 rows with glyph, title and
subtitle (Home screen: "Set grid, icon layout, dock settings, and more"; App drawer: "Set layout,
style, opening gesture, and more"; Folders, Search, Cards, Themes, Look and feel, Gestures and
inputs, Feed page, Integrations, Notification badges, Backup and restore, Manage subscription,
version, Select default launcher, Say thanks, About, Contact support), and a bottom bar with
Settings and Style tabs. Each section is one long page with group headers. Gestures are paid
(Prime).

### Lawnchair 15 (Launcher3, the same base as Pixel Launcher)

**First run:** none. Home is ready at once.

**Defaults:** one home page. Grid 4 by 5. At a Glance at the top ("Tap to set up"), a Google
folder, a dock of 4 (Phone, Messages, Contacts, Chrome), and a Google search bar below the dock.

**Drawer:** a search bar on top, keyboard down, then a **suggested row of 4** (predicted from use,
including apps opened from elsewhere), an "All apps" label, then A to Z in 4 columns. A scrollbar
on the right serves as the fast scroller.

**Drag distances:** the lightest drag of all. A slow drag opens it at about 17% (200 px no, 400 px
yes) and closes it at about 20% (400 px no, 500 px yes). A flick needs real speed: 300 px in 100 ms
opens (about 1100 dp/s) while 300 px in 200 ms does not; 350 px in 100 ms closes while 300 px does
not. This is Launcher3's rule: about 1 dp/ms to count as a fling, otherwise a short distance.

**Long press on an app:** a card at the icon with App info, Widgets, Customize, and the shortcuts
in a second card beside it. **Long press on empty home:** a small three-item menu at the finger:
Wallpaper and style, Widgets, Home settings. (Pixel Launcher shows exactly the same three.)

**Settings:** a large "Settings" title, then 9 rows in one rounded card, each a line glyph, title
and a subtitle that **lists what is inside**: General (Colors, icon packs, notification dots), Home
screen (Feed, grid, icons), At a Glance (What to show), Dock (Search bar, icon count), App drawer
(Hidden apps, column count, icons), Search bar (Web suggestions, global search), Folders (Row and
column count), Gestures (Taps and swipes), About (Lawnchair 15). Each opens one scrolling page with
group headers. Two levels.

**Gestures:** double tap sleeps the phone, swipe up opens the drawer, swipe down opens
notifications, Home button does nothing.

**Pixel Launcher** for reference: Home settings is a single flat page of 8 rows (notification dots,
At a Glance, add new app icons, swipe to Google app, overview suggestions, suggestions, search your
phone, rotation). Stock keeps settings to one screen.

### Niagara Launcher

**First run:** the longest and most deliberate. A full-screen notice, Agree and Continue, a
four-step carousel teaching "Find other apps in a swipe: slide along from A to Z", then **"Your
favorites"**: a checklist of suggested apps ordered by use, with the hint "Most people choose their
4 to 8 most-used apps". Then a "Heads up: it'll take some time to get used to" card with a user
quote, then tip cards on home ("Long-press to edit or add folders").

**Defaults:** no pages, no grid, no dock. Home is the clock and date, then the favourites as a
vertical list of icon plus name, and a **wave-shaped letter strip** on the right edge, with a star at
the top for favourites and only letters that have apps.

**The alphabet:** sliding a finger along the strip shows that letter's apps next to the finger and
a bubble with the letter; releasing leaves the full A to Z list open, scrolled to that letter, with
a search button at the bottom right. There is no drawer gesture at all.

**Long press on an app:** a bottom sheet with the app's name and large rows: Edit favorites, Add to
Folder, App info, Screen time, Hide from app list (with "This is a system app and can't be
uninstalled" when it applies), an Advanced expander, and Niagara settings.

**Settings:** a logo header and only **6 rows**: Productivity (Stay efficient and organized),
Themes, Niagara Pro, Help and Feedback, Community, Advanced. Nearly every feature sits on the
Productivity page, grouped: Instant access, Digital wellbeing, App organization (hide apps, folders,
suggest often-used apps, sort by usage), Shortcuts and gestures, Advanced.

### Kvaesitso

**First run:** none.

**Defaults:** no icons on home: a large clock with battery at the bottom, a search bar at the top.
Swipe down or tap the search bar opens search, which is the drawer: a Favorites block ("Pinned and
frequently used items will appear here"), all apps in 5 columns, filter chips (Online results, Apps,
App shortcuts) above the keyboard. **Keyboard up on open**, and Enter launches the highlighted match.
Swipe up opens a widgets page.

**Long press on an app:** a card with name, version and package, the shortcuts, and icon actions:
pin to favourites, App info, more. Long press on empty home does nothing.

**Settings:** 11 rows, each a glyph, title and subtitle (Appearance, Home screen: "Clock, search bar,
wallpaper, system bars", Grid and icons: "Grid size, icons, badges", Search: "Search, tags, excluded
results", Gestures, Integrations, Plugins, Language and region, Backup and restore, Debug, About).
Pages use cards of rows with switches. Gestures: swipe down search, swipe up widgets, double tap
turns off the screen (needs the accessibility service), swipe left and right do nothing.

### Olauncher

**First run:** opens Android's Default apps page so the person can make it home, then shows home
with two tips at the bottom: "Swipe up for all apps" and "Long press anywhere for settings".

**Defaults:** text only. Clock, date with battery, and 4 "App" placeholders; long-pressing a
placeholder opens an app picker. The status bar is hidden. Swipe up opens a names list with
**keyboard up**; newly installed apps carry a ✦. Swipe left opens Camera, swipe right opens Phone.

**Long press on an app in the list:** the row turns into inline actions: Uninstall, Rename, Hide,
Info, Close. **Long press on empty home:** settings.

**Settings:** one page of cards, each a header and rows with the value on the right: Olauncher
(change default launcher, about, more features), Home screen (apps on home 4, date and time on,
alignment left, screen time off), Appearance (auto show keyboard on, daily wallpaper off,
notification bar off, theme dark, bold font off, text size 1.0), Gestures (swipe left Camera, swipe
right Phone, double tap to lock off), then links.

The drawer opens on a discrete swipe and does not follow the finger; in testing it often ignored a
swipe that other launchers took.

### Fossify Home

**First run:** none. Home is empty apart from a dock of 4 apps in 5 slots. Long press on empty home:
Widgets, Wallpapers, Launcher Settings. Drawer: search bar, 5 columns, keyboard down. Long press on
an app: App info, Hide, shortcuts. Settings: one flat page with headers (Look and feel, General, App
drawer: 5 columns, search bar, auto keyboard, close drawer on launch, labels; Home screen: 6 rows).

### dlauncher today, measured the same way

Fresh install: a home page with the line "Your home page: long-press an app in the drawer and drag
it here", and a dock of 4. Drawer: opens on a slow drag between 23% and 29% (550 px no, 700 px yes),
in line with the 25% spec. Closing is deliberately lighter (commit 498d043: "a 72 dp pull or a
light flick down"): a slow drag of 150 px stayed open and 250 px (10% of the screen) closed it.
Flicks of 250 to 350 px starting in the middle of the list did not close it, while the same flick
from near the top did, and so did 600 px in 150 ms. No other launcher measured closes on so short a
pull: Lawnchair needs about 20%, Microsoft about half the screen. A close that is much lighter than
the open, plus a flick that the list sometimes swallows, is the likely source of the "unpolished"
feel next to Microsoft Launcher, where open and close follow one rule and any flick works.

## 2. Where they agree, and where they differ

| Decision | Microsoft | Nova | Lawnchair / Pixel | Niagara | Kvaesitso | Olauncher | Fossify | Verdict |
|---|---|---|---|---|---|---|---|---|
| Home pages at first start | 1 (+ feed) | 1 | 1 | none | none | none | 1 | **Agree:** one page, and it is home |
| Swipe up | drawer | drawer | drawer | (none) | widgets | drawer | drawer | **Agree** for icon launchers |
| Dock size | 5 | 5 | 4 | none | none | none | 5 slots | 5 for 5-column grids |
| Search bar on home | above dock | below dock | below dock | none | top | none | none | Differs |
| Home columns | 5 | 5 | 4 | list | 5 (drawer) | list | 5 | **5** (4 only on Launcher3) |
| Drawer columns | 5 | 5 | 4 | list | 5 | list | 5 | **5** |
| Keyboard on drawer open | down | up | down | n/a | up | up | down | Icon launchers: **down**; search-first launchers: up |
| Row of recent or frequent apps atop the drawer | recent (from launcher) | frequent | predicted 4 | favourites first | favourites + frequent | none | none | **Agree:** a usage row on top |
| Letter index | strip, present letters only | scrollbar | scrollbar | wave strip on home | none | none | none | Strip only where letters are the main path; present letters only |
| Slow drag to open the drawer | ~50% | ~17% | ~17% | n/a | n/a | discrete | n/a | Differs: Launcher3 light, Microsoft heavy |
| Flick to open or close | ~500 dp/s | ~1100 dp/s | ~1100 dp/s | n/a | n/a | n/a | n/a | Any clear flick works, in both directions |
| Open and close symmetric | yes | no (keyboard) | yes | n/a | n/a | n/a | n/a | **Agree:** same rule both ways |
| Long press empty home | overview + 3 buttons | edit mode + 3 buttons | 3-item menu | sheet | nothing | settings | 3-item menu | **Agree:** Widgets, Wallpaper, Settings |
| Overview / edit mode | zoomed pages, labelled home, + page | shrunk page, house sets default | none (menu) | n/a | n/a | n/a | none | Zoomed pages with a home marker and an add page |
| App long press: first actions | Remove, Uninstall, Select | Remove, Widgets, App info, Edit | App info, Widgets, Customize | Edit favorites, Folder, App info, Screen time, Hide | Pin, App info | Uninstall, Rename, Hide, Info | App info, Hide | **Agree:** App info always; shortcuts listed apart |
| App shortcuts in the menu | list below the actions | list below | separate card | under Advanced | in the card | no | yes | **Agree:** a separate list, below the actions |
| Settings top level | 13 rows, coloured circle + subtitle | ~17 rows + subtitle | 9 rows + content-list subtitle | 6 rows | 11 rows + subtitle | one page | one page | **Agree:** sections with glyph, title, subtitle |
| Settings depth | 3 | 2 | 2 | 2 | 2 to 3 | 1 | 1 | 2 levels, a third only for a preview page |
| Search in settings | yes | yes | no | no | no | no | no | Only past ~50 settings |
| Live preview while changing grid | yes | in onboarding | in Dock page | themes | no | no | no | Grid and icon size get a preview |
| New apps added to home | off | off | off | n/a | n/a | n/a | n/a | **Agree:** off |
| Double tap on home | lock screen | paid | sleep | double tap on the strip locks | screen off | lock, off by default | lock, a setting | Lock, where the launcher has a way to |
| Swipe down on home | search | paid | notifications | not checked | search | not checked | not checked | Differs: notifications (stock) or search |
| First run | 5 screens | 6 screens + paywall | none | ~8 screens | none | system page + tips | none | Zero to few; Niagara's favourites picker is the one worth copying |
| Ads | no | yes | no | upsell rows | no | no | no | Never |

## 3. Recommendations for dlauncher

### Settings structure

`settings.md` already follows Microsoft's model, and the research backs it: every full launcher uses
a top list of sections, each with a glyph, a title and a one-line subtitle, two levels deep. Keep it,
with these decisions:

- **Subtitles name what is inside** (Lawnchair, Kvaesitso), except where a row reports a state.
  Microsoft's "Change the layout of your apps" style says less than "Letter strip, keyboard, hidden
  apps".
- **Coloured circles on the top level only**; sub-pages use plain line glyphs (Microsoft does exactly
  this, and it keeps sub-pages quiet).
- **Order and rows**, adding sections only when they ship:

| Row | Glyph | Subtitle |
|---|---|---|
| Home screen | home | Grid, icon size, Frequent page |
| Dock (when the dock row has settings) | dock_to_bottom | Slots, the row above it |
| App drawer | apps | Letter strip, keyboard, hidden apps |
| Gestures (when the gesture table ships) | swipe | Swipes, double tap, pinch |
| Style | palette | Quick: icons, dock and Frequent (state) |
| Wallpaper | image | Pick a photo or a system wallpaper |
| Backup (when export ships) | cloud_upload | Export, import, a new phone |
| Phone settings | settings | Opens Android settings |
| About and updates | info | 0.0.14 dev, updates automatically (state) |

- **The Home screen page opens with a live preview** of the real grid (Microsoft's Icon layout page),
  as `settings.md` already says.
- **No search, no Advanced page, no account header** until there are over about 50 settings; only
  Microsoft and Nova have search, and both have well over that.
- **Settings can be reached from home's empty long press** (every launcher does this) and from the
  drawer's top bar. Microsoft also seeds a "Launcher Settings" icon on home; dlauncher does not need
  one, since the empty long press always gets there.

### Defaults for a fresh install

- **One page, and it is home.** Every launcher starts with one. With Usage Access granted, that page
  is the Frequent page; without it, the first launch shows a **favourites picker in Niagara's style**:
  a checklist of apps ordered by use (Usage Access) or by the dock roles, with "Most people pick 4
  to 8", so home is never empty. Replace the current "Your home page" hint with this.
- **Grid 5 columns**, rows fitted to the screen (5 or 6 on a phone this size), icon size M, labels on
  home.
- **Dock: 5 slots, filled by role**: dialer, messages, browser, camera, and the system Settings app,
  as Microsoft does; no labels, no background. The dock row above it starts empty and is not shown
  until the person adds to it.
- **Drawer: 5 columns, keyboard down, recent row on, letter strip on**, letters with no apps
  **left out** rather than dimmed (Microsoft and Niagara both drop them; a short strip has larger,
  easier targets). This reverses one line of `drawer.md`.
- **New apps not added to home** (all agree).
- **Gestures:** swipe up drawer, swipe down notifications, double tap lock (where the accessibility
  service is on, else nothing), pinch in the pages view.
- **No first-run carousel.** At most: make default home, Usage Access, the favourites picker. Each one
  tap, each skippable.

### Drawer close feel

Make close the mirror of open, as Microsoft and Lawnchair do:
- The panel follows the finger in both directions from the first pixel past the touch slop.
- **Release decides by velocity first, then distance:** a fling faster than 1000 dp/s goes the way
  of the fling (open or closed) whatever the distance; a slower release snaps open or closed at the
  same distance both ways. Every launcher measured uses one rule for both directions, between 20%
  (Launcher3) and 50% (Microsoft). The 72 dp close pull (about 8% here) is lighter than any of them
  and makes the drawer fall shut on a small slow pull; raise it to match the open, 25%, or lower both
  together if 25% feels heavy on his phone.
- **A downward drag closes from anywhere in the list while the list is at its top**, and the list
  must not take a downward fling at the top as an overscroll. When the list is scrolled, a downward
  drag scrolls it; the close starts only once it reaches the top, in the same gesture.
- When the keyboard is up, the first downward drag closes the drawer, not just the keyboard (Nova's
  two-step close is what to avoid).
- The settle animation takes its starting speed from the release velocity, so a flick feels thrown,
  not snapped.

### Long-press menus

- **App (home, dock, drawer): Microsoft's card shape.** A top strip of icon-over-label actions and,
  below it, the app's shortcuts as a list. Order: App info, Hide, Uninstall on drawer items; Remove,
  App info, Uninstall on home and dock items; then Rename and the Frequent pin. Show 4 actions before
  any overflow arrow, not 3 (Microsoft's 3 hides App info behind the arrow on home icons, which is
  the action everyone else puts first).
- Dragging starts from the same long press once the finger moves past the slop, and the card fades as
  the drag starts.
- **Empty home: open the pages view directly**, as Microsoft and Nova do, rather than a small menu.
  Its bottom buttons, in this order: **Widgets, Wallpaper, Settings**. Every launcher that has a
  menu or edit mode offers these three. The Calm and Quick switch moves to Settings, Style and the
  gesture table rather than taking a bottom button.

### Pages view (overview)

Keep `pages-view.md`'s zoomed-out real pages, which is Microsoft's overview. Take from Microsoft and
Nova: a label above the home page ("Home") and a one-tap way to make any page home (Nova's small
house button), an add-page card at the end, and **pinch in opens it too**. Back zooms in to the
centred page; Home goes to the home page.
