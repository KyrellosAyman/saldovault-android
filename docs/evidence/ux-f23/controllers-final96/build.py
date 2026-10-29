"""Use the existing offline Android/JVM/lint build protocol and retain exact source pins."""
from pathlib import Path
import hashlib
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root = Path(__file__).resolve().parents[4]
assert root == Path.cwd() and os.path.samefile("S:/", root)
label = sys.argv[1]
assert len(sys.argv) == 2 and re.fullmatch(r"[a-z0-9-]{1,32}", label)
folder = root / "docs/evidence/ux-integration" / label
folder.mkdir(exist_ok=False)
files = [p for name in ["app/src", "core/src"] for p in (root / name).rglob("*") if p.is_file()]
files += [root / name for name in ["app/build.gradle.kts", "core/build.gradle.kts", "build.gradle.kts", "settings.gradle.kts", "gradle.properties"]]
pins = {p.relative_to(root).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(files)}
(folder / "source.patch").write_bytes(subprocess.check_output(["git", "diff", "--binary", "HEAD", "--", "app/src", "core/src", "app/build.gradle.kts", "gradle.properties"], cwd=root))
env = os.environ.copy()
env["JAVA_HOME"] = r"D:\_Personal_Apps\SaldoVault\toolchains\jdk-17.0.20.1+1"
env["PATH"] = env["JAVA_HOME"] + r"\bin;" + env["LOCALAPPDATA"] + r"\Android\Sdk\cmake\3.22.1\bin;D:\_Personal_Apps\SaldoVault\toolchains\winlibs14\mingw64\bin;" + env["PATH"]
start = time.monotonic()
with (folder / "gradle.log").open("wb") as log:
    process = subprocess.run(["cmd.exe", "/d", "/c", "gradlew.bat", "--offline", "--no-daemon", "--console=plain", "-Pandroid.injected.build.abi=x86_64", ":app:assembleDebug", ":app:assembleDebugAndroidTest", ":app:testDebugUnitTest", "--rerun", ":core:test", "--rerun", ":app:lintDebug"], cwd="S:/", env=env, stdout=log, stderr=subprocess.STDOUT)
result = {"label": label, "baseCommit": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip(), "exit": process.returncode, "seconds": time.monotonic() - start, "sources": pins, "sourcesUnchanged": all(hashlib.sha256((root / name).read_bytes()).hexdigest() == digest for name, digest in pins.items())}
if process.returncode == 0:
    result["apks"] = {name: hashlib.sha256((root / name).read_bytes()).hexdigest() for name in ["app/build/intermediates/apk/debug/app-x86_64-debug.apk", "app/build/intermediates/apk/androidTest/debug/app-debug-androidTest.apk"]}
    result["jvm"] = {}
    for module, variant in [("app", "testDebugUnitTest"), ("core", "test")]:
        counts = dict.fromkeys(["tests", "failures", "errors", "skipped"], 0)
        for path in (root / module / "build/test-results" / variant).glob("TEST-*.xml"):
            suite = ET.parse(path).getroot()
            for key in counts:
                counts[key] += int(suite.attrib[key])
            (folder / (module + "-" + path.name)).write_bytes(path.read_bytes())
        assert counts["tests"] and not any(counts[key] for key in ["failures", "errors", "skipped"])
        result["jvm"][module] = counts
    path = root / "app/build/reports/lint-results-debug.xml"
    (folder / path.name).write_bytes(path.read_bytes())
    issues = ET.parse(path).getroot().findall("issue")
    result["lint"] = {key: sum(item.attrib["severity"] == key for item in issues) for key in ["Error", "Fatal", "Warning"]}
    assert not result["lint"]["Error"] and not result["lint"]["Fatal"]
(folder / "result.json").write_text(json.dumps(result, indent=2) + "\n")
print({key: value for key, value in result.items() if key not in ["sources", "apks"]}, flush=True)
assert result["exit"] == 0 and result["sourcesUnchanged"]
(root / "app/build/ux-integration-latest-build.json").write_text(json.dumps(result, indent=2) + "\n")
