# Quick settings tiles

dlauncher offers tiles for the phone's quick settings panel (the one pulled down from the top), for
switches a phone leaves out. Each is added the usual way: pull the panel down, tap the pencil, and
drag the tile in. They need dlauncher installed, not set as home.

## Auto brightness

Some phones have no tile for it (ASUS's ROG among them), so turning it on or off means opening
settings. Sudipta used a separate app for this tile before.

| State | Tile |
|---|---|
| Allowed, auto brightness on | active, "Auto brightness", "On" |
| Allowed, off | inactive, "Auto brightness", "Off" |
| Not yet allowed | inactive, "Auto brightness", "Tap to allow" |

- **Tap:** turns it on or off at once. The tile follows changes made elsewhere while the panel is
  open.
- **First tap:** Android lets an app change this only after "Modify system settings" is allowed
  for it, and only on Android's own page. So the first tap closes the panel and opens that page
  for dlauncher (after unlocking, if the phone is locked); he turns on "Allow modifying system
  settings" and comes back. The tap that opened the page changes nothing; the next one does. No
  screen of our own comes first: the tile's "Tap to allow" already says what will happen, and the
  page says the rest.
- The icon is Material's "brightness auto" (the sun with an A). The other "On"/"Off" words are the
  ones Android's own tiles use.

## Later

The Calm tile (calm.md) joins here when Calm's switch is built.
