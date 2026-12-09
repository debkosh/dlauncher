# dlauncher UX principles

These are the rules every screen follows. Where an older spec in `docs/ux/` disagrees, these rules win.
Numbers are in dp and ms. The reference phone is Sudipta's Samsung: 1080 × 2340 px at 2.625, which is
411 × 891 dp, with three-button navigation. The bar for polish is Microsoft Launcher, his daily
launcher. Sources are at the end.

## 1. Instinct first

1. **The finger is the cursor.** Whatever the finger touches responds on the frame of touch-down,
   moves with the finger, and lands where the finger lets go. Nothing waits for the lift that it
   could already show.
2. **Press, slide, release is one gesture.** Long-press an app and slide onto a shortcut, then lift,
   and the shortcut opens. Long-press and slide off, and the app is being dragged. Never make him
   lift and tap again for something the slide already said.
3. **Everything that sits on a page can be dragged:** apps, shortcuts, widgets, popup shortcuts,
   dock slots, drawer apps, and pages in the pages view. If it can be placed, it can be picked up.
4. **Empty space is a control.** A long press on any spot that is not an item opens the pages view.
   Every page keeps room for that (section 4).
5. **Learned gestures keep their meaning.** Swipe up opens the drawer, swipe down pulls down
   notifications, a long press shows the item's options, back closes the top layer, and home goes
   home. We never give a familiar gesture a new meaning. A gesture that only we have (two-finger
   swipe, double tap) is a shortcut to something that can also be reached in plain sight.
6. **One layer at a time, and back peels it.** Popup over page, drawer over home, sub-page over
   settings. Back, or a tap outside, closes the top layer only. Home from anywhere lands on his home
   page, with every layer closed.
7. **No dead ends, no confirm dialogs for undoable things.** Removing or hiding shows a 4-second
   snackbar with Undo. Only uninstall asks, and that dialog is Android's.
8. **Fewer, better.** A screen, button or setting earns its place by being used weekly or more.
   Rare actions go one level down, never onto the main surface. No screen exists only to hold a
   button. No placeholder screens for features that are not built.

## 2. Touch and targets

| What | Value |
|---|---|
| Smallest touch target | 48 × 48 dp, even where the glyph is 24 dp |
| Gap between two targets | 8 dp or more |
| App icon target | icon plus label, padded 4 dp: about 64 × 84 dp. **Not the whole cell.** The rest of the cell is empty space. |
| Settings row | 72 dp with a subtitle, 56 dp without |
| Popup shortcut row | 52 dp |
| Icon button in a bar | 48 dp target, 24 dp glyph |
| Screen side margin | 16 dp for lists and settings, 12 dp for the home grid |

**Thumb reach.** About half of all phone use is one-handed, and about 75 % of people touch only with
a thumb (Hoober). On a 891 dp tall screen the thumb reaches the bottom 60 % comfortably; the top
quarter is a stretch.
- Frequent actions sit low: the dock, the drawer's search when typing, and the popup's shortcuts
  next to the finger.
- Rare or dangerous actions may sit high or far: uninstall, delete page, and settings.
- Nothing that is used many times an hour lives in the top 25 % of the screen.

## 3. Timing and thresholds

Use the system's values where they exist, so his accessibility settings still apply.

| What | Value | Source |
|---|---|---|
| Touch slop (a tap becomes a drag or scroll) | `ViewConfiguration.scaledTouchSlop`, 8 dp | Android |
| Paging slop (a sideways page swipe) | `scaledPagingTouchSlop`, 16 dp | Android |
| Long press on items and empty space | 0.75 × `longPressTimeout`, 300 ms by default | Launcher3 |
| Long press then move = drag | 12 dp from the press point, outside the popup | Launcher3 uses 16 |
| Double tap | `doubleTapTimeout`, 300 ms | Android |
| Fling (counts as a throw) | 500 dp/s or more, the same both ways for the drawer and panels; 1000 dp/s for sideways pages | ours, after the launcher survey |
| Drawer opens | 25 % of the screen or a fling | ours |
| Drawer closes | with the list at its top: a 72 dp pull, or a 500 dp/s flick down **starting anywhere on the list**. With the list scrolled, a downward fling scrolls it, and any overscroll past the top carries into the close | Sudipta asked for the light close; the survey found mid-list flicks swallowed |
| Edge page-flip while dragging | the finger within 24 dp of a side edge for 500 ms; then every 800 ms | Launcher3 |
| Drag hover reflow | the finger held 150 ms over a filled slot | ours |
| Drop bar (Remove, App info, Uninstall) | 56 dp tall, directly under the status bar; a target only takes the item once the finger is inside it, and it highlights first | Launcher3 |
| Undo snackbar | 4 s | M3 |

