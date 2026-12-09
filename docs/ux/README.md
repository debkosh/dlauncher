# UX specs

One spec per screen, written in the UX role (`roles/ux.md`) before code. Where the four specs
disagreed, this is what the build follows:

- **Drawer keyboard:** down on open, as `drawer.md` decides; a setting turns it up.
  `home-quick.md`'s "keyboard up" and design.md's line follow the drawer spec.
- **Thresholds:** the drawer opens at 25% of the screen or a 1000 dp/s fling. It closes with a
  72 dp pull or a 300 dp/s flick down, also when the list reaches its top mid-swipe, because
  Sudipta found 25% far too long a drag to close (`drawer.md`); short panels such as the dock row use half their height or 500 dp/s
  (`home-quick.md`). Slop and long press come from the system.
- **When usage is read:** when home leaves the front, applied at the next return
  (`home-quick.md`); `calm.md`'s "read when home comes to the front" follows it.
- **Calm's list:** the dock apps first, then Frequent, without hidden apps. Quick keeps dock
  apps off Frequent, so Frequent alone would leave Phone and Messages off Calm.
- **Long press on empty space:** the small home menu for now (`home-quick.md`, `calm.md`);
  `app-actions.md`'s zoomed-out pages view replaces it when own pages arrive.

## In the first build

Quick: Frequent page, dock, dock row with the gear, swipe up for the drawer, swipe down for
notifications. Drawer: recent row, A to Z, letter strip, tiered search, Enter opens the top
match, hidden apps in search. Calm: clock and names. Actions: the app's shortcuts, pin a
Frequent slot, add to the dock or its row, rename, hide, app info, uninstall. Settings and
automatic updates (dev and stable channels).

## Next

Drag and drop with edit mode, own pages with widgets and shortcuts, undo (`app-actions.md`);
Calm's pause and schedule (`calm.md`); onboarding; export and import.
