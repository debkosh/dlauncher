# Wallpapers made by dlauncher

Sudipta: "we should have a few code generated soothing backgrounds like landscapes, skyscapes etc
and geometric ones which give options to select the colours you like, which gets powered by
gulal".

And then: "gulal should always be our guide for color choices … that way our wallpapers can
cleanly switch based on the android color scheme … a standalone framework where we can easily
create new ones by creating some svg like code and then colors assigned to elements which is
user controlled in a defined way … the moon position based on time of day and sun in daytime …
moon shape based on moon cycle".

Mocks of the first idea: `mocks/wallpapers.html` and `wp-*.png`. The scenes there are rough
sketches; the real ones are scene files, drawn by code.

## The idea

- A wallpaper is a **scene file**: a few lines in an SVG-like format, in `app/src/main/assets/scenes/`.
  A new scene is a new file, not new code.
- **Every colour comes from gulal.** An element names a palette colour and how many lightness
  steps it sits from the page or from another element. gulal's `shade` makes the tone, so one
  file draws both the light and the dark scheme, and any palette works in it.
- **It follows the phone.** Light or dark goes with the phone's dark theme (or his choice), and
  the sun and moon are where they are now, the moon in its true phase.
- **Soothing by rule:** few shapes, soft gradients and haze, no text, no motion. Nothing is ever
  animated; the picture is only redrawn when what it shows changes.

## Scenes

| Scene | What it is | Its own options |
|---|---|---|
| Ranges | Mountain ranges fading into haze, a sun by day, the moon and stars by night | Ranges 3 to 6; Stars none, a few, many |
| Hills | Soft rolling hills under a wide sky, sun or moon | Hills 2 to 5 |
| Dunes | Long dunes, one behind another, sun or moon | Dunes 3 to 6 |
| Sea | A far horizon and swells coming in, sun or moon | Swells 3 to 8 |
| Aura | Soft glows of the palette drifting into each other, with film grain | none |
| Contours | A topographic map: faint level lines over a soft wash | Lines few, some, many |
| Shapes | Quiet Bauhaus shapes over the three pages, with room to breathe | none |

Every scene is drawn three screens wide, so pages can slide over it.

## Scene files

```xml
<scene name="Ranges" order="1">
  <option id="ridges" label="Ranges" min="3" max="6" value="4"/>
  <sky top="c0 -3" bottom="c0 +2.5 from sky.top" horizon="55"/>
  <stars when="night dark" count="40" fill="c1 +9 from sky"/>
  <sun r="3.4" fill="c1 +3 from sky" glow="0.5" low="50" high="16"/>
  <moon r="2.8" fill="c1 +9 from sky" glow="0.3"/>
  <ridge repeat="ridges" y="58 .. 86" amp="5 .. 3" fill="c0 -2 .. -5 from sky" haze="0.5"/>
</scene>
```

- **Place:** `x` in percent of the picture's width (three screens), `y` in percent of its height,
  sizes in u, one percent of the height.
