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

- A wallpaper is a **scene file**: plain drawing steps, in `app/src/main/assets/scenes/`, made by
  [sature](https://github.com/debkosh/sature), the scenes' own library. A new scene is a new file, not new code.
- **Every colour comes from gulal.** An element names a palette colour and how many lightness
  steps it sits from the page or from another element. gulal's `shade` makes the tone, so one
  file draws both the light and the dark scheme, and any palette works in it.
- **It follows the phone.** Light or dark goes with the phone's dark theme (or his choice), and
  the sun and moon are where they are now, the moon in its true phase.
- **Soothing by rule:** few shapes, soft gradients and haze, no text, almost no motion. The
  one movement is the sun and moon catching up when home shows again after a while (below);
  otherwise the picture is only redrawn when what it shows changes.

## Scenes

| Scene | What it is | Its own options |
|---|---|---|
| Ranges | Mountain ranges fading into haze, a sun by day, the moon and stars by night | Ranges 3 to 6; Stars none, a few, many |
| Hills | Soft rolling hills under a wide sky, sun or moon | Hills 2 to 5 |
| Forest | Pine woods on ridges, one behind another, in mist, sun or moon; greens by default | Ridges 3 to 6 |
| Meadow | Green rolling meadows with a few round trees, sun or moon; greens by default | Hills 2 to 4 |
| Dunes | Long dunes, one behind another, sun or moon | Dunes 3 to 6 |
| Sea | A far horizon and swells coming in, sun or moon | Swells 3 to 8 |
| Aura | Soft glows of the palette drifting into each other, with film grain | none |
| Lake | Snowy mountains and pine woods, mirrored in still water | none |
| Peak | A lone snow-capped mountain over a lake | none |
| Clouds | A sea of clouds with peaks standing out of it | none |
| Islands | Steep islands in quiet water | none |
| Buttes | Desert rocks in a haze | none |
| Backwaters | Palms on a bank, mirrored in the water | none |
| Aurora | Northern lights over snow and pines, the moon by night; faint in light | none |
| Birches | Birch trunks in a misty wood, leaves on the ground | none |
| Contours | A topographic map: faint level lines over a soft wash | Lines few, some, many |
| Shapes | Quiet Bauhaus shapes over the three pages, with room to breathe | none |

Every landscape has the sun and moon, but for Aurora, which has only the moon, and Birches, a wood;
the three abstract scenes have no sky to put them in.

Every scene is drawn three screens wide, so pages can slide over it.

## Scene files

sature describes the scenes; each app draws them in its own language. The format is sature's
[DRAWING.md](https://github.com/debkosh/sature/blob/v0.4.0/DRAWING.md): steps such as a wash, land under a line,
stars or water, with every length finished and every colour a rule for gulal (`c2 -3 from sky`: the
colour in slot c2, three steps darker than the sky). One file serves every hour, light and dark, every
option and any colours. The files here are the phone ones, 138.6 u wide (u is one percent of the
height), from sature `v0.4.0`: `go run ./cmd/describe <folder>` there, then
`<scene>-phone.json` as `<scene>.json`. Never edit them here.

A file declares its colours by slot, each with its label and starting value, and its options. The
customise screen builds its controls from them.

Colours are split by what they paint: the sun, the moon, the sky and the land each have their own.
Looks saved while some shared one (before `format` 2 of the look) keep what he had: each new part
takes the colour it shared, unless that was the scene's own (`Look.split`).

## Bound to the time

- **Sun:** it rises at the left of its path and sets at the right, highest at solar noon. Sunrise
  and sunset come from the date at a latitude of 25°, so no location is asked for.
- **Moon:** it crosses the sky by night, from sunset to sunrise, as the sun does by day: a simple
  rule, so the sun and moon are never up together. Its shape is the real phase, counting synodic
  months (29.53 days) from a known new moon; the lit part is cut by the terminator, waxing lit on
  the right and waning on the left. Near new moon it is a faint disc with a thin edge.
- **Day and night:** `when="day"` while the sun is up. The scheme **By the sun** is light by day
  and dark by night.

## Where it lives

Settings, Wallpaper section (`settings.md`), top to bottom:
1. **Now:** the wallpaper strip, captioned "Now: Ranges", or "Now: your own picture". With our scene,
   the strip draws the whole picture, three screens wide, with home's window over it.
2. **Moves with pages**, as before.
3. **Made for you:** every scene as a tile showing home as it would look now, in his colours, three
   to a row; the current one outlined. A tap opens Customise.
4. **Your photos or the phone's:** opens the system picker. Exits go last.

Home's Wallpaper button opens this page.

## Customise

At the top, his home on the scene, with faint icons; under it, the whole picture with home's window
outlined. Below, a sheet built from what the scene declares. The first view is short:

- **Colours:** the colours the scene uses, by name (Sky, Woods, Sun and moon; Shape 1 to 4), each a
  round chip with its name under it. A scene uses only the colours it names.
  - A chip shows what its colour becomes in the picture now: the tones it is painted in, lightest at
    the top (a small draft of the scene, about a millisecond), not the colour as picked. A sun or
    moon that isn't up doesn't count. The swatches show the same: what each would become there.
  - Every scene starts with its own designed colours.
  - Tapping a chip rings it and opens swatches under the chips: twelve hues round the wheel in two
    strengths, muted and clear (gulal's OKLCH, lightness 0.64, chroma 0.04 and 0.12; stronger rows
    looked the same once shaded). Tapping one sets that colour exactly; his current one is ringed, or the nearest to it.
    Tapping the chip again closes them. **Reset** puts the scene's own colour back in that slot.
  - **Or try a ready-made palette:** **Calm** or **Radiant**, then six palettes to tap, two rows of
    three, each showing the scene's colours from it side by side in their painted tones, as the chips; his is ringed. Tapping one, Calm
    or Radiant, or **Shuffle for more** (six new palettes, the first taken) replaces all the colours;
    he can change any of them after. Each palette is a seed; the shapes stay the same.
    The six never repeat: each one's main colour (the scene's first) sits at least 30° round the
    wheel from the others shown.
  - **Calm** is gulal's soft scene, `scene(5, { soft: true })`: airy (chroma 0.07, light fills), hues
    kept out of the olive and mustard band, and night shades that go slate rather than brown. **Radiant** is gulal's
    `scene(5, { radiant: true })`: hues round the whole wheel, neighbours contrasting, much
    stronger, and its shades keep their strength. In a radiant look his own colours keep their
    strength too; in a calm one they shade softly the same way. Night stays dark either way.
  - **<Scene> colours** (as "Hills colours": no possessive on scene names), shown only when they differ, puts all the scene's own colours back.
- **Light or dark:**
  - **Auto** (the default) follows the phone's dark theme;
  - **Light** and **Dark** stay put;
  - **By the sun** is light while the sun is up.
  - **Brightness in light** and **Brightness in dark**, 60 to 120 %, in steps of 5: each scales the
    picture's lightness (OKLab L, so the colours keep their hue rather than greying as Dim does)
    in its own scheme only, so a scene too bright by day turns down without darkening its night.
    Only the ones the scheme can show appear: Light shows the first, Dark the second.

- **Sun and moon** (every landscape): **Follows the time**, on by default. Off, two sliders hold
  them: **Time of day**, and **Date** through the year, which sets the moon's phase and how high
  the sun climbs. Turning it off starts from 18:00 today.

**More**, closed by default, opens in place the scene's own options; a scene without any has no More.
- **Dim** and **Blur** aren't here: they are the launcher's, one for every wallpaper (Settings,
  Home screen, Wallpaper: `wallpaperDim`, 0 to 0.6, and `wallpaperBlur`, 0 to 1). The scene draws
  both itself, and the preview shows them; a line under the sheet says where they are. Home dims
  any other wallpaper with a scrim of its own.
- **Where home sits** and **zoom:** drag the picture or the strip to move home's window across the
  three screens; pinch to zoom up to 2×.
- **A sun or moon he colours himself** keeps his hue but always shows on the sky behind it.
- **Set wallpaper** saves. Unless a scene is on both screens already, it asks "Home screen" or "Home and lock
  screens" first, and a tap outside goes back to editing. Back leaves the wallpaper as it was.
- **Each scene remembers** its colours, palette, time and choices as he last left them, set or not
  (`wallpaperLooks`, by scene), so coming back to a scene, here or in Made for you, shows his
  version, never a fresh random one.

Not offered:
- **The phone's accent as a colour source:** Android takes its accent from the wallpaper, so
  following it would chase our own tail.

## A still wallpaper, with the scene alive on home

Up to 0.0.3 the scenes were an Android live wallpaper. It showed black until it had drawn, whenever Android
had ended our process, and Android swapped it for its built-in picture after a force stop. So now
(his idea, 2026-12-26):
- **The phone's wallpaper is a still picture** (`StillPicture`), set as any photo is: the part home's own page
  shows, as large as the screen. It is Android's from then on, whatever becomes of our process. Set asks
  "Home screen" or "Home and lock screens"; later changes to a scene on both ask nothing.
- **Home draws the scene itself** (`SceneView`) behind its pages, over that same picture. Until it has
  something to draw, the still one shows.
- **The still picture follows** once home is out of view, so he comes back to what he left: after a change of
  look, dim, blur or scheme, or when the sun or moon has moved at least 2 % of its arc. Outside home the
  scene is as he last saw it, but for the lock screen.
- **The lock screen is kept near the time** (`LockScreen`; decided 2026-12-27), where he set the scene on
  "Home and lock screens" and it has no picture of its own since. The picture is brought up to now as the
  screen goes off, then within every hour and just after sunrise and sunset while it stays off (asked for
  after 35 minutes, since Android may be three quarters of the wait late): never while the
  screen is on, so nothing jumps before his eyes. After unlocking, home opens on the lock screen's picture
  and the sun glides the last bit. A late alarm (Doze, the phone's battery limits) means an older sky until
  the next one; a force stop ends the alarms until home opens. No alarms when the hour and scheme are fixed.
- Another wallpaper is known by its id; home then draws nothing of ours.
- `SceneWallpaper`, the old service, stays only to hand over: a phone that has it set gets the still picture
  by itself when it updates.

`tools/black-flash.py emulator-5652 app-release.apk` guards this, on an emulator, in about a minute: it ends
dlauncher six times while coming home from an app, films it, and fails on black or on a lost wallpaper.
Run it before a release that touches the wallpaper or how home starts. CI has no emulator, so it doesn't.

What home draws:
- The picture once, into a bitmap, in the background, three screens wide at about 3.5 million pixels: about a
  tenth of a second on an emulator. A screen wider than a page of the scene, such as a tablet's, gets a
  picture a little under three screens wide.
- It slides as pages turn: home at **Where home sits**, half a screen per page, or less when many pages share
  the picture's travel: step = min(half a screen, travel ÷ (pages − 1)).
- A change between light and dark (sunset, or the phone's theme) waits until home isn't showing, so it never
  cuts in view.
- It draws again only when something shown changes: his look, the scheme, the screen's size, or the sun or moon
  moving a visible amount (checked every five minutes while home shows; while hidden, never).
- **The one movement, catching up.** While home is hidden, the sun and moon stay where he last saw them (the
  still picture remembers when that was). When home shows again and either has moved at least 2 % of its arc,
  they travel there over 0.9 to 3 seconds, eased:
  - from where he saw it, or rising from the left horizon (fading in) if it wasn't up then;
  - to where it is now, or setting at the right (fading out) if it isn't up now;
  - behind the land, as always: the picture is drawn in parts, behind and in front;
  - its reflection moves with it, where there is water;
  - time stands still while pages slide (until 0.4 s after the last move);
  - not with Blur on, nor with the hour fixed.
  Then the parts are joined into one picture again, and nothing moves until the next time.
- Home's labels are dark on the light scheme (home-quick.md), unless Brightness in light and Dim together take
  a quarter or more off. With our scene, home decides this itself; Android works out the lock screen's.

The look is one pref, `wallpaperLook`: a JSON object with
- the scene;
- seed, Radiant, his colours by slot, scheme, hour and day;
- the option values;
- start and zoom;
- the brightness in light and in dark.

It syncs with his other settings.

## Built from gulal

- `Gulal.kt` ports what dlauncher needs of gulal v0.8.0:
  - the `env`;
  - `fromText`, `fluent(n)`, `scene(n, { picks, shuffle, radiant, soft })` and `hue(h)` (Look uses the soft `scene`, or the radiant one, and a one-pick `scene` to make his hex colours);
  - a colour's `shade(steps, from, up)`;
  - `mix(a, b, t)`;
  - the seeded stream;
  - the OKLCH maths.
- `GulalTest` holds it to gulal's shared vectors (`app/src/test/resources/gulal-vectors.json`,
  trimmed from gulal's), about 4,600 calls, hex for hex.
- `shade`, `mix` and `scene` were added to gulal for these scenes (spec §3.9, §5.12, §5.13).
  Steps ease into a floor and a ceiling, so dark ridges never crush to black.

## Building notes

- `Drawing` reads a scene file, works out its colours and draws it on Android's Canvas; `Painter`
  adds the look's grain, brightness, dim and blur. Water turns each layer (behind, sun, moon, in
  front) over by itself, so the layers put together are the picture.
- `ScenesTest` draws on Android's own Canvas in JVM tests (Robolectric's native graphics):
  - every scene draws in both schemes, by day and by night, the same each time;
  - the layers make the whole picture, and the sun's sprite is the sun in it;
  - every value of every option draws;
  - a sun he coloured shows on every sky;
  - looks saved before the colours were split keep their colours;
  - the light scheme is light and the dark one is dark;
  - the moon's phase on known dates, sunrise and sunset, the window's placement, colour rules.
- Checked on an Android 14 emulator against sature's own pictures: all 17 scenes, light and dark, in their own,
  picked and strong colours, 0.15 to 0.80 of 255 apart on average after a light blur.
- To look at the scenes: `SCENES_PREVIEW=<dir> ./gradlew :app:testDebugUnitTest --tests
  app.dlauncher.ScenesPreview --rerun`. It writes, per scene, home through a day in light and a
  night in dark, with the APCA of white and dark labels, and the whole picture.

## Left out

- **Animation** beyond the catch-up: a battery cost for a launcher; soothing works without motion.
- **Downloaded or daily wallpapers:** no network, as everywhere in dlauncher.
- **A free colour picker:** the swatches cover the wheel in strengths that work in a scene; a
  free picker would let colours too dark or too grey to shade well.
- **His location for the sun:** the time zone is enough for a calm sky.
