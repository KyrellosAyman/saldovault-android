"""Seal completed F25 packets and immutable producer/log snapshots; no device calls."""
import datetime
import hashlib
import json
from pathlib import Path
import sys
from PIL import Image

if sys.flags.optimize:
    raise SystemExit("Assertions required")
root=Path(__file__).resolve().parents[4]
assert root==Path.cwd() and len(sys.argv)==1
base=root/"docs/evidence/ux-f25"
integration=root/"docs/evidence/ux-integration"
def read(path):return json.loads(path.read_bytes())
def sha(path):return hashlib.sha256(path.read_bytes()).hexdigest()
build=read(integration/"candidate13/result.json")
six=read(integration/"candidate06/result.json")
twelve=read(integration/"candidate12/result.json")
post=read(integration/"postflight01/result.json")
assert build["exit"]==0 and build["sourcesUnchanged"] and post["status"]=="verified"
assert all(sha(root/name)==digest for name,digest in build["sources"].items())
assert all(sha(root/name)==digest for name,digest in build["apks"].items())
production="app/build/intermediates/apk/debug/app-x86_64-debug.apk"
assert build["apks"][production]==six["apks"][production]
design="app/src/androidTest/java/com/saldovault/app/BackupScheduleDesignTest.kt"
assert build["sources"][design]==twelve["sources"][design]
readers=[read(base/label/"acceptance.json") for label in ("reader-schedule04","reader-schedule05")]
assert [r["fontScale"] for r in readers]==[1.0,2.0]
assert all(r["status"]=="verified" and r["modes"]==4 and r["fullWalletRestored"] and r["nativeReleased"] and r["exactKernelEventOrder"] and r["frozenInputsUnchanged"] for r in readers)
assert read(base/"maestro04/acceptance.json")["status"]=="verified"
assert read(base/"matrix-audit18.json")["status"]=="verified"
controllers=["build.py","install-candidate.py","backup-baseline.py","f25-cases.py","audit-f25-cases.py","reader-f25.py","reader-service-f25.py","postflight-f25.py","f25-maestro.py","f25-maestro-smoke.py","finalize-f25.py"]
inputs=[integration/"controllers"/name for name in controllers]
inputs += [root/"docs/evidence/ux-f21/controllers"/name for name in ("f21_device.py","native_log.py","hardware-keys.py")]
inputs += [root/"app/src/main/java/com/saldovault/app"/name for name in ("IntegrationPages.kt","VaultModel.kt")]
inputs += [root/"app/src/androidTest/java/com/saldovault/app"/name for name in ("BackupScheduleDesignTest.kt","BackupScheduleReaderPhase.kt","BackupFixturePreimage.kt")]
inputs += [root/".maestro/ux-f25-schedule-ar.yaml"]
assert all(p.is_file() for p in inputs) and len({p.name for p in inputs})==len(inputs)
folders=["candidate01","candidate02","candidate03","candidate04","candidate05","candidate06","candidate08","candidate10","candidate11","candidate12","candidate13","installed-candidate02-install03","installed-candidate04-install05","installed-candidate05-install06","installed-candidate06-install07","installed-candidate08-install08","installed-candidate10-install09","installed-candidate11-install10","installed-candidate12-install11","installed-candidate13-install12","postflight01"]
assert all((integration/name).is_dir() for name in folders)
target=base/"acceptance22.json"
frozen=base/"final-producers22"
cutoff=base/"cold-restart01/emulator-start-cutoff22.log"
assert not any(p.exists() for p in (target,frozen,cutoff,base/"visual-review22.json",base/"final-source22.json"))
frozen.mkdir()
for p in inputs:(frozen/p.name).write_bytes(p.read_bytes())
live=base/"cold-restart01/emulator-start.log"
raw=live.read_bytes()
with cutoff.open("xb") as output:output.write(raw)
assert live.read_bytes().startswith(raw)
def save(path,value):
    with path.open("x",encoding="utf8") as output:json.dump(value,output,indent=2)
