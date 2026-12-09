# Size and resource comparison with other launchers

Measured on 2026-12-09 on one emulator, so the numbers compare launchers with each other; they are
not phone numbers. Emulator: Pixel 6 profile, 1080 x 2400, Android 14 (API 34 google_apis,
arm64), 3 GB RAM, software GPU (`-gpu swiftshader_indirect`), on an Apple silicon Mac. The
software GPU makes every frame slow, so frame times and jank are only good for ranking.

Launchers and versions are the ones in `launchers.md`. dlauncher is `0.0.1-dev.202612091225` from
the `channels` release (the `releases/latest/download/dlauncher-dev.apk` link returns 404, because
the only release is a pre-release).

## Results

Medians as described under Method. PSS is total PSS on home at rest. "Return" is the time for the
home activity to come to the front over Settings. Idle is 60 s on home with the screen on.

| Launcher | APK | Installed code | Data after the run | PSS at rest | Cold start (Total / Wait) | Return to home | Drawer open: janky, p50 / p90 / p99 | Idle 60 s: CPU |
|---|---|---|---|---|---|---|---|---|
| **dlauncher** | **0.11 MB** | **0.3 MB** | **0.5 MB** | **31 MB** | 274 / 287 ms | **24 ms** | 24%, 28 / 48 / 61 ms | **0 ms, 0 wakeups** |
| Olauncher | 2.5 MB | 4.2 MB | 0.3 MB | 38 MB | 299 / 311 ms | 32 ms | (not animated) | 10 ms |
| Pixel Launcher | 13.6 MB (system) | system | 6.0 MB | 53 MB | not measurable | 24 ms | 26%, 28 / 46 / 77 ms | 0 ms |
| Lawnchair 15 | 17.3 MB | 34 MB | 3.0 MB | 73 MB | 522 / 537 ms | 36 ms | 30%, 29 / 48 / 97 ms | 10 ms |
| Fossify Home | 5.2 MB | 9.3 MB | 1.1 MB | 89 MB | 275 / 284 ms | 66 ms | 24%, 30 / 42 / 61 ms | 0 ms |
| Kvaesitso | 14.0 MB | 33 MB | 2.6 MB | 89 MB | **222 / 231 ms** | 68 ms | 33%, 38 / 69 / 101 ms | 650 ms |
| Microsoft Launcher | 59.7 MB | 58 MB | 3.2 MB | 101 MB | 281 / 297 ms | 48 ms | not captured | 20 ms |
| Niagara | 14.6 MB | 25 MB | 18 MB | 107 MB | 297 / 323 ms | 55 ms | (no drawer) | 10 to 260 ms |
| Nova 9 | 44.9 MB | 95 MB | 17 MB | 253 MB | 625 / 636 ms | 26 ms | 38%, 36 / 61 / 85 ms | 1,530 to 3,350 ms |

Return to home with the Home key, frames the launcher drew over 5 returns:

| Launcher | Frames | Janky | p50 / p90 / p99 |
|---|---|---|---|
| dlauncher | 5 | 5 (100%) | 46 / 85 / 85 ms |
| Olauncher | 5 | 5 (100%) | 46 / 77 / 77 ms |
| Pixel Launcher | 148 | 23% | 27 / 36 / 53 ms |
| Lawnchair | 72 | 63% | 34 / 53 / 81 ms |
| Fossify Home | 18 | 72% | 19 / 48 / 65 ms |
| Kvaesitso | 777 | 15% | 32 / 48 / 93 ms |
| Microsoft Launcher | 182 | 57% | 36 / 93 / 121 ms |
| Niagara | 193 | 39% | 34 / 53 / 93 ms |
| Nova 9 | 73 | 52% | 31 / 61 / 89 ms |

Notes on the numbers:
- **Return frames are not like for like.** dlauncher and Olauncher draw one frame per return (no
  return animation), so their one frame is counted janky by definition on this GPU; the Launcher3
  family and Microsoft animate the app shrinking into home and draw dozens of frames. What can be
  compared is the frame time: dlauncher's single frame takes 46 ms at the median, which is longer
  than the median frame of the animated launchers.
- **Pixel Launcher** is a persistent system app: force-stop brings it straight back, so every start
  was HOT (110 ms) and its cold start cannot be measured this way. Its code lives on the system
  partition.
- **Idle wakeups** (thread context switches over the 60 s) were exact for dlauncher (0, in three
  separate runs) and small for Olauncher (12), Fossify (1), Lawnchair (65), Microsoft (44) and Pixel
  (46). For Kvaesitso, Niagara and Nova the count went negative in one run or the other, because
  threads ended between the two reads; Nova's was 6,600 to 10,800 and Kvaesitso's about 14,000, so
  those two are busy while idle.
- **Kvaesitso's idle CPU** was 27.6 s of CPU in 60 s on the first run, with the emulator reporting
  "charging": its charging bubble animation runs on home. With the battery reported as discharging
  it was 650 ms. The table shows the discharging figure.