- **Colour:**
  - `c0` to `c4` are the palette's five colours (gulal `fluent(5)` over a 110° arc).
  - `c0 -2` is two steps darker than the page, `c1 +3` three steps lighter.
  - `from sky` steps from another element instead (`sky` is the sky's horizon, `sky.top` its top).
  - `c2 away 3` is three steps away from the page: darker on light, lighter on dark.
  - `mix(a, b, t)` mixes two colours.
- **Numbers:** a value, an option's id, `a .. b` across an element's repeats, or `rand(a, b)` from
  the seed.
- **When:** `when="day"`, `night`, `light`, `dark` or several together (`night dark`).
- **Elements:**
  - `sky`: a vertical gradient;
  - `glow`: a soft light;
  - `sun` and `moon`: on an arc by the time, the moon shaped by its phase;
  - `stars`;
  - `ridge`: land or water under a noise line, with haze and swell;
  - `circle`, `half`, `ellipse`, `rect`;
  - `mesh` with `blob`s: a soft mesh gradient;
  - `contours`.
- **Options:** `<option>` declares the scene's own choices: a range, named choices or a switch.
  The customise screen builds its controls from them.

## Bound to the time

- **Sun:** it rises at the left of its path and sets at the right, highest at solar noon. Sunrise
  and sunset come from the date at a latitude of 25°, so no location is asked for.
- **Moon:** its phase counts synodic months (29.53 days) from a known new moon. It crosses the
  sky about phase × 24.8 hours after the sun, so a full moon is up at midnight and a thin crescent
  near sunset. The lit part is cut by the terminator: waxing is lit on the right, waning on the left.
- **Day and night:** `when="day"` while the sun is up. The scheme **Sun** is light by day and dark
  by night.

## Where it lives

Settings, Wallpaper section (`settings.md`), top to bottom:
1. **Now:** the wallpaper strip, captioned "Now: Ranges", or "Now: your own picture".
2. **Moves with pages**, as before.
3. **Your photos or the phone's:** opens the system picker.
4. **Made for you:** every scene as a tile showing home as it would look now, in his colours, three
   to a row; the current one outlined. A tap opens Customise.

## Customise

At the top, his home on the scene, with faint icons; under it, the whole picture with home's window
outlined. Below, a sheet built from what the scene declares:

- **Colours:** five chips of the palette, and **Shuffle** (a new seed: new colours and new shapes).
- **Hue:** a slider that leans the palette towards a hue (gulal's `accent`).
- **Light or dark:**
  - **Auto** (the default) follows the phone's dark theme;
  - **Light** and **Dark** stay put;
  - **Sun** is light while the sun is up.
- **Sun and moon** (scenes that have them): **Follows the time of day**, on by default. Off, a slider
  holds the sun and moon at one hour.
- The scene's own options.
- **For your icons:** **Dim**, up to 60 %, and **Blur**.
- **Where home sits** and **zoom:** drag the picture or the strip to move home's window across the
  three screens; pinch to zoom up to 2×.
- **Set wallpaper** saves. If our scenes aren't the wallpaper yet, Android's own preview opens to
  confirm it once (an app can't set a live wallpaper by itself). Back changes nothing.

Not offered:
- **The phone's accent as a colour source:** Android takes its accent from the wallpaper, so
  following it would chase our own tail.

## The wallpaper service

`SceneWallpaper` is a live wallpaper that is never animated:
- It draws the picture once, into a bitmap, in the background. Drawing three screens wide at about
  3.5 million pixels takes a fraction of a second.
- It slides the bitmap as pages turn: home at **Where home sits**, half a screen per page.
- It draws again only when something shown changes:
  - his look;
  - the scheme;
  - the screen's size;
  - the sun or moon moving a visible amount. While it shows, it checks every five minutes; while
    hidden, never.
- It reports its colours. From Android 12 it also sets its own hint:
  - "supports dark text" on the light scheme, so home's labels turn dark as home-quick.md says;
  - "dark theme" on the dark one.
- An app update keeps it as the wallpaper.

The look is one pref, `wallpaperLook`: a JSON object with
- the scene;
- seed, hue, scheme and hour;
- the option values;
- start, zoom, dim and blur.

It syncs with his other settings.

## Built from gulal

- `Gulal.kt` ports what dlauncher needs of gulal v0.4.0:
  - the `env`;
  - `fromText`, `fluent(n)` and `hue(h)`;
  - a colour's `shade(steps, from, up)`;
  - `mix(a, b, t)`;
  - the seeded stream;
  - the OKLCH maths.
- `GulalTest` holds it to gulal's shared vectors (`app/src/test/resources/gulal-vectors.json`,
  trimmed from gulal's), about 2,200 calls, hex for hex.
- `shade` and `mix` were added to gulal for these scenes (spec §5.12, §5.13). Steps ease into a
  floor and a ceiling, so dark ridges never crush to black.

## Building notes

- `SceneFile` parses a scene and builds its layers; `Scenes` is the drawing kit. It is a small
  rasteriser working row by row in float sRGB, dithered with fine grain, so gradients never band.
  It is pure Kotlin, so the same code runs on the phone and in JVM tests.
- `ScenesTest`:
  - every scene draws in both schemes, by day and by night, the same each time;
  - the light scheme is light and the dark one is dark;
  - the moon's phase on known dates;
  - sunrise and sunset;
  - the window's placement;
  - colour expressions.
- To look at the scenes: `SCENES_PREVIEW=<dir> ./gradlew :app:testDebugUnitTest --tests
  app.dlauncher.ScenesPreview --rerun`. It writes, per scene, home through a day in light and a
  night in dark, with the APCA of white and dark labels, and the whole picture.

## Left out

- **Animation:** a battery cost for a launcher; soothing works without motion.
- **Downloaded or daily wallpapers:** no network, as everywhere in dlauncher.
- **A free colour picker:** Shuffle and the hue lean reach any look gulal can make, and every look
  it makes works.
- **His location for the sun:** the time zone is enough for a calm sky.
