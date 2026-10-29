import sys,json,hashlib,importlib.util,subprocess
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import Mock,patch
from types import SimpleNamespace
from contextlib import ExitStack
if sys.flags.optimize:raise SystemExit("Run without -O: control assertions required")
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE.parent))
spec=importlib.util.spec_from_file_location("report_candidate",HERE/"recurring_maestro_qa_candidate.py")
m=importlib.util.module_from_spec(spec);sys.modules[spec.name]=m;spec.loader.exec_module(m)
old=(HERE/"recurring_maestro_qa.py.before").read_bytes();new=(HERE/"recurring_maestro_qa_candidate.py").read_bytes()
assert new.replace(b"primary is None and len(self.results) == len(self.modes)",b"primary is None and len(self.results) == 4")==old
original_root=m.ROOT;original_ev=m.EVIDENCE
original_names=set(f.relative_to(original_ev).as_posix() for f in original_ev.rglob("*") if f.is_file())
idle=(original_ev/"f16-idle-full-activity-dump.txt").read_bytes()
results=[]
for case in ["default4","selected3","incomplete-default","incomplete-selected","failed","pending","restore-failed"]:
 with TemporaryDirectory() as tmp,ExitStack() as stack:
  root=Path(tmp);ev=root/"evidence";ev.mkdir();cli=root/"cli";(cli/"bin").mkdir(parents=True);(cli/"lib").mkdir()
  (cli/"bin/maestro.bat").write_text("set DEFAULT_JVM_OPTS=\nmaestro.cli.AppKt %*",encoding="ascii")
  inspection=ev/"maestro-runtime-inspection-01";inspection.mkdir();(inspection/"receipt.json").write_text('{"jarHashes":{}}',encoding="ascii")
  flow=root/"flow.yaml";flow.write_bytes((HERE/"f16-recurring-readonly.yaml.before").read_bytes())
  java=root/"java.exe";java.write_bytes(b"mock")
  for f in [root/"app.apk",root/"test.apk",ev/"recurring_journey.py",root/"app/src/androidTest/java/com/saldovault/app/RecurringJourneyPhase.kt"]:
   f.parent.mkdir(parents=True,exist_ok=True);f.write_bytes(b"fixture")
  for module in [m,m.journey]:
   for name,value in [("ROOT",root),("EVIDENCE",ev),("EV",ev)]:
    if hasattr(module,name):stack.enter_context(patch.object(module,name,value))
  stack.enter_context(patch.object(m,"CLI",cli));stack.enter_context(patch.object(m,"FLOW",flow))
  stack.enter_context(patch.object(m.subprocess,"Popen",side_effect=AssertionError("No process/device/Java allowed")))
  stack.enter_context(patch.object(m.journey,"Device",side_effect=AssertionError("No Device constructor allowed")))
  stack.enter_context(patch.object(m.journey,"ADB",["REFUSE_ALL_ADB"]))
  def version(command,**kw):
   assert command==[str(java),"-version"]
   return subprocess.CompletedProcess(command,0,b'',b'openjdk version "17.0.20"')
  stack.enter_context(patch.object(m.subprocess,"run",side_effect=version))
  r=m.Run.__new__(m.Run);r.label="mock";r.java=java;r.folder=ev/"mock";r.folder.mkdir();r.pending=None;r.offline=False;r.fixture_closed=True;r.fixture=None;r.pins={};r.before=None;r.permissions=None;r.installed=None;r.uid=None;r.jars=None;r.host_restored=False;r.errors=[];r.results=[];r.observation=0
  r.modes=m.selected_modes(None if case in ["default4","incomplete-default"] else ["ar-1-light","ar-2-dark","en-2-light"])
  options=SimpleNamespace(app_apk=root/"app.apk",test_apk=root/"test.apk")
  d=SimpleNamespace(options=options,uid=10216,identity=Mock(),record=Mock(),permissions=lambda:["fixture granted=false"],installed_pins=lambda:{"app":"fixture","test":"fixture"},settings=lambda:{"global:wifi_on":"1","global:airplane_mode_on":"0","system:font_scale":"1.0"},wait_setting=Mock(),restore_host=Mock())
  def shell(*args):
   if args==("dumpsys","activity"):return idle
   if args==("wm","size"):return b"Physical size: 480x1000"
   assert args in [("cmd","connectivity","airplane-mode","enable"),("svc","wifi","disable")]
   return b''
  d.shell=shell;r.device=d;r.secure=lambda:{"accessibility_enabled":"0"};r.host=lambda:{"java":[],"boundEndpoints":[]}
  def mode(*args):
   index=r.modes.index(args)
   if case=="failed":raise RuntimeError("intended mode failure")
   if index==len(r.modes)-1 and case.startswith("incomplete"):return
   r.results.append({"language":args[0],"font":args[1],"theme":args[2],"passed":True})
   if index==len(r.modes)-1 and case=="pending":r.pending={"pid":123,"kind":"mock-unfinished"}
  r.mode=mode
  if case=="restore-failed":d.restore_host.side_effect=RuntimeError("intended restore failure")
  try:r.execute()
  except (AssertionError,RuntimeError):assert case in ["failed","pending","restore-failed"]
  else:assert case not in ["failed","pending","restore-failed"]
  control=json.loads((r.folder/"controller.json").read_bytes())
  assert control["passed"]==(case in ["default4","selected3"])
  if case=="pending":assert control["pendingProcess"] and not control["hostSettingsRestored"];d.restore_host.assert_not_called()
  if case=="failed":assert "intended mode failure" in control["primaryFailure"]
  if case=="restore-failed":assert "intended restore failure" in control["primaryFailure"] and control["cleanupFailures"]
  assert control["requestedModes"]==[list(x) for x in r.modes]
  results.append({"case":case,"passedFlag":control["passed"],"allPathsTemporary":True})
assert set(f.relative_to(original_ev).as_posix() for f in original_ev.rglob("*") if f.is_file())==original_names
assert (original_ev/"recurring_maestro_qa.py").read_bytes()==old
print(json.dumps({"actualExecuteControls":results,"zeroADBJavaOrProcessCalls":True,"repositoryEvidenceFileSetUnchanged":True}))
