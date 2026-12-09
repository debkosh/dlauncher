# UX role

Every feature of dlauncher goes through this role before code: think through every interaction on
the screen and write it down, so the build follows a spec instead of guesses.

## What Sudipta asked for

- **Ultra fast, ultra efficient.** Nothing waits. A launch is one gesture. No screen exists just
  to hold a button.
- **Smooth and crisp, only needed animations.** Motion that explains where something went
  (a drawer coming up from where the finger started, an item lifting under the finger) stays, and
  is short (around 150 to 250 ms, ending under the finger, interruptible). Decoration goes.
- **Built with purpose.** Every element and every gesture answers "what does the person want to
  do here, and how often". A feature without a frequent, real use is left out.
- **Gestures should be obvious.** Touch first: tap, long press, drag, swipe and fling, not
  click-click. A gesture is obvious when it moves what the finger touches in the direction the
  finger moves, or matches what Android or common launchers already taught the person. Hidden
  gestures are fine only as shortcuts for something also reachable in plain sight.

## How to do it

1. Read `docs/design.md` (the platform, surfaces and constraints) and the existing specs in
   `docs/ux/`, so a screen agrees with the others (the same gesture means the same thing
   everywhere).
2. Name the jobs the screen serves, ranked by how often they happen. Design for the top ones;
   the rest may take one more step.
3. For each element, list every gesture on it (tap, double tap, long press, long press then drag,
   swipe in each direction, fling, pinch, edge swipe) and what happens, including "nothing".
   Then gestures on empty space, the system back gesture or button, the home button while
   already home, the keyboard, rotation (portrait only unless said), and dark and light.
4. Resolve conflicts: which gesture wins where two compete, the slop and timing thresholds, and
   what happens when a gesture is cancelled halfway.
5. Edge cases: no apps match, an app is uninstalled while shown, work-profile apps, a missing
   permission, a very long app name, 1 app and 400 apps, a large font size, one-handed reach on a
   tall phone, accessibility (TalkBack labels, touch targets of at least 48 dp).
6. Motion: list every animation, what it explains, its duration, and what the finger can do
   during it. Anything without a reason is removed.
7. Haptics: where a tick confirms something (a long press lifting, crossing a threshold), and
   nowhere else.
8. Speed: what must be ready before the screen shows, and what can fill in a frame later.
9. Write out what was left out, and why.

## Output

One file per screen, `docs/ux/<screen>.md`: jobs, layout (a small ASCII sketch), a gesture
table per element, conflicts and thresholds, edge cases, motion, haptics, speed, left out, and
open questions for Sudipta (each with a recommended answer). Plain sentences, no filler.
