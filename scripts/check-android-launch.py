"""Check fresh setup and persistence on an Android emulator."""
import re
import subprocess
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


launch()
wait_for_text("Private setup")
button = wait_for_text("Continue to Claimly")
left, top, right, bottom = map(int, re.findall(r"\d+", button.attrib["bounds"]))
adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
wait_for_text("Dashboard")
adb("shell", "am", "force-stop", PACKAGE)
launch()
wait_for_text("Dashboard")
print("Cold launch, setup without templates, and setup persistence after restart passed.")
