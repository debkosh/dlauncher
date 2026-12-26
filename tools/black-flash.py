#!/usr/bin/env python3
"""Comes home from an app while Android has just ended dlauncher, films it, and fails on black
where the scene should be, or if Android has taken the wallpaper away (docs/ux/wallpapers.md, "A still wallpaper").

  tools/black-flash.py emulator-5652 [app-release.apk] [--keep DIR]

Only on an emulator with root (a google_apis image), about a minute. It installs the APK if given,
makes dlauncher the home app and Lake its wallpaper, and leaves them so. Needs adb and ffmpeg.
Exit 0: no black. 1: black seen. 2: couldn't measure, which is never a pass.
"""
import os, re, subprocess, sys, tempfile, time

W, H = 54, 122          # frames are looked at this small, in grey
BLACK = 10              # a grey level under this is black
SHARE = 0.02            # this much more of the screen black than home itself has is a flash
GAPS = (0, 0.3, 0.5, 0.6, 0.8, 1.0)  # seconds between dlauncher's end and the home button

args = sys.argv[1:]
keep = args.pop(args.index('--keep') + 1) if '--keep' in args else None
args = [a for a in args if a != '--keep']
if not args or not re.fullmatch(r'emulator-\d+', args[0]): sys.exit(__doc__)
ADB = ['adb' if not os.environ.get('ANDROID_HOME') else os.environ['ANDROID_HOME'] + '/platform-tools/adb', '-s', args[0]]
out = keep or tempfile.mkdtemp()
os.makedirs(out, exist_ok=True)

def adb(*a): return subprocess.run(ADB + list(a), capture_output=True)
def sh(s): return adb('shell', s).stdout.decode(errors='replace')
def cannot(why): print('COULD NOT MEASURE:', why); sys.exit(2)

def tap(*texts):
    """Taps the first of these labels on screen, in any case."""
    x = sh('uiautomator dump /sdcard/u.xml >/dev/null; cat /sdcard/u.xml')
    for t in texts:
        m = re.search(r'<node[^>]*text="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' % re.escape(t), x, re.I)
        if m:
            a, b, c, d = map(int, m.groups()); sh(f'input tap {(a + c) // 2} {(b + d) // 2}'); return True
    return False

def ours():
    """The scene is the wallpaper: as the live one it was up to 0.0.3, or as the still picture."""
    w = sh('dumpsys wallpaper').split('Fallback wallpaper')[0]
    id_ = re.search(r'User 0: id=(\d+)', w)
    p = re.search(r'name="id" value="(\d+)"', sh('cat /data/data/app.dlauncher/shared_prefs/scene-wallpaper.xml'))
    if 'app.dlauncher.SceneWallpaper' in w: return 'live'
    return 'still' if id_ and p and id_[1] == p[1] else None

def frames(film):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', film, '-fps_mode', 'passthrough', '-vf', f'scale={W}:{H}',
                          '-f', 'rawvideo', '-pix_fmt', 'gray', '-'], capture_output=True).stdout
    return [raw[i:i + W * H] for i in range(0, len(raw) - W * H + 1, W * H)]

def black(f): return sum(v < BLACK for v in f) / len(f)
def apart(a, b): return sum(abs(x - y) for x, y in zip(a, b)) / len(a)

adb('root'); time.sleep(1.5); adb('wait-for-device')
if sh('id -u').strip() != '0': cannot('no root on ' + args[0])
if len(args) > 1 and b'Success' not in (r := adb('install', '-r', '-d', args[1])).stdout: cannot(f'install: {r.stdout + r.stderr}')
sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0; cmd uimode night no;'
   'input keyevent WAKEUP; wm dismiss-keyguard; cmd package set-home-activity app.dlauncher/.HomeActivity; input keyevent HOME')
time.sleep(2)
# a still picture another build set is not this build's: forget it, so this one sets its own
sh('am force-stop app.dlauncher; rm -f /data/data/app.dlauncher/shared_prefs/scene-wallpaper.xml')
sh('am start -n app.dlauncher/.CustomiseActivity --es scene lake'); time.sleep(2)
tap('Set wallpaper'); time.sleep(1.5)
for _ in range(3):  # what is asked differs by version: Android's preview, then the screen; or only the screen
    if ours(): break
    tap('Home screen') or tap('Set wallpaper'); time.sleep(1.5)
if not ours(): cannot('the scene did not become the wallpaper')
sh('input keyevent HOME'); time.sleep(1.5)
open(out + '/home.png', 'wb').write(adb('exec-out', 'screencap', '-p').stdout)
home = frames(out + '/home.png')
if not home or black(home[0]) > 0.2: cannot('home has no light scene on it')
home = home[0]
kind = ours()
print(f'the wallpaper is a {kind} one')

failed = False
for gap in GAPS:
    sh('input keyevent HOME; sleep 0.5; am start -a android.settings.SETTINGS >/dev/null 2>&1; sleep 1.2; rm -f /data/local/tmp/f.mp4')
    pid = sh('pidof app.dlauncher').strip()
    sh(f'screenrecord --size 540x1224 --bit-rate 6M --time-limit 3 /data/local/tmp/f.mp4 & sleep 0.8; kill -9 {pid}; sleep {gap}; input keyevent HOME; wait')
    film = f'{out}/gap-{gap}.mp4'
    adb('pull', '/data/local/tmp/f.mp4', film)
    fs = frames(film)
    if not pid or sh('pidof app.dlauncher').strip() == pid: cannot('dlauncher was not ended')
    if len(fs) < 10: cannot(f'{len(fs)} frames filmed')
    if apart(fs[0], home) < 20: cannot('the film does not start in the app')
    if not ours(): print(f'gap {gap}: LOST, Android has taken the wallpaper away'); failed = True; break
    if apart(fs[-1], home) > 8: cannot('the film does not end on home')
    worst = max(range(len(fs)), key=lambda i: black(fs[i]))
    share = black(fs[worst]) - black(home)
    bad = share > SHARE
    failed |= bad
    print(f'gap {gap}: {"BLACK" if bad else "ok"}, at most {max(0, share) * 100:.0f}% of the screen, frame {worst + 1} of {len(fs)}')
print('FAILED, films in ' + out if failed else 'PASSED')
sys.exit(1 if failed else 0)
