import json,hashlib,re,sys
from pathlib import Path
if sys.flags.optimize:raise SystemExit("Assertions required")
HERE=Path(__file__).resolve().parent;EV=HERE.parent
sha=lambda f:hashlib.sha256(f.read_bytes()).hexdigest()
load=lambda f:json.loads(f.read_bytes())
packet=EV/"maestro-f16-m10q04";outer=EV/"maestro-f16-m10q04-outer"
control=load(packet/"controller.json")
assert control["passed"] is False and control["primaryFailure"] is None and not control["cleanupFailures"] and control["fixtureClosed"] and control["hostSettingsRestored"] and control["pendingProcess"] is None
assert len(control["results"])==len(control["requestedModes"])==3
assert sha(HERE/"recurring_maestro_qa.py.before")=="d0e4f0b8f58c5e43fd3f35fa6dce5faf13af6d9efd14b0fb1f4dfcea90830cd6"
assert b"primary is None and len(self.results) == 4" in (HERE/"recurring_maestro_qa.py.before").read_bytes()
pre=load(packet/"preflight.json");assert pre["modes"]==control["requestedModes"]
assert pre["installedApkSha256"]=={"com.saldovault.app":"2c3048e5014ee6870d9301d8a10c33708ede69f776abf10b9ab88a8616facfaf","com.saldovault.app.test":"d6f84efc5b880fd6d02d17de93ac0da3b523085aa30d8969e1ee99826d519bff"}
folders=[packet,outer];pins={};modes=[]
for row in control["results"]:
 assert row["passed"]
 label=row["fixture"];native=EV/label;folders.append(native);stem=row["language"]+"-"+row["font"][0]+"-"+row["theme"]
 result=load(packet/(label+"-result.json"));assert result["passed"] and result["fixtureClosed"] and result["pendingProcess"] is None and result["primaryFailure"] is None
 driver=load(packet/(stem+"-driver.json"));assert driver["owned7001BoundEndpointObserved"] and driver["returncode"]==0 and driver["pending"] is None and driver["primaryFailure"] is None
 import xml.etree.ElementTree as ET
 report=packet/stem/"report.xml";tree=ET.fromstring(report.read_bytes());cases=list(tree.iter("testcase"));assert len(cases)==1 and cases[0].get("status")=="SUCCESS" and not any(list(tree.iter(t)) for t in ["failure","error","skipped"])
 cold=load(native/"cold-restored.json");assert cold=={"exactOriginalWallet":True,"fingerprint":"6ec307854a40d4320d594e6fb772d2dd2690054ea7f0ac548f4492400cd027d2","rawSha256":"15c97c5324d2439172de792e8536de9344846c366da9f6a63d57c9b0962c6d75"}
 proof=load(packet/(label+"-restoration-proof.json"));assert proof["cold"]==cold and proof["restoration"]["exactRawRoomRestored"] and proof["restoration"]["before"]==proof["restoration"]["after"]==cold["fingerprint"] and proof["restoration"]["rawBefore"]==proof["restoration"]["rawAfter"]==cold["rawSha256"]
 paths=[packet/(label+"-result.json"),packet/(stem+"-driver.json"),report,native/"cold-restored.json",packet/(label+"-restoration-proof.json")]
 for stage in ["prepare","readOnlyReadback","restore","verifyRestored"]:
  summary=load(native/(stage+"-00.json"));assert summary["runner_completed"] and summary["all_passed"] and summary["completed_cases"]==summary["passed"]==1 and summary["failed"]==summary["skipped"]==0
  log=native/(stage+"-00.log");assert not re.search(r"(?im)^\s*(?:Suppressed:|Caused by:)|TimeoutException|TimeoutCancellationException|timed out|teardown timeout",log.read_text(encoding="utf8"))
  paths.extend([native/(stage+"-00.json"),log])
 pins.update({str(f.relative_to(EV)).replace("\\","/"):sha(f) for f in paths})
 modes.append({**row,"nativeCases":4,"zeroSkipLateFailure":True,"junitSeconds":float(cases[0].get("time"))})
for folder in folders:
 manifest=folder/"evidence-sha256.json";expected=load(manifest);actual={str(f.relative_to(folder)).replace("\\","/") for f in folder.rglob("*") if f.is_file() and f!=manifest}
 assert actual==expected.keys() and all(sha(folder/name)==digest for name,digest in expected.items())
 pins[str(manifest.relative_to(EV)).replace("\\","/")]=sha(manifest)
closure=load(outer/"closure.json");assert closure["exactRestorationQualified"] and closure["entireSecureMapExactAtNonrootUid2000"] and closure["ownedMaestroJavaAbsent"] and closure["appStopped"]
pins["maestro-f16-m10q04/controller.json"]=sha(packet/"controller.json")
pins["maestro-f16-m10q04/preflight.json"]=sha(packet/"preflight.json")
result={"scope":"Independent host recomputation of three completed requested read-only modes, no replay","selectedThreeQualified":True,"originalControllerPassedFlag":False,"originalControllerSha256":sha(packet/"controller.json"),"reportingCause":"Original d0 producer requires4 completedresults, but requested exactly3; primary/cleanup empty and3 scopedresults/JUnit/nativeguards complete","originalProducerSha256":sha(HERE/"recurring_maestro_qa.py.before"),"correctedReportingProducerSha256":sha(HERE/"recurring_maestro_qa_candidate.py"),"modes":modes,"nativeCases":12,"completedModeReplayed":False,"originalsMutated":False,"evidenceSha256":pins}
with (HERE/"q04-qualified-sidecar.json").open("x",encoding="utf8") as f:json.dump(result,f,indent=2)
print(json.dumps({"selectedThreeQualified":True,"nativeCases":12,"originalFlagRemainsFalse":True,"sourceAndEvidenceBound":len(pins)}))
