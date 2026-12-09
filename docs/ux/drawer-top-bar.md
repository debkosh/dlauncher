# The drawer's top bar

The bar is the search field plus two ways out: Android settings and launcher settings. Sudipta asked
for both icons. Principles: sections 2, 4 and 9.

## Layout

```
 status bar (dark icons on a light drawer, light on dark)
 ┌──────────────────────────────────────────────┐
 │ 🔍  Search apps                    [⚙︎]  [≡]  │  48 dp pill, 16 dp side margins, top = status inset + 8 dp
 └──────────────────────────────────────────────┘
 recent row ...
```

| Part | Value |
|---|---|
| Pill | 48 dp tall, 24 dp corners, surface-container-high (light `#E9EBF0`, dark `#2B2C30`), 16 dp margins |
| Leading | 24 dp search glyph at 12 dp, then 16 sp "Search apps" in on-surface-variant |
| Trailing, empty query | two 40 dp icon buttons, 4 dp from the pill's end: **Phone settings** (the system gear glyph) and **Launcher settings** (the "tune" sliders glyph). Content descriptions: "Phone settings" and "Launcher settings". |
| Trailing, while typing | both are replaced by one 40 dp clear (×) button |
| Gap below the pill | 8 dp, then the recent row |

The gear for Android, because that is what the Settings app looks like everywhere. Sliders for
ours, so the two never get mixed up.

## Gestures

| Element | Gesture | Result |
|---|---|---|
| Pill | tap | Focus the field, keyboard up |
| Phone settings | tap | `Settings.ACTION_SETTINGS`; the drawer stays open behind it, so back returns to it |
| Launcher settings | tap | `SettingsActivity` |
| Clear | tap | Empty the query; the keyboard stays up |
| Any of them | long press | A tooltip with the name (Android's default `tooltipText`); nothing else |
| Swipe down on the bar | | The same as pulling the list down at its top: closes the drawer |

## Insets and theme

- **Status bar icons:** dark on a light drawer, light on a dark one, switched as the drawer opens
  past 50 % and back as it closes past 50 %.
- **Navigation bar:** the list is padded by its height with `clipToPadding = false`. The last row
  must never sit under the three buttons (his screenshot showed that).
