"""Exercise installed AgentX release apps on a disposable Android emulator."""
import json
import re
import statistics
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

out = Path("runtime-evidence")
out.mkdir(exist_ok=True)
results = {}
failed = []


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True, timeout=45).strip()


def ui():
    adb("shell", "uiautomator", "dump", "/sdcard/agentx-window.xml")
    return adb("shell", "cat", "/sdcard/agentx-window.xml")


def node(xml, label):
    for n in ET.fromstring(xml).iter("node"):
        if label in (n.get("text"), n.get("content-desc")):
            return n
    return None


def tap(xml, label):
    target = node(xml, label)
    if target is None:
        return False
    left, top, right, bottom = map(int, re.findall(r"\d+", target.get("bounds")))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
    return True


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
            starter = "Think through a decision" if module == "app" else "Quiz me on a topic"
            verify("starter_visible", tap(xml, starter))
            xml = capture(pkg, "draft")
            expected = "Help me compare my options" if module == "app" else "Give me a clinical study question"
            verify("starter_edits_draft", any(expected in n.get("text", "") for n in ET.fromstring(xml).iter("node") if n.get("class") == "android.widget.EditText"))
            for title in ("Agents", "Models", "Settings", "Chat"):
                if tap(ui(), title):
                    current = capture(pkg, title)
                    verify(f"navigate_{title}", any(n.get("selected") == "true" and node(ET.tostring(n, encoding="unicode"), title) is not None for n in ET.fromstring(current).iter("node")))
                else:
                    verify(f"navigate_{title}", False)
        else:
            for title in ("CLI Console", "Tunneling", "Telemetry"):
                xml = ui()
                if not tap(xml, title):
                    visible = node(xml, "Local Models") or node(xml, "Tunneling")
                    if visible is not None:
                        a, y, b, z = map(int, re.findall(r"\d+", visible.get("bounds")))
                        adb("shell", "input", "swipe", "950", str((y+z)//2), "180", str((y+z)//2), "450")
                    tapped = tap(ui(), title)
                else:
                    tapped = True
                current = capture(pkg, title.replace(" ", "-"))
                verify(f"navigate_{title}", tapped and any(n.get("selected") == "true" and node(ET.tostring(n, encoding="unicode"), title) is not None for n in ET.fromstring(current).iter("node")))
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
