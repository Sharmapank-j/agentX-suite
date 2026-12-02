"""Exercise installed AgentX release apps on a disposable Android emulator."""
import json
import re
import statistics
import subprocess
import time
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

out = Path("runtime-evidence")
out.mkdir(exist_ok=True)
results = {}
failed = []


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=180 if args[0] == "install" else 45).strip()


def ui():
    adb("shell", "uiautomator", "dump", "/sdcard/agentx-window.xml")
    return adb("shell", "cat", "/sdcard/agentx-window.xml")


def node(xml, label):
    for n in ET.fromstring(xml).iter("node"):
        if label in (n.get("text"), n.get("content-desc")):
            return n
    return None


def tap(xml, label):
    root = ET.fromstring(xml)
    parents = {child: parent for parent in root.iter() for child in parent}
    for target in root.iter("node"):
        if label not in (target.get("text"), target.get("content-desc")):
            continue
        control = target
        while control is not None and control.get("clickable") != "true":
            control = parents.get(control)
        if control is None or control.get("enabled") != "true":
            continue
        left, top, right, bottom = map(int, re.findall(r"\d+", control.get("bounds")))
        if right > left and bottom > top:
            adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
            return True
    return False


def capture(pkg, step):
    xml = ui()
    (out / f"{pkg}-{step}.xml").write_text(xml)
    with (out / f"{pkg}-{step}.png").open("wb") as f:
        subprocess.run(["adb", "exec-out", "screencap", "-p"], stdout=f, check=True)
    return xml


def verify(name, ok):
    results[pkg][name] = bool(ok)
    if not ok:
        failed.append(f"{pkg} {name}")


for pkg, module in (("com.agentx", "app"), ("com.agentx.medical", "medical"), ("com.agentx.admin", "admin")):
    results[pkg] = {}
    try:
        apk, = Path("apks").rglob(f"{module}-release.apk")
        adb("install", "-g", str(apk))
        component = f"{pkg}/{pkg}.MainActivity"
        adb("shell", "am", "start", "-W", "-n", component)
        xml = capture(pkg, "first-launch")
        if not tap(xml, "Grant Permissions & Continue"):
            adb("shell", "input", "swipe", "520", "1550", "520", "450", "450")
            tap(ui(), "Grant Permissions & Continue")
        time.sleep(1)
        samples = []
        for _ in range(5):
            adb("shell", "am", "force-stop", pkg)
            launch = adb("shell", "am", "start", "-W", "-n", component)
            if "Status: ok" not in launch:
                raise RuntimeError(launch)
            samples.append(int(re.search(r"TotalTime:\s*(\d+)", launch)[1]))
        results[pkg]["process_cold_launch_ms"] = samples
        results[pkg]["median_ms"] = statistics.median(samples)
        xml = capture(pkg, "home")
        if module != "admin":
            if module == "medical":
                verify("response_options_open", tap(xml, "Response options"))
                options = capture(pkg, "response-options")
                verify("response_preferences_available", "Style ·" in options and "Depth ·" in options)
                adb("shell", "input", "keyevent", "KEYCODE_BACK")
                xml = ui()
            starter = "Think through a decision" if module == "app" else "Quiz me on a topic"
            verify("starter_visible", tap(xml, starter))
            xml = capture(pkg, "draft")
            expected = "Help me compare my options" if module == "app" else "Give me a clinical study question"
            verify("starter_edits_draft", any(expected in n.get("text", "") for n in ET.fromstring(xml).iter("node") if n.get("class") == "android.widget.EditText"))
            for title in ("Models", "Settings", "Chat" if module == "app" else "Consult"):
                if tap(ui(), title):
                    current = capture(pkg, title)
                    verify(f"navigate_{title}", any(n.get("selected") == "true" and node(ET.tostring(n, encoding="unicode"), title) is not None for n in ET.fromstring(current).iter("node")))
                else:
                    verify(f"navigate_{title}", False)
        else:
            tabs = ("Local Models", "CLI Console", "Tunneling", "Telemetry", "Cloud Gateway", "Clients", "API Keys", "Logs", "Quickstart")
            for title in tabs:
                for attempt in range(5):
                    xml = ui()
                    selected = any(n.get("selected") == "true" and node(ET.tostring(n, encoding="unicode"), title) is not None for n in ET.fromstring(xml).iter("node"))
                    if selected or tap(xml, title):
                        break
                    anchors = [node(xml, label) for label in tabs]
                    anchor = next((item for item in anchors if item is not None), None)
                    if anchor is None:
                        break
                    x1, y1, x2, y2 = map(int, re.findall(r"\d+", anchor.get("bounds")))
                    y = str((y1 + y2) // 2)
                    adb("shell", "input", "swipe", "960", y, "160", y, "400")
                current = capture(pkg, title.replace(" ", "-"))
                verify(f"navigate_{title}", any(n.get("selected") == "true" and node(ET.tostring(n, encoding="unicode"), title) is not None for n in ET.fromstring(current).iter("node")))
            verify("start_control", tap(ui(), "Start"))
            port = adb("forward", "tcp:0", "tcp:8080")
            url = f"http://127.0.0.1:{port}/health"
            try:
                deadline = time.monotonic() + 15
                healthy = False
                while time.monotonic() < deadline:
                    try:
                        with urllib.request.urlopen(url, timeout=2) as response:
                            healthy = response.status == 200
                            break
                    except OSError:
                        time.sleep(0.4)
                verify("local_health_endpoint", healthy)
                screen = capture(pkg, "running")
                verify("details_control", tap(screen, "Connection details"))
                details = capture(pkg, "details")
                verify("details_sheet", node(details, "PUBLIC WAN ROUTE") is not None and node(details, "Connection details") is not None)
                adb("shell", "input", "keyevent", "KEYCODE_BACK")
                stop_screen = ui()
                started = time.monotonic()
                verify("stop_control", tap(stop_screen, "Stop"))
                while time.monotonic() - started < 20:
                    try:
                        urllib.request.urlopen(url, timeout=1).close()
                        time.sleep(0.3)
                    except OSError:
                        break
                else:
                    verify("stopped_endpoint_closed", False)
                results[pkg]["stop_observation_ms"] = round((time.monotonic() - started) * 1000)
                after_stop = capture(pkg, "after-stop")
                verify("stop_restores_start_control", node(after_stop, "Start") is not None)
                if "stopped_endpoint_closed" not in results[pkg]:
                    verify("stopped_endpoint_closed", healthy)
            finally:
                adb("forward", "--remove", f"tcp:{port}")
        adb("shell", "input", "keyevent", "KEYCODE_HOME")
        adb("shell", "am", "start", "-W", "-n", component)
        xml = capture(pkg, "resume")
        verify("resumes_in_foreground", any(n.get("package") == pkg for n in ET.fromstring(xml).iter("node")))
    except Exception as exc:
        results[pkg]["error"] = str(exc)
        failed.append(pkg)
    finally:
        try:
            (out / f"{pkg}-crash.log").write_text(adb("logcat", "-d", "-b", "crash"))
        except Exception:
            pass

print(json.dumps(results, indent=2), flush=True)
(out / "results.json").write_text(json.dumps(results, indent=2))
if failed:
    raise SystemExit("Failed checks: " + ", ".join(failed))
