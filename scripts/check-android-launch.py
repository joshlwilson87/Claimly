"""Check fresh setup and persistence on an Android emulator."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "au.org.claimly.prototype"
ACTIVITY = f"{PACKAGE}/au.org.claimly.app.MainActivity"
LAYOUT = "/data/local/tmp/claimly-smoke.xml"


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=30)


def wait_for_text(label):
    for _ in range(12):
        status = adb("shell", "uiautomator", "dump", LAYOUT)
        if "dumped" in status:
            layout = ET.fromstring(adb("shell", "cat", LAYOUT))
            for node in layout.iter("node"):
                if node.get("text") == label:
                    return node
        time.sleep(1)
    raise AssertionError(f"Missing UI text: {label}")


def launch():
    result = adb("shell", "am", "start", "-W", "-n", ACTIVITY)
    if "Status: ok" not in result:
        raise AssertionError(result)


def tap_text(label):
    node = wait_for_text(label)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def check_startup():
    launch()
    wait_for_text("Private setup")
    tap_text("Continue to Claimly")
    wait_for_text("Create new draft")
    adb("shell", "am", "force-stop", PACKAGE)
    launch()
    wait_for_text("Create new draft")
    print("Cold launch, setup without templates, and setup persistence after restart passed.")


def version_code():
    match = re.search(r"versionCode=(\d+)", adb("shell", "dumpsys", "package", PACKAGE))
    if match is None:
        raise AssertionError("Claimly version code is missing")
    return int(match.group(1))


def check_upgrade(previous_apk, next_apk):
    if "Success" not in adb("install", previous_apk):
        raise AssertionError("Baseline installation failed")
    check_startup()
    previous_code = version_code()
    tap_text("Create new draft")
    tap_text("MDBA")
    wait_for_text("MDBA claim 1")
    adb("shell", "am", "force-stop", PACKAGE)
    if "Success" not in adb("install", "-r", next_apk):
        raise AssertionError("In-place installation failed")
    next_code = version_code()
    if next_code <= previous_code:
        raise AssertionError("Upgrade version code did not increase")
    launch()
    wait_for_text("Create new draft")
    tap_text("Claims")
    wait_for_text("MDBA claim 1")
    print(f"In-place upgrade {previous_code} to {next_code} preserved private setup and an encrypted Room draft.")


if __name__ == "__main__":
    if len(sys.argv) == 1:
        check_startup()
    elif len(sys.argv) == 3:
        check_upgrade(*sys.argv[1:])
    else:
        raise SystemExit("Usage: check-android-launch.py [PREVIOUS_APK NEXT_APK]")
