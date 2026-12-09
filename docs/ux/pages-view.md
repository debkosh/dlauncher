# The pages view (zoomed out)

This replaces the white floating card of Calm, Wallpaper and Settings that opens on a long press of
empty space. It takes over and tightens the arrange-view section of `app-actions.md`, and where the
two differ, this spec wins. It is modelled on Microsoft Launcher's page view (his screenshot) and
One UI's.

Mocks: `mocks/pages-view.png` (his home page, Frequent peeking) and `mocks/pages-view-end.png` (the
add page at the end).

## Jobs, most frequent first

1. Reach the wallpaper, settings or Calm from home without hunting. Weekly.
2. See all pages and jump to one.
3. Add, remove or reorder a page, or choose which page is home. Rare.
4. Move an app to another page without dragging it across every page in between.

## Open and close

| Gesture | Result |
|---|---|
| Long press empty space on any page (`home-spacing.md`) | `LONG_PRESS` haptic, then zoom out in 250 ms with emphasized decelerate. The page scales around its centre to the thumbnail rect, the dock slides down out of view, and the bottom bar rises 24 dp and fades in. |
| Pinch in with two fingers on home | The same, following the pinch, and committing past 50 %. |
| Tap a page | Zoom in to that page in 200 ms (emphasized accelerate); the view closes. |
| Tap empty space (the dim area) | Zoom in to the centred page. |
| Back | Zoom in to the centred page. |
| Home | Zoom in to his home page. |

## Layout (reference phone)

| Part | Value |
|---|---|
| Background | the wallpaper, dimmed with `#000` at 50 % (fades in with the zoom) |
| Page thumbnail | 291 × 485 dp (scale 0.71 of the grid area), centred, top at 96 dp, 20 dp corners, 1.5 dp `#FFFFFF55` outline, 2 dp white for the centred one |
| Neighbours | 12 dp gap, so 48 dp of each neighbour shows |
| Header above each page | 48 dp: a home button (40 dp) on the left, the page name in the middle (14 sp, medium; "Home", "Frequent", or "Page 3"), and delete (40 dp) on the right |
| Dots | under the thumbnails, 6 dp |
| Bottom bar | 112 dp above the nav bar, three 56 dp round buttons (`#FFFFFF22`) with 24 dp glyphs and 12 sp labels, 24 dp apart: **Wallpaper**, **Calm**, **Settings** |
| Last thumbnail | an add page: a dashed 2 dp outline with a 40 dp "+", headed "New page" |

The thumbnails are the real pages drawn at scale (icons included, labels left out below 0.75
scale), not placeholders.

## Gestures

| Element | Gesture | Result |
|---|---|---|
| Page | swipe sideways | Scroll the thumbnails and snap one to the centre. Uses paging slop and a 1000 dp/s fling. |
| Page | long press (on the page itself, not an app on it) | Lift the page to 1.04 with a haptic; drag sideways to reorder, and the others slide aside in 150 ms. Frequent stays where he puts it; any page can come first. |
| App on a thumbnail | long press | Lift the app out at its full size under the finger. Dragging over another thumbnail, held 500 ms, centres that page. It drops into the nearest cell (by cell centre, never missing in a gutter), making room if that cell is full. Dropping off the pages cancels. While dragging, the page headers fade out (100 ms) and the drop bar (Remove, App info, Uninstall) takes their place. |
| Home button | tap | That page becomes home: the button fills (`#FFFFFF26` circle) and the home button returns there. Exactly one page is home. |
| Delete | tap | Remove the page, keeping its apps in the drawer, with a 4 s Undo snackbar ("Removed Page 3, 6 apps"). On Frequent it reads "Frequent page off", with Undo, and turns the setting off. Hidden when it is the only page. |
| Add page | tap | Create an empty page there and zoom in to it. |
| Wallpaper | tap | Our Wallpaper settings page (`settings.md`, `wallpapers.md`); Back returns to home. Its last row opens Android's chooser. |
| Calm | tap | Switch to Calm (the view closes into Calm's home). |
| Settings | tap | Launcher settings (`settings.md`). |

A **Widgets** button joins the bar, first in the row: Widgets, Wallpaper, Calm, Settings. It opens the widget picker (`widgets.md`).

## Motion

- **Zoom out:** 250 ms, emphasized decelerate.
- **Zoom in:** 200 ms, emphasized accelerate.
- **Reorder slide and app settle:** 150 ms, standard.

A touch during the zoom takes over at its current scale.

## Edge cases

- **One page only:** no neighbours, and the add page peeks on the right.
- **Calm:** a long press on Calm's empty space opens a Calm version of the same bar (Wallpaper,
  Quick, Settings) over its list, without thumbnails.
- **Drawer open:** this view never opens from the drawer.

## Left out

- **Lock home layout:** it might be useful later, but he hasn't asked for it.
- **Page names that can be edited:** the position and the home mark are enough for now.
- **The Undo button from `app-actions.md`:** the snackbar covers undo where it matters. A stack of
  undos is not worth a button.