- **Microsoft's drawer** frames came back as 0 in two runs, so they are left out rather than guessed.
- **Data** depends on what each launcher did during the run (icon caches, onboarding); Niagara and
  Nova keep large caches and ad data.

## Headline

**Where dlauncher wins, clearly:**
- **Size:** the APK is 112 KB, 22 times smaller than the next smallest (Olauncher, 2.5 MB) and 530
  times smaller than Microsoft Launcher. Installed, it takes 0.3 MB of code against 4 to 95 MB.
- **Memory:** 31 MB at rest, the lowest of all; Olauncher 38 MB, Pixel 53 MB, Microsoft 101 MB,
  Nova 253 MB.
- **Idle:** the only launcher with exactly zero CPU and zero thread wakeups over a minute on home.
- **Return to home:** 24 ms, tied with Pixel Launcher for the fastest (Nova 26, Olauncher 32,
  Microsoft 48).

**Where it does not win:**
- **Cold start:** 274 ms is in the pack, not ahead of it. Kvaesitso was faster (222 ms); Fossify,
  Microsoft, Niagara and Olauncher were within 25 ms, which is inside this emulator's noise. Only
  Lawnchair (522 ms) and Nova (625 ms) were clearly slower.
- **Drawer smoothness:** 24% janky frames is level with Fossify and Pixel, not better.
- **The frame after returning home** takes 46 ms at the median; animated launchers spend more frames
  but each is cheaper.

So "the lightest launcher" is fully supported, and "the fastest back to home" is a tie with Pixel
Launcher. "The fastest launcher" without qualification is not yet supported: cold start and drawer
frames would need to pull ahead first, and that should be checked on a real phone with a hardware
GPU before it is claimed.

## Method

All of it is scripted, so a rerun is one command. On a google_apis (rootable) emulator image:

```
adb root
export ANDROID_SERIAL=emulator-5622 ADB=$HOME/Library/Android/sdk/platform-tools/adb
amarit job -name launcher-perf -timeout 60m -log perf.log -- env ANDROID_SERIAL=$ANDROID_SERIAL ADB=$ADB \
  bash perf.sh perf.tsv app.dlauncher/.HomeActivity app.olauncher/.MainActivity \
  bitpit.launcher/.ui.HomeActivity,none org.fossify.home/.activities.MainActivity \
  de.mm20.launcher2.release/de.mm20.launcher2.ui.launcher.LauncherActivity,down \
  app.lawnchair/.LawnchairLauncher com.microsoft.launcher/.Launcher com.teslacoilsw.launcher/.NovaLauncher
```

Each argument is a home activity, with an optional drawer gesture (`up`, `down` or `none`). Every
launcher has finished its first run before the script starts. For each one, `perf.sh` (below):

1. Makes it home with `cmd package set-home-activity`, presses Home and waits 10 s.
2. **Installed size:** `du -sk` of `/data/app/*/<pkg>-*` (code, compiled code and libraries) and of
   `/data/data/<pkg>` plus `/data/user_de/0/<pkg>` (data). APK size is the downloaded file.
3. **Memory:** after 10 s idle on home, `TOTAL PSS` from `dumpsys meminfo <pkg>`, read 3 times 2 s
   apart; the median.
4. **Cold start:** 5 times: bring Settings to the front, `am force-stop <pkg>`, then
   `am start -W` with the MAIN/HOME intent on its home activity. Median TotalTime and WaitTime, and
   the LaunchState (all COLD except Pixel).
5. **Return to home:** 5 times: bring Settings to the front, then `am start -W` the home activity.
   Median TotalTime.
6. **Return frames:** `dumpsys gfxinfo <pkg> reset`, then 5 times Settings and the Home key, then
   `dumpsys gfxinfo <pkg>`: total frames, janky frames and the 50th, 90th and 99th percentiles.
7. **Drawer frames:** the same around 5 drawer opens (`input swipe 540 1600 540 600 200`, or a
   downward swipe for Kvaesitso), each closed with Home.
8. **Idle:** on home for 60 s with the battery reported unplugged and discharging
   (`dumpsys battery unplug`, `dumpsys battery set status 3`); CPU is the change in utime plus stime
   of the main process from `/proc/<pid>/stat`, at 100 ticks a second; wakeups are the change in
   voluntary plus involuntary context switches summed over `/proc/<pid>/task/*/status`.

