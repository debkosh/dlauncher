# Wallpapers made by dlauncher

Sudipta: "we should have a few code generated soothing backgrounds like landscapes, skyscapes etc
and geometric ones which give options to select the colours you like, which gets powered by
gulal".

Mocks: `mocks/wallpapers.html`, rendered as:
- `wp-gallery.png`: the Wallpaper settings page;
- `wp-edit-hills.png` and `wp-edit-shapes.png`: the colour editor;
- `wp-all.png`: the six scenes in three gulal palettes.

The scenes in the mock are rough SVG sketches of the idea; the real ones are drawn by code.

## The idea

Six scenes, drawn by code at the phone's exact size, so they are always sharp and never a
download. Each is a recipe of a scene, a seed and a palette. gulal makes the palette, so any
choice of colours sits well together, and the scene only decides where each colour goes.

They are soothing by rule:
- few shapes and soft gradients;
- no text and no faces;
- nothing bright behind the icons' rows;
- low contrast between layers, below APCA Lc 30 between neighbours, so the eye rests and the
  icons stay the brightest thing on screen.

## Scenes

| Scene | What it is | How the palette is used |
|---|---|---|
| Hills | A sky gradient, a sun or moon low over the middle, and 5 layered ridges | Back ridges mix 65 % towards the sky (haze); front ones mix towards a deep base. |
| Sky | A tall gradient with soft blurred clouds and a sun glow | Three palette colours make the gradient; the clouds are its lightest tint. |
| Night | A near-black gradient, about 70 small stars, a moon, and 2 dark ridges | The palette only tints the sky and ridges; the stars stay white. |
| Dunes | 6 smooth S-curved bands, pale | Each band is a palette colour mixed 50 to 70 % towards white. |
| Shapes | A Bauhaus grid of circles, quarter circles, half squares and triangles, 3 columns | Palette colours mixed 45 % towards the background, so it stays quiet. In the mock they are louder than they will be. |
| Waves | 9 stacked wave bands | The palette in order, each band mixed a little more towards the background. |

- The seed sets the ridge shapes, the cloud and star positions, and the Shapes grid.
- Every scene is drawn with dithering of 1 to 2 % noise, so its gradients never band.
- For **Moves with pages**, scenes are drawn 1.5 times the screen width, so the page slide has room
  to move. Shapes and Waves repeat sideways, so their wider canvas is seamless.

## Where it lives

Settings, Wallpaper section (`settings.md`), top to bottom:
1. **Now:** a 150 dp card of the current wallpaper with a caption: "Now: Hills, Dusk colours", or
   "Now: your own picture".
2. **Moves with pages** switch, as before.
3. **Made for you:** a header ("Tap one to colour it"), then a 2-column grid of the six scenes as
   live 150 dp tiles, drawn in the current palette.
4. **Your photos or the phone's:** a row with the open-in-new glyph that opens the system picker
   (`wallpaperPicker`).

The long-press bar's **Wallpaper** button opens this same page.

## The colour editor

Tapping a scene opens it full screen, with his home's icons drawn faintly on top so he can judge
contrast. A bottom sheet holds:

- **Colours:** five palette chips (44 dp circles split into four colours, the chosen one ringed in
  the accent colour), then a **Shuffle** button.
  - Each chip is a gulal `fluent(5)` palette from its own seed.
  - Shuffle replaces the five chips with five new seeds. The last chosen palette stays first, so
    one shuffle too many can be taken back by tapping it.
- **Lean towards a colour:** a hue strip, 28 dp, with a thumb. Moving it sets gulal's `accent`, and
  the chips redraw around that hue live as the thumb moves. This is "select the colours you
  like" without a colour wheel.
- **Light / Dark:** a segmented control that sets gulal's scheme. It picks day or night tones of the
  same scene: Hills at dusk or at noon, Sky at dawn or at night. Its default follows the system
  theme.
- **Set wallpaper:** sets it on the home screen and the lock screen. It asks nothing more; the lock
  screen can be changed from Android's own picker. Home comes to the front and the wallpaper
  fades in, in 250 ms.

Swiping left or right on the preview moves to the next scene in the same colours.

Back closes the editor and changes nothing.

## Built from gulal

- dlauncher needs only a small part of gulal:
  - `env` with seed, scheme, background and accent;
  - `fluent(n)`;
  - the seeded stream;
  - its OKLCH maths.
- Port that part to Kotlin as `Gulal.kt`. Test it against gulal's shared test vectors in
  `vectors/` (the Go and TypeScript implementations are held to the same file), so a palette made
  here gives the same hex strings as gulal on the web.
- The scene's own tones are made by mixing palette colours in OKLab towards the sky, the
  background or white, as the scene table says. gulal supplies the hues and the strength; the scene
  supplies the light.

## Building notes

- Each scene is one pure function, `draw(canvas, w, h, palette, seed, dark)`. A JVM test renders
  every scene at a small size with a fixed seed and checks it against a stored hash, so a change to
  a scene is always deliberate.
- The recipe is saved as one pref, `wallpaperRecipe`, a string such as
  `hills;seed=9f2c41d0;accent=#6c7cf0;dark`.
  - When the screen size changes (a new phone, or a restored backup), it is redrawn.
  - The settings card and the tiles draw from it.
- Set it with `WallpaperManager.setBitmap(bitmap, null, true, FLAG_SYSTEM or FLAG_LOCK)`. That needs
  the `SET_WALLPAPER` permission (normal, granted at install).
- Rendering takes under 200 ms at 1620 × 2340 px. While it runs the Set button shows a small
  spinner; nothing blocks the UI thread.

## Left out

- **Live (animated) wallpapers:** a battery cost for a launcher; soothing works without motion.
- **Downloaded or daily wallpapers:** no network, as everywhere in dlauncher.
- **A free colour picker:** the hue lean and Shuffle reach any look gulal can make, and every look
  it makes works.