**Response time** (Nielsen): within 100 ms feels instant, so all feedback lands within 100 ms. Within
1 s keeps him in flow, so any screen is fully drawn within 1 s. If something takes longer than 1 s,
show its progress in place.

## 4. Space and layout

**Spacious beats dense.** A page shows fewer, larger targets with air between them. The grid has
fixed rows; it does not stretch rows to fill the screen.

- **Home grid on the reference phone:** 5 columns × 6 rows, 12 dp side margins. That gives a
  77 × 113 dp cell: a 52 dp icon, a 4 dp gap, and a 13 sp label on one line, so about 72 dp of
  content and about 41 dp of air in every row. Launcher3's large-phone grid, 5 × 5 at 56 dp, is
  the same idea.
- **Rows:** the usable height (between the status bar plus 8 dp and the page indicator) divided by
  the smallest row pitch, 104 dp, rounded down, at most 7. Columns are a setting: 4, 5 or 6.
- **Empty space is real.** The gaps between rows and the cell outside each icon's target take a long
  press. The Frequent page fills at most `rows − 1` rows, so its bottom row is always empty
  space too.
- **Edge to edge.** The wallpaper runs under the status bar and the navigation bar. Content is
  inset by `systemBars` and `displayCutout`. On home, the wallpaper shows behind the three
  buttons. In the drawer and settings, the three buttons sit on a solid band in the page's colour
  (Sudipta wants them clearly visible); lists end above it, and no row ever sits under the buttons.
- **Spacing scale:** 4, 8, 12, 16, 24, 32 dp. No other values.
- **Type scale** (sp): 11 label small, 13 icon label, 14 body and subtitle, 16 row title and
  shortcut, 22 page title. Sentence case everywhere. No all-caps except a 12 sp section header.

## 5. Feedback

Every touch gets an answer within 100 ms, sized to what the touch means.

