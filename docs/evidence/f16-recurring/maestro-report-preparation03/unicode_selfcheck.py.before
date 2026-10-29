import sys,json,hashlib,subprocess,importlib.util,ast
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import patch
if sys.flags.optimize:raise SystemExit("Run without -O: controls need assertions")
HERE=Path(__file__).resolve().parent
FIXTURES=HERE.parent/"maestro-unicode-preparation01"
sys.path.insert(0,str(HERE.parent))
spec=importlib.util.spec_from_file_location("candidate",HERE/"recurring_maestro_qa_candidate.py")
m=importlib.util.module_from_spec(spec);sys.modules[spec.name]=m;spec.loader.exec_module(m)
m.self_check()
original=(HERE/"recurring_maestro_qa.py").read_bytes(); flow=(HERE/"f16-recurring-readonly.yaml").read_bytes()
canonical=m.ROOT/"docs/evidence/f16-recurring/recurring_maestro_qa.py"
assert canonical.read_bytes()==original and m.FLOW.read_bytes()==flow
old=ast.parse(original);new=ast.parse((HERE/"recurring_maestro_qa_candidate.py").read_bytes())
def nodes(tree):return {n.name:ast.dump(n,include_attributes=False) for n in tree.body if isinstance(n,(ast.FunctionDef,ast.ClassDef))}
a=nodes(old);b=nodes(new)
assert set(b)-set(a)=={"write_mode_flow","selected_modes"}
assert all(a[k]==b[k] for k in a if k not in {"Run","main"})
a=nodes(next(n for n in old.body if isinstance(n,ast.ClassDef) and n.name=="Run"));b=nodes(next(n for n in new.body if isinstance(n,ast.ClassDef) and n.name=="Run"))
assert a.keys()==b.keys() and {k for k in a if a[k]!=b[k]}=={"__init__","mode","maestro","execute"}
real=json.loads((m.EVIDENCE/"maestro-f16-m10q03/m-f16-m10q03-ar-1-command.json").read_bytes())["environment"]
cases={"ar":real,"en":{**real,"NEW":"New recurring expense","SAVE":"Save","NAME_ERROR":"Enter a recurring expense name.","ADVANCED":"Advanced schedule","EVERY":"Every","CANCEL":"Cancel"},"escaped":{**real,"NEW":"quoted \" value: \n# safe scalar \\ ","SAVE":"true","EVERY":"12"}}
results=[]
for name,values in cases.items():
 path=FIXTURES/(name+"-flow02.yaml"); expected=FIXTURES/(name+"-expected02.json")
 assert json.loads(expected.read_bytes())==values
 with TemporaryDirectory() as scratch:
  probe=Path(scratch)/"flow.yaml";m.write_mode_flow(probe,values);assert probe.read_bytes()==path.read_bytes()
 assert path.read_bytes().split(b"---",1)[1]==flow.split(b"---",1)[1]
 command=[str(m.JAVA),"-cp",str(FIXTURES)+";C:/Users/User/.maestro/lib/*","FlowEnvProbe",str(path),str(m.FLOW),str(expected)]
 assert all(x.isascii() for x in command)
 r=subprocess.run(command,capture_output=True,timeout=20)
 assert r.stdout.endswith(b"UTF8_CONFIG_AND_COMMAND_ENV_EXACT; ORIGINAL_PARSED_ACTIONS_EXACT; DEFINITIONS=1\r\n")
 assert r.returncode==0,(name,r.returncode,r.stdout,r.stderr)
 results.append({"name":name,"parsedConfigAndCommandEnvExact":True,"parsedActionsExact":True,"flowSha256":m.sha(path)})
negatives=0
with TemporaryDirectory() as tmp:
 for mutation in [lambda d:d.pop("NEW"),lambda d:d.update(EXTRA="bad"),lambda d:d.update(NEW=None),lambda d:d.update(NEW=""),lambda d:d.update(NEW="bad\0value")]:
  data=dict(real);mutation(data);dest=Path(tmp)/"refused.yaml"
  try:m.write_mode_flow(dest,data)
  except AssertionError:assert not dest.exists();negatives+=1
  else:raise AssertionError("Invalid values admitted")
 for bad in [flow.replace(b"appId: com.saldovault.app",b"appId: foreign.app"),flow+b"\r\n---\r\n",flow.replace(b"- tapOn: ${SAVE}",b"- launchApp: true")]:
  template=Path(tmp)/"template.yaml";template.write_bytes(bad);dest=Path(tmp)/"refused.yaml"
  with patch.object(m,"FLOW",template):
   try:m.write_mode_flow(dest,real)
   except (AssertionError,ValueError):assert not dest.exists();negatives+=1
   else:raise AssertionError("Changed template admitted")
 path=Path(tmp)/"once.yaml";m.write_mode_flow(path,real);before=path.read_bytes()
 try:m.write_mode_flow(path,real)
 except FileExistsError:assert path.read_bytes()==before;negatives+=1
 else:raise AssertionError("Existing original overwritten")
assert m.selected_modes(None)==m.MODES
names=["ar-1-light","ar-2-dark","en-2-light"]
assert m.selected_modes(names)==[m.MODES[i] for i in (1,2,3)]
for bad in ([],["unknown"],["ar-1-light","ar-1-light"],"ar-1-light",[None]):
 with patch.object(m.journey,"Device") as device:
  try:m.Run("mock",m.JAVA,bad)
  except AssertionError:pass
  else:raise AssertionError("Invalid selected modes admitted")
  device.assert_not_called()
with patch.object(m,"Run") as run,patch.object(sys,"argv",["candidate","--execute","--run","mock",*sum((["--mode",name] for name in names),[])]):
 m.main();run.assert_called_once_with("mock",m.JAVA,names);run.return_value.execute.assert_called_once()
with patch.object(m,"Run") as run,patch.object(sys,"argv",["candidate","--execute","--run","mock"]):
 m.main();run.assert_called_once_with("mock",m.JAVA,None)
with TemporaryDirectory() as tmp:
 from types import SimpleNamespace
 target=Path(tmp)/"flow.yaml";m.write_mode_flow(target,real)
 r=m.Run.__new__(m.Run);r.pins={str(target):m.sha(target)};r.jars=None;r.installed={"test":"fixed"};r.device=SimpleNamespace(installed_pins=lambda:r.installed)
 r.unchanged();target.write_bytes(target.read_bytes()+b"# drift\n")
 try:r.unchanged()
 except AssertionError:pass
 else:raise AssertionError("Generated executed flow drift admitted")
mode=next(n for n in new.body if isinstance(n,ast.ClassDef) and n.name=="Run")
mode=next(n for n in mode.body if isinstance(n,ast.FunctionDef) and n.name=="mode")
text=ast.unparse(mode)
assert "self.pins[str(mode_flow)] = sha(mode_flow)" in text
print("fixed default4/selected3/5 invalid selections/main routes/generated-flow actual unchanged drift controls pass")
assert canonical.read_bytes()==original and m.FLOW.read_bytes()==flow
print(json.dumps({"pureRefusalControls":negatives,"realInstalledParserCases":results,"canonicalUnchanged":True,"noDeviceOrServerOrCliExecution":True,"candidateSha256":m.sha(HERE/"recurring_maestro_qa_candidate.py")}))
print("Unicode env controls passed; installed parser only, zero device/CLI execution")
