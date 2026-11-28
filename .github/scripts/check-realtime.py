"""Check the signed release on a disposable emulator with a real Android call provider."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = "app.dayline.calendar"
WATCH_IDS = (72351, 72352)


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], text=True,
                                   stderr=subprocess.STDOUT, timeout=30)


def nodes():
    adb("shell", "uiautomator", "dump", "/sdcard/dayline-ui.xml")
    return list(ET.fromstring(adb("exec-out", "cat", "/sdcard/dayline-ui.xml")).iter("node"))


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node.get("bounds"))))


def find(label, for_tap=False):
    for _ in range(12):
        screen = nodes()
        matches = [n for n in screen if any(label in n.get(k, "") for k in ("content-desc", "text"))]
        if not for_tap and matches:
            return matches[0]
        for n in matches:
            if n.get("clickable") != "true" or n.get("enabled") != "true":
                continue
            if label not in (n.get("text"), n.get("content-desc")):
                continue
            x1, y1, x2, y2 = bounds(n)
            # WebView exposes offscreen switch nodes as a zero- or one-pixel rectangle.
            if x2 - x1 >= 8 and y2 - y1 >= 12:
                return n
        if label == "Real-time backup":
            w, h = map(int, re.findall(r"\d+", adb("shell", "wm", "size").splitlines()[-1]))
            adb("shell", "input", "swipe", w // 2, h * 2 // 3, w // 2, h // 3, 700)
        time.sleep(.5)
    raise AssertionError("Control unavailable: " + label)


def tap(label):
    x1, y1, x2, y2 = bounds(find(label, for_tap=True))
    adb("shell", "input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
    time.sleep(.6)


def watching():
    return any(subprocess.run(["adb", "shell", "cmd", "jobscheduler", "get-job-state", PACKAGE, str(j)],
                              stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL).returncode == 0
               for j in WATCH_IDS)


def wait_for_watch(enabled):
    for _ in range(10):
        if watching() == enabled:
            return
        time.sleep(.5)
    raise AssertionError(f"Expected backup monitoring enabled={enabled}")


def provider(operation, *args):
    result = adb("shell", "content", operation, "--uri", "content://call_log/calls", *args)
    if "Error" in result or "Exception" in result:
        raise AssertionError(result)


def add_corrected_call():
    stamp = str(int(time.time() * 1000) - 3600000)
    provider("insert", "--bind", "number:s:5550101", "--bind", "date:l:" + stamp,
             "--bind", "duration:l:0", "--bind", "type:i:2", "--bind", "presentation:i:1")
    time.sleep(5)
    provider("update", "--where", "date=" + stamp, "--bind", "duration:l:487")


def main():
    assert adb("shell", "getprop", "ro.kernel.qemu").strip() == "1", "Emulator only"
    api = int(adb("shell", "getprop", "ro.build.version.sdk"))
    adb("shell", "pm", "grant", PACKAGE, "android.permission.READ_PHONE_STATE")
    tap("Settings")
    find("Under each date")
    tap("Real-time backup")
    wait_for_watch(True)
    adb("shell", "input", "keyevent", "KEYCODE_HOME")

    # The virtual modem generates a missed call and ring/disconnect broadcasts on both phones.
    assert "OK" in adb("emu", "gsm", "call", "5550107")
    time.sleep(3)
    assert "OK" in adb("emu", "gsm", "cancel", "5550107")
    time.sleep(4)
    if api >= 35:
        # This test image also lets the shell simulate a dialer correcting an existing row.
        add_corrected_call()
    time.sleep(20)

    # Revocation kills Dayline. Anything visible after relaunch came from its local archive.
    adb("shell", "pm", "revoke", PACKAGE, "android.permission.READ_CALL_LOG")
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.MainActivity")
    tap("Call log")
    tap("Missed")
    find("1 call · Latest first")
    if api >= 35:
        tap("Outgoing")
        find("8m 7s")
        find("1 call · Latest first")
    tap("Calendar")
    tap("Settings")
    find("Last ring detected")
    tap("Real-time backup")
    wait_for_watch(False)
    print("Verified background call capture, offline archive and backup switch on Android API", api)


if __name__ == "__main__":
    main()