save(base/"cold-restart01/cutoff22.json",{"activeStreamExcluded":live.relative_to(root).as_posix(),"immutableCutoff":cutoff.relative_to(root).as_posix(),"bytes":len(raw),"sha256":sha(cutoff),"scope":"Immutable prefix while owned emulator remains active. Preserve final stream separately after closure."})
review=[base/"reader-schedule04/en-light-popup.png",base/"reader-schedule04/ar-light-validation.png",base/"reader-schedule05/en-dark-interval.png",base/"reader-schedule05/ar-light-validation.png",base/"reader-schedule05/ar-dark-enable.png"]
save(base/"visual-review22.json",{"directlyInspected":[{"path":p.relative_to(root).as_posix(),"sha256":sha(p)} for p in review],"findings":["Normal frequency dialog shows actual reader focus on Monthly.","Normal Arabic and200% Arabic validation originals show complete focused error and Enable above navigation.","200% English interval and Arabic Enable originals show full focused targets above navigation. Adjacent offscreen fields are outside these focused-target checks."],"scope":"Selected original pixels paired with actual focus events and stable full layout before/after capture. Programmatic route/text/scroll preparation remains setup; no acoustic or automatic-scroll claim."})
save(base/"final-source22.json",{"build":"../ux-integration/candidate13/result.json","productionApkByteIdenticalToCandidate06":True,"designProducerByteIdenticalToCurrent12":True,"productionScopeProof":"source-scope10.json","productionScope":"Only schedule section and six imports changed relative to95; whole normalized UI reversal is qualified by source-scope10 with raw snapshots. Generation04 and validation06 packets retain exact recorded APK/test scopes.","currentSources":build["sources"],"installedApks":build["apks"]})
selected=[p for p in base.rglob("*") if p.is_file() and p!=live and "__pycache__" not in p.parts and p.suffix!=".pyc"]
for name in folders:selected += [p for p in (integration/name).rglob("*") if p.is_file() and "__pycache__" not in p.parts and p.suffix!=".pyc"]
assert len(selected)==len(set(selected))
hashes={p.relative_to(root).as_posix():sha(p) for p in sorted(selected)}
assert not any(name.endswith("qa-backup-controls-preimage.json") for name in hashes)
pngs=0
for p in selected:
    if p.suffix==".png":
        with Image.open(p) as image:image.load()
        pngs+=1
save(target,{"ticket":"UX-F25","status":"verified","acceptedAt":datetime.datetime.now().astimezone().isoformat(timespec="seconds"),"scope":"Bounded schedule design on owned synthetic API36 x86 debug emulator. Production06 bytes retained by current13; no live Google, physical/acoustic or release acceptance.","productionAndTestBuild":"../ux-integration/candidate13/result.json","jvmTests":sum(v["tests"] for v in build["jvm"].values()),"lint":build["lint"],"profileCases":["f25c16","f25g17","f25l18"],"profileModes":12,"profilePngs":60,"validationCases":["f25v12","f25v13"],"generationCases":["f25q09","f25q10"],"independentMatrixAudit":"matrix-audit18.json","actualReaderCases":["reader-schedule04","reader-schedule05"],"actualTalkBackModes":8,"actualHardwareShortcuts":sum(r["hardwareShortcuts"] for r in readers),"readerOriginalPngs":64,"realTypingAndTouch":"maestro04/acceptance.json","exactRuntime":"../ux-integration/postflight01/result.json","sourceScope":"final-source22.json","visualReview":["visual-review18.json","visual-review22.json"],"review":"review19.json","historicalFailures":["f25r03","f25r11","f25c14","f25c15","reader-schedule01","reader-schedule02","reader-schedule03","maestro01","maestro02","maestro03"],"runtimeQualification":"Recovered boot has no target ANR/crash event before/after final readbacks, empty crash buffer and exact unchanged five old-boot ANR files. Original renderer wait and pre-watchdog remain retained; no production ANR fix claimed.","activeStreamExcluded":live.relative_to(root).as_posix(),"decodedRetainedPngs":pngs,"originalAndProducerFileCount":len(hashes),"evidenceSha256":hashes})
print("F25 sealed",len(hashes),"originals/producers;",pngs,"decoded PNGs;",sum(r["hardwareShortcuts"] for r in readers),"actual shortcuts")