| Touch | Answer |
|---|---|
| Touch down on an app | The icon scales to 0.92 in 80 ms (standard decelerate). On release it springs back to 1.0 in 120 ms. |
| Tap an app | Press feedback, then the launch animation from the icon (`ActivityOptions.makeClipRevealAnimation` from the icon's bounds). |
| Long press recognised | `HapticFeedbackConstants.LONG_PRESS`. The icon lifts to 1.06. The popup opens. |
| Drag starts | No second haptic. The icon follows the finger at 1.06 with a soft shadow. Its old slot, and the slot under the finger, show a 2 dp rounded outline (white, 40 %) so the landing spot is always visible. |
| Drag crosses a target (slot, drop bar, page edge) | `CLOCK_TICK` once on entry. The target highlights. |
| Drop | No haptic. The icon settles into its slot in 150 ms. |
| Tap a row or button | An M3 ripple at 10 % of the content colour (pressed state layer). |
| Toggle | The switch moves; no ripple on the whole row. The change applies at once, with no Save. |

Haptics are only for reaching a state (long press, crossing a target, hitting a threshold), never on
a plain tap.

## 6. Motion

Motion shows where something came from or went. Anything else is cut. All motion can be interrupted:
a new touch takes over from wherever the animation is.

| Kind | Duration | Easing |
|---|---|---|
| Press scale | 80 ms in, 120 ms out | standard decelerate `(0, 0, 0, 1)` |
| Popup open | 150 ms: scale from 0.9 at the arrow, plus fade | emphasized decelerate `(0.05, 0.7, 0.1, 1)` |
| Popup close | 100 ms fade | emphasized accelerate `(0.3, 0, 0.8, 0.15)` |
| Panel or sheet enter (dock row, pages view) | 250 ms | emphasized decelerate |
| Panel or sheet exit | 200 ms | emphasized accelerate |
| Drawer follows the finger, then settles | with the finger; settle 200 ms from where the finger left it | standard decelerate |
| Settings sub-page push and pop | 250 ms, slide 30 % plus fade | standard `(0.2, 0, 0, 1)` |
| Item settles after a drop or a reflow | 150 ms | standard |

- **Enter slower than exit.** An exit runs at about 80 % of its entry.
- **The more often an animation is seen, the shorter it is.** Anything seen many times an hour
  stays at 150 ms or less.
- **Nothing exceeds 300 ms.** Nielsen's group calls 500 ms "a real drag".
- **No fades for spatial moves.** Something that goes somewhere slides there. A fade is only for
  appear and disappear in place.
- **Going home is instant.** The home button with the drawer open closes it in 200 ms; with home
  already showing, it goes to his home page in 250 ms. There is never a cross-fade of the whole
  screen.

## 7. Popups and menus

- **Anchored, never floating.** A popup belongs to the thing pressed and points at it with a
  12 × 10 dp arrow. It never covers the pressed item or its label.
- **Placement:** above the item when it fits below the status bar plus 8 dp; otherwise below the
  label. Horizontally, it lines up with the item's edge on the side nearer the screen edge, and is
  clamped to 8 dp from the screen edges.
- **Order from the finger outward:** shortcuts nearest the item, in the app's own order, so press,
  slide, release reaches them. The action row is the far end (top when the popup is above, bottom
  when below). At most 4 shortcuts.
- **Look:** 280 dp wide, 20 dp corners, surface container colour (dark `#2B2C30`, light `#F3F3F6`),
  8 dp elevation. Shortcut rows are 52 dp with a 32 dp icon and 16 sp text. The action row is
  64 dp of icon buttons (24 dp glyph over an 11 sp label).
- **No scrim on home.** The rest of the page stays visible but cannot be touched; a tap anywhere
  else closes the popup.
- **The empty-space long press opens the pages view, not a menu.**

## 8. Settings

Microsoft Launcher's pattern, tightened with Android's settings guidelines:

- **Main page:** a list of 72 dp sections. Each has a 40 dp tinted circle (the hue at 16 %) with a
  24 dp glyph in that hue, a 16 sp title, and a 14 sp subtitle that names what is inside, or the
  current state when there is one thing. Ordered by how often he goes there.
- **Sub-pages:** one level only. Rows show the current value as the subtitle. A choice of 2 to 5
  short values (a number or one short word) is a segmented control on the row (one tap); more
  values, or long ones, open a bottom sheet of radio rows. On/off is a switch at the row's end, and tapping the row flips it.
- **Never cycle a value on tap.** Tapping "Columns 5" must not quietly turn it into 6.
- Changes apply at once and show live; there is no Save and no Apply. A page whose settings change
  how home looks keeps a live preview pinned at its top, so the result is visible while the finger
  is still on the control.
- **Show, don't name.** Where a value is visual (icon size, shape, name size), the segments show it
  (three squares of growing size, the five shapes, "Aa" at three sizes) rather than words like
  "Medium".
- A change that moves his apps (fewer columns or rows) is not confirmed first; it applies and
  offers Undo for 4 seconds.
- A row that leaves the launcher (Phone settings) carries an "open in new" glyph at its end.
- About 10 to 15 rows on a page at most. Section headers only where a page has two or more groups.
- No search until there are more than 30 settings.
- The page follows the system's dark or light theme, and the navigation and status bars match it.

## 9. Back, home and navigation

- **Back** (his three-button phone sends it as a key) closes the top layer: popup, then sheet, then
  the pages view, then the drawer, then a settings sub-page. On home with nothing open, back does
  nothing.
- **Home** with a layer open closes all layers. With home already showing and not on his home
  page, it scrolls to his home page. On his home page, it does nothing.
- **Predictive back:** declare `android:enableOnBackInvokedCallback="true"`, and register an
  `OnBackInvokedCallback` only while a layer is open, so the system's back-to-home animation stays
  untouched. On gesture navigation the drawer and sheets follow the back progress (scale toward
  0.9 and slide toward the edge). On three-button navigation back simply fires.

## 10. Writing

- Names are nouns he would say: "Home screen", "Dock", "App drawer", not "Configure layout".
- A subtitle is under 45 characters, says what is inside or the current value, and never repeats
  the title.
- Use no "Are you sure?", no exclamation marks, and no "please".

## 11. How to judge a build

Look at it on the emulator at the reference size, in dark and light. For each screen ask:

1. What does the finger touch first, and does it answer within one frame?
2. Can I long-press empty space on this page? Show the spot.
3. Is anything under the three nav buttons or the status bar?
4. Is there an animation longer than 300 ms, or a fade where something moves?
5. Does every popup or sheet point at, or come from, what made it?
6. Would Microsoft Launcher, Pixel or One UI do this differently, and is ours better, or only
   different?

## Sources

- Material 3 motion tokens and easing: material-components-android `docs/theming/Motion.md`.
- State-layer opacities (pressed 10 %): Material 3 tokens.
- `ViewConfiguration` defaults, including the 400 ms long press since Android 11: AOSP `ViewConfiguration.java`.
- Popup placement, timings, 4 shortcuts and the 16 dp drag threshold: Launcher3 `ArrowPopup.java`,
  `PopupPopulator.java`, `PopupContainerWithArrow.java` and `dimens.xml`.
- 0.75 × long press: Launcher3 `CheckLongPressHelper.java`. Grid profiles: `device_profiles.xml`.
- Settings rules: source.android.com/docs/core/settings/settings-guidelines.
- Edge-to-edge and insets: developer.android.com edge-to-edge guide.
- Predictive back: developer.android.com predictive back guide.
- Gestures: Apple Human Interface Guidelines, Gestures.
- Response limits and animation duration: nngroup.com.
- Thumb reach: Hoober, UXmatters, 2013 and 2017.
- Microsoft Launcher: Sudipta's screenshots in `.research/sudipta-refs/`.
