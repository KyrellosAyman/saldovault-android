from pathlib import Path
import subprocess,sys,json,hashlib
if sys.flags.optimize:raise SystemExit('Assertions required')
folder=Path('docs/evidence/ux01-audit/validation60');folder.mkdir(exist_ok=False)
commands={'register':['python','scripts/check_feature_progress.py'],'renderer':['node','scripts/check_feature_progress.mjs'],'register-controls':['python','scripts/test_feature_progress.py'],'reader-controls':['python','scripts/run_talkback_qa.py','--self-test'],'acceptance':['python','app/build/ux01_accept.py']}
results={}
for label,command in commands.items():
 r=subprocess.run(command,capture_output=True,timeout=60)
 (folder/(label+'.txt')).write_bytes(r.stdout+r.stderr);results[label]={'exit':r.returncode,'log':label+'.txt'}
 assert r.returncode==0,(label,r.stderr.decode(errors='replace'))
receipt={'commands':results,'htmlSha256':hashlib.sha256(Path('features_progress.html').read_bytes()).hexdigest(),'readerControllerSha256':hashlib.sha256(Path('scripts/run_talkback_qa.py').read_bytes()).hexdigest()}
(folder/'result.json').write_text(json.dumps(receipt,indent=2),encoding='utf8');print(results)