```bash
#!/bin/bash
# perf.sh <out.tsv> <pkg/activity>[,up|down|none] ...   Needs adb root. Env: ADB, ANDROID_SERIAL.
set -u
ADB=${ADB:-adb}; OUT=$1; shift
a() { "$ADB" shell "$@"; }
median() { sort -n | awk '{v[NR]=$1} END {if (NR==0) print "-"; else if (NR%2) print v[(NR+1)/2]; else print (v[NR/2]+v[NR/2+1])/2}'; }
home() { a input keyevent KEYCODE_HOME; }
gfx() { a dumpsys gfxinfo "$1" | awk '/Total frames rendered/ {f=$4} /^Janky frames:/ {gsub(/[()%]/,"",$4); j=$4}
  /^50th percentile/ {p50=$3} /^90th percentile/ {p90=$3} /^99th percentile/ {p99=$3}
  END {gsub(/ms/,"",p50); gsub(/ms/,"",p90); gsub(/ms/,"",p99); printf "%s\t%s\t%s\t%s\t%s", f, j, p50, p90, p99}'; }
printf "pkg\tcode_kb\tdata_kb\tpss_kb\tcold_total\tcold_wait\tstate\treturn_ms\thome_frames\thome_jank\thome_p50\thome_p90\thome_p99\tdrawer_frames\tdrawer_jank\tdrawer_p50\tdrawer_p90\tdrawer_p99\tidle_cpu_ms\tidle_ctxsw\n" > "$OUT"
a dumpsys battery unplug >/dev/null; a dumpsys battery set status 3 >/dev/null
for spec in "$@"; do
  comp=${spec%%,*}; drawer=up; [ "$comp" != "$spec" ] && drawer=${spec#*,}; pkg=${comp%%/*}
  a cmd package set-home-activity "$comp" >/dev/null; home; sleep 8; home; sleep 2
  code=$(a "du -sk /data/app/*/$pkg-* 2>/dev/null" | awk '{s+=$1} END {print s+0}')
  data=$(a "du -sk /data/data/$pkg /data/user_de/0/$pkg 2>/dev/null" | awk '{s+=$1} END {print s+0}')
  sleep 10
  pss=$(for i in 1 2 3; do a dumpsys meminfo "$pkg" | awk '/TOTAL PSS:/ {print $3; exit}'; sleep 2; done | median)
  cold=""
  for i in 1 2 3 4 5; do
    a am start -W -n com.android.settings/.Settings >/dev/null; sleep 2; a am force-stop "$pkg"; sleep 1
    cold="$cold$(a am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$comp" | awk '/TotalTime/ {t=$2} /WaitTime/ {w=$2} /LaunchState/ {s=$2} END {print t, w, s}')
"; sleep 4
  done
  ct=$(echo "$cold" | awk 'NF {print $1}' | median); cw=$(echo "$cold" | awk 'NF {print $2}' | median)
  cs=$(echo "$cold" | awk 'NF {print $3}' | sort | uniq -c | awk '{printf "%s%s×%s", sep, $2, $1; sep="+"}')
  home; sleep 6
  hot=$(for i in 1 2 3 4 5; do a am start -W -n com.android.settings/.Settings >/dev/null; sleep 2
    a am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$comp" | awk '/TotalTime/ {print $2}'; sleep 2; done | median)
  a dumpsys gfxinfo "$pkg" reset >/dev/null
  for i in 1 2 3 4 5; do a am start -W -n com.android.settings/.Settings >/dev/null; sleep 2; home; sleep 2.5; done
  hg=$(gfx "$pkg")
  if [ "$drawer" = none ]; then dg=$(printf -- "-\t-\t-\t-\t-")
  else
    home; sleep 2; a dumpsys gfxinfo "$pkg" reset >/dev/null
    for i in 1 2 3 4 5; do
      if [ "$drawer" = up ]; then a input swipe 540 1600 540 600 200; else a input swipe 540 700 540 1700 200; fi
      sleep 2; home; sleep 2
    done
    dg=$(gfx "$pkg")
  fi
  home; sleep 5
  pid=$(a pidof "$pkg" | awk '{print $1}')
  snap() { a "cat /proc/$pid/stat | cut -d' ' -f14,15; cat /proc/$pid/task/*/status | grep ctxt_switches" | awk 'NR==1 {cpu=$1+$2} /ctxt/ {c+=$2} END {print cpu, c}'; }
  s1=$(snap); sleep 60; s2=$(snap)
  idle=$(echo "$s1 $s2" | awk '{printf "%d\t%d", ($3-$1)*10, $4-$2}')
  printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n" "$pkg" "$code" "$data" "$pss" "$ct" "$cw" "$cs" "$hot" "$hg" "$dg" "$idle" >> "$OUT"
  tail -1 "$OUT"
done
a dumpsys battery reset >/dev/null
```

The first run of this used `dumpsys battery unplug` alone, which left the status as charging; the
idle figures for Kvaesitso, Niagara, dlauncher and Nova were then re-measured with the status set to
discharging, which is what the script above does.

## To make "fastest" true

- Cold start: measure where the 274 ms goes (`am start -W` with a Perfetto trace) and move work off
  the first frame; Kvaesitso's 222 ms shows the floor on this emulator is lower.
- The first frame after returning home: 46 ms for one frame means the whole home is redrawn or
  rebound on resume; drawing only what changed should bring it under one vsync on a phone.
- Repeat the table on his phone with a hardware GPU, the only numbers worth publishing.
