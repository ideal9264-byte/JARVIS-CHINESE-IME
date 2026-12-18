"""Tap the visible keyboard on a disposable AVD. No direct text injection."""
import os
from pathlib import Path
import re
import struct
import subprocess
import time
import xml.etree.ElementTree as ET

out = Path("build/ime-smoke")

def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], timeout=30)

def sh(*args):
    return adb("shell", *args).decode().strip()

assert os.getenv("GITHUB_ACTIONS") == "true" and sh("getprop", "ro.kernel.qemu") == "1"

def shot(name):
    (out / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))

def field():
    sh("uiautomator", "dump", "/sdcard/ime-smoke.xml")
    tree = ET.fromstring(adb("exec-out", "cat", "/sdcard/ime-smoke.xml"))
    return next(node for node in tree.iter("node")
                if node.get("package") == "com.jarvis.ime.preview24"
                and node.get("class") == "android.widget.EditText")

def tap(x, y):
    sh("input", "tap", round(x), round(y))

shot("setup")
left, top, right, bottom = map(int, re.findall(r"\d+", field().get("bounds")))
tap((left + right) / 2, (top + bottom) / 2)
time.sleep(2)
shot("letters")
raw = adb("exec-out", "screencap")
w, h, fmt = struct.unpack_from("<III", raw)
assert w == 1080 and fmt in (1, 2), (w, h, fmt)
offset = len(raw) - w * h * 4
assert offset in (12, 16), offset
density = 420 / 160
step = int(55 * density)
inset = int(3 * density)

def x_at(fraction):
    return round(inset + fraction * (w - 2 * inset))

def white(x, y):
    pos = offset + (y * w + x) * 4
    return min(raw[pos:pos + 3]) > 246

# Find the top row by matching the ten white keycaps and nine gaps. This
# works with either gesture or three-button navigation and different insets.
def row_score(y):
    caps = sum(white(x_at((i + .5) / 10), y) for i in range(10))
    gaps = sum(not white(x_at(i / 10), y) for i in range(1, 10))
    return caps + gaps

lines = [y for y in range(h - step * 7, h - 3 * step) if row_score(y) >= 18]
assert lines, "No visible QWERTY keyboard"
first = lines[0] + round(23 * density)
print("IME measured first row", first, "row step", step, flush=True)

def press(pos, row):
    tap(x_at(pos), first + row * step)

def letter(c):
    for row, labels in enumerate(["qwertyuiop", "asdfghjkl", "zxcvbnm"]):
        if c not in labels:
            continue
        i = labels.index(c) + .5
        if row == 1:
            pad = (w - 2 * inset) / 20
            tap(inset + pad + (w - 2 * inset - 2 * pad) * i / 9, first + step)
        else:
            press(i / 10 if row == 0 else (i + 1.5) / 10, row)
        return

# Hold N long enough to capture the magnifier, then complete nihao.
nx, ny = x_at(.7), first + 2 * step
hold = subprocess.Popen(["adb", "shell", "input", "swipe", str(nx), str(ny), str(nx), str(ny), "960"])
time.sleep(.5)
shot("press")
assert hold.wait(timeout=6) == 0
for c in "ihao":
    letter(c)
time.sleep(.4)
shot("candidates")
tap(x_at(.95), first - 42 * density)
time.sleep(.3)
shot("expanded")
press(.09, 0)
time.sleep(.2)
press(.77, 3)
letter("a")
letter("b")
press(.08, 3)
time.sleep(.25)
shot("numbers")
press(.05, 0)
press(.15, 0)
press(.08, 3)
press(.77, 3)
for c in "zhongguo":
    letter(c)
press(.49, 3)
time.sleep(.6)
shot("mixed")
# Insert an explicit syllable boundary using the shift key in Chinese mode.
for c in "ni":
    letter(c)
press(.07, 2)
for c in "hao":
    letter(c)
time.sleep(.35)
shot("segments")
press(.49, 3)
time.sleep(.4)
# Enter handwriting via its toolbar icon. Draw a horizontal, then a vertical.
tap(x_at(4.5 / 8), first - 50 * density)
time.sleep(1)
mid = round(first + step * 1.05)
sh("input", "swipe", 265, mid, 640, mid, 220)
sh("input", "swipe", 454, mid - 145, 454, mid + 145, 220)
# On a cold AVD the stroke asset is opened asynchronously. Wait for the
# first actual white candidate key on the grey strip, with a bounded timeout.
deadline = time.monotonic() + 15
while time.monotonic() < deadline:
    raw = adb("exec-out", "screencap")
    if white(x_at(.032), first - round(42 * density)):
        break
    time.sleep(.25)
else:
    raise AssertionError("Stroke candidates did not become visible")
time.sleep(.15)
shot("handwriting")
tap(x_at(.05), first - 42 * density)
time.sleep(.25)
tap(x_at(.08), first + step * 3)
time.sleep(.35)
shot("mixed-result")
# Actual keystrokes, no clipboard and no ACTION_SET_TEXT.
for seq in ("zheshi", "sha", "srf", "donglema", "ok", "shawanyi"):
    for c in seq:
        letter(c)
    if seq in ("sha", "srf", "shawanyi"):
        time.sleep(.33)
        shot("compose-" + seq)
    if seq == "sha":
        tap(x_at(.05), first - 44 * density)
    else:
        press(.49, 3)
time.sleep(.45)
shot("result")
# Exercise the two menu pages, their back targets and the toolbar carousel.
bar_y = first - round(56 * density)
def menu():
    tap(x_at(.06), bar_y)
    time.sleep(.4)
menu()
shot("menu")
sh("input", "swipe", 855, first+step, 138, first+step, 260)
time.sleep(.45)
shot("second-page")
tap(x_at(.825), first + step * .57)
time.sleep(.5)
shot("resize")
tap(x_at(.75), first + step * .93)
time.sleep(.55)
sh("input", "swipe", 824, bar_y, 171, bar_y, 325)
time.sleep(.65)
shot("rail")
tap(x_at(.805), bar_y)
time.sleep(.5)
shot("layouts")
menu()
time.sleep(.35)
shot("back")
# Verify that the keyboard returned to the editor, not merely to a menu.
for c in "zheshisha":
    letter(c)
press(.49, 3)
time.sleep(.6)
shot("final")
sh("input", "keyevent", "BACK")
time.sleep(.5)
actual = field().get("text")
assert actual == "你好ab12中国你好十这是啥输入法懂了吗OK啥玩意这是啥", repr(actual)
assert "Offline dictionary load failed" not in sh("logcat", "-d", "-s", "JarvisIME")
print("Installed APK, selected IME and typed:", actual)
