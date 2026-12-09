# Home: spacing and grid

Sudipta: "pages feel very non spacious, no empty place to long press". The cause is that
`Quick.kt` fits as many rows as the height allows (8 on his phone) and `Grid(spreadRows)` spreads
them edge to edge, with full-width cells, no side margin, and the whole cell as the touch target.
This replaces that with a fixed, airy grid (`principles.md` section 4).

Mocks: `mocks/home-spacious.png`, and `mocks/home-annotated.png`, where green marks the empty space
and yellow the touch targets.

## Numbers (reference phone, 411 × 891 dp)

| Part | Value |
|---|---|
| Grid area | top = status bar inset + 8 dp; bottom = top of the page-indicator strip |
| Spacing | setting: Spacious, **Standard**, Compact. It sets the side margin and the minimum cell width for Auto columns: Spacious 16 dp, 84 dp; Standard 12 dp, 76 dp; Compact 8 dp, 64 dp. It no longer sets a cell height. |
| Side margin | from Spacing, on each side (grid and dock alike, so the columns line up) |
| Columns | setting: **Auto**, 4, 5 or 6. Auto is `floor((width − 2 × margin) / min cell width)`, clamped to 4..6: on his phone Spacious 4, Standard 5, Compact 6. |
| Rows | setting: **Auto**, 5, 6 or 7. **Auto keeps gaps equal both ways** (Sudipta: on Compact with names off, 6 rows spread over the height left vertical gaps twice the horizontal ones). Row pitch = column width + label height (0 with names off), so the gap under a label equals the gap beside an icon. Auto rows = `round(gridHeight / pitch)`, at least 4, and never so many that a gap falls under 8 dp; no upper cap. On his phone: about 8 rows with names on, about 11 with names off. Icon size and Names under icons change Auto rows, so they go through the same keep-your-place regrid with Undo as columns and Spacing. |
| Cell | (width − 24) / columns × gridHeight / rows, so 77 × 114 dp on his phone |
| Icon | 40, 46, 52, 58 or 64 dp; default 52. At Compact or 6 columns the icon is capped so the label keeps 4 dp a side. |
| Label | 13 sp, one line, ellipsized, 4 dp under the icon; max width = cell width − 8 dp |
| Content block | icon plus label, centred in the cell both ways |
| Touch target of an app | the content block padded 4 dp: 64 × 84 dp at M. Everything else in the cell is empty space. |
| Page indicator strip | 16 dp, dots 6 dp, 8 dp apart; shown only when there are 2 or more pages and Page dots is on |
| Dock band | the icon plus 12 dp above and below (76 dp at 52 dp icons), above the navigation bar; icons at the same size as home, on the same columns as the grid, with no labels. Sudipta: the dock should be more space-efficient; the old 96 dp band left about 20 dp of dead space. |
| Navigation bar | the wallpaper runs under it; Android draws its own contrast scrim on three-button navigation |

At 5 × 6, about a third of every row is air (114 − 84 = 30 dp), and between icons there is about
13 dp horizontally. That is where his thumb long-presses.

## Empty space and the Frequent page

- A long press anywhere outside an app's touch target opens the pages view (`pages-view.md`).
  This covers:
  - the gaps around an icon inside its cell;
  - empty cells;
  - the page-indicator strip;
  - the space between the grid and the dock.
- **Frequent fills at most `rows − 1` rows** (25 apps at 5 × 6), so its last row is always empty.
  Ranking stays as it is; only the count changes.
- His own page is free-form: empty cells stay empty, and nothing packs or reflows by itself.
- A single tap on empty space does nothing. A double tap is free for a later gesture-table
  action (none for now).

## Touch on an app

- **Touch-down:** the icon and label scale to 0.92 around the icon centre in 80 ms. On release
  they spring back in 120 ms. A tap launches with clip-reveal from the icon bounds.
- Touch-down outside the target but inside the cell gives no press feedback. That spot is empty
  space.

## Edge cases

- **Large font (1.3×):** the label grows. If icon plus label is taller than 80 % of the cell, the
  label height in the row pitch grows with it, so Auto gives fewer rows.
- **Small phones:** Auto never goes below 4 rows.
- **Columns 6:** the cell is 64 dp wide; at L the icon shrinks to M so labels keep 4 dp a side.
- **Calm** is not affected.

## Left out

- Free-form placement off the grid, and overlapping items: there is no use for them.
- Labels off on home: it might be wanted later as a setting, but it isn't built now.
