"""Install separately, then exercise only visible controls on a disposable Android AVD."""
import os
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

out = Path("build/ime-smoke")
out.mkdir(parents=True, exist_ok=True)
pkg = "com.jarvis.ime.v26.preview"

def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], timeout=35)

def sh(*args):
    return adb("shell", *args).decode().strip()

assert os.getenv("GITHUB_ACTIONS") == "true" and sh("getprop", "ro.kernel.qemu") == "1"

def shot(name):
    (out / (name + ".png")).write_bytes(adb("exec-out", "screencap", "-p"))

def tree(name):
    remote = "/sdcard/jarvis-ime-smoke.xml"
    sh("uiautomator", "dump", remote)
    xml = adb("exec-out", "cat", remote)
    (out / (name + ".xml")).write_bytes(xml)
    return [node for node in ET.fromstring(xml).iter("node") if node.get("package") == pkg]

def wait_nodes(name, matcher, timeout=18):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        nodes = tree(name)
        if matcher(nodes):
            return nodes
        time.sleep(.3)
    shot(name + "-missing")
    raise AssertionError(f"Expected visible controls missing in {name}; see XML and PNG")

def center(node):
    left, top, right, bottom = map(int, re.findall(r"-?\d+", node.get("bounds")))
    assert right > left and bottom > top, node.attrib
    return ((left + right) // 2, (top + bottom) // 2)

def find(nodes, label):
    return next((n for n in nodes if n.get("text") == label or n.get("content-desc") == label), None)

def field(nodes):
    return next((n for n in nodes if n.get("class") == "android.widget.EditText"), None)

def press(nodes, label):
    node = find(nodes, label)
    assert node is not None, f"Visible control not found: {label}"
    sh("input", "tap", *center(node))

def letters(nodes, value):
    locations = []
    for label in value:
        node = find(nodes, label)
        assert node is not None, f"Letter missing: {label}"
        locations.append(center(node))
    sh("; ".join(f"input tap {x} {y}" for x, y in locations))

start = wait_nodes("setup", field)
sh("input", "tap", *center(field(start)))
cn = wait_nodes("letters", lambda nodes: find(nodes, "Q") is not None)
shot("letters")
assert find(cn, "展开候选") is None, "No candidate grid control while idle"

letters(cn, "WODEGE")
choices = wait_nodes("prefix", lambda nodes: find(nodes, "我的") is not None)
press(choices, "我的")
choices = wait_nodes("suffix", lambda nodes: find(nodes, "哥") is not None)
press(choices, "哥")
letters(cn, "ZHESHISHA")
choices = wait_nodes("phrase", lambda nodes: find(nodes, "这是啥") is not None)
press(choices, "这是啥")

press(cn, "切换到英文")
en = wait_nodes("english", lambda nodes: find(nodes, "q") is not None)
letters(en, "ab")
press(en, "123")
symbols = wait_nodes("symbols", lambda nodes: find(nodes, "1") is not None)
press(symbols, "1")
press(symbols, "2")
press(symbols, "返回")
en = wait_nodes("english-back", lambda nodes: find(nodes, "q") is not None)
press(en, "切换到中文")
cn = wait_nodes("chinese-back", lambda nodes: find(nodes, "Q") is not None)
letters(cn, "NIHAO")
choices = wait_nodes("expand", lambda nodes: find(nodes, "展开候选") is not None)
press(choices, "展开候选")
expanded = wait_nodes("expanded", lambda nodes: find(nodes, "收起候选") is not None)
shot("expanded")
press(expanded, "收起候选")
choices = wait_nodes("collapse", lambda nodes: find(nodes, "你好") is not None)
press(choices, "你好")
shot("result")
sh("input", "keyevent", "BACK")
actual = field(wait_nodes("final", field)).get("text")
assert actual == "我的哥这是啥ab12你好", repr(actual)
assert "Offline dictionary load failed" not in sh("logcat", "-d", "-s", "JarvisIME")
print("Installed APK, selected IME and typed:", actual)
