"""Record exact task inputs, unsigned consumer packaging and current JVM/lint reports."""
import hashlib
import json
import pathlib
import struct
import subprocess
import sys
import xml.etree.ElementTree as ET

if sys.flags.optimize:
    raise SystemExit("Assertions required; run without -O")
root = pathlib.Path(__file__).resolve().parents[3]
out = pathlib.Path(__file__).parent / "build-pins-25.json"
assert not out.exists()
digest = lambda data: hashlib.sha256(data).hexdigest()
paths = subprocess.check_output(["git", "diff", "--name-only", "--", "app", "core", "scripts/run_talkback_qa.py"], cwd=root, text=True).splitlines()
paths += ["app/src/androidTest/java/com/saldovault/app/CreditAllocationJourneyTest.kt", "app/src/androidTest/java/com/saldovault/app/CreditMaestroPhase.kt"]
result = {"baseCommit":subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip(), "sourceHashes":{p:digest((root/p).read_bytes()) for p in paths}, "artifacts":{}, "jvm":{}}
manifest = json.loads((root/"app/src/main/assets/speech-ar/manifest.json").read_text())
import zipfile
for abi in ["arm64-v8a", "x86_64"]:
    p = root/f"app/build/outputs/apk/release/app-{abi}-release-unsigned.apk"
    with zipfile.ZipFile(p) as archive:
        libraries = []
        for name in archive.namelist():
            if name.startswith("lib/") and name.endswith(".so"):
                data = archive.read(name)
                assert data[:6] == b"\x7fELF\x02\x01"
                offset = struct.unpack_from("<Q",data,32)[0]
                size,count = struct.unpack_from("<HH",data,54)
                alignments = [struct.unpack_from("<Q",data,offset+i*size+48)[0] for i in range(count) if struct.unpack_from("<I",data,offset+i*size)[0] == 1]
                assert alignments and min(alignments) >= 16384
                libraries.append({"name":name,"alignments":alignments})
        for row in manifest["files"]:
            data=archive.read("assets/speech-ar/"+row["file"])
            assert len(data)==row["bytes"] and digest(data)==row["sha256"]
        data=archive.read("assets/ggml-base-q5_1.bin")
        assert len(data)==59707625 and digest(data)=="422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898"
    assert p.stat().st_size < 150000000 and len(libraries)==11
    subprocess.run(["C:/Users/User/AppData/Local/Android/Sdk/build-tools/36.0.0/zipalign.exe","-c","-P","16","4",str(p)], check=True, capture_output=True)
    result[abi]={"bytes":p.stat().st_size,"sha256":digest(p.read_bytes()),"libraries":libraries,"zip16KB":True,"bundledSpeechHashesVerified":True,"signed":False}
for path in ["app/build/outputs/apk/debug/app-x86_64-debug.apk", "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"]:
    p=root/path;result["artifacts"][p.name]={"bytes":p.stat().st_size,"sha256":digest(p.read_bytes())}
for module in ["app","core"]:
    rows=[ET.parse(p).getroot() for p in (root/module/"build/test-results").rglob("TEST-*.xml")]
    result["jvm"][module]={key:sum(int(row.get(key,0)) for row in rows) for key in ["tests","failures","errors","skipped"]}
assert all(row["tests"] and not any(row[k] for k in ["failures","errors","skipped"]) for row in result["jvm"].values())
result["lint"]={value:sum(row.get("severity")==value for row in ET.parse(root/"app/build/reports/lint-results-debug.xml").getroot()) for value in ["Error","Warning"]}
assert result["lint"]["Error"]==0
out.write_text(json.dumps(result,indent=2))
print(json.dumps({"jvm":result["jvm"],"lint":result["lint"],"artifacts":result["artifacts"]}))
