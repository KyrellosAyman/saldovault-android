#!/usr/bin/env python3
"""Summarize a completed AndroidJUnitRunner log without treating adb exit 0 as a pass."""
import argparse,json,pathlib,re
p=argparse.ArgumentParser();p.add_argument('log',type=pathlib.Path);p.add_argument('--output',type=pathlib.Path);a=p.parse_args()
content=a.log.read_text(errors='replace');fields={};cases={};expected=0
for line in content.splitlines():
    if line.startswith('INSTRUMENTATION_STATUS: '):
        key,separator,value=line[len('INSTRUMENTATION_STATUS: '):].partition('=')
        if separator:fields[key]=value
    elif line.startswith('INSTRUMENTATION_STATUS_CODE: '):
        code=int(line.split(': ',1)[1]);expected=max(expected,int(fields.get('numtests','0')))
        if code!=1 and 'class' in fields and 'test' in fields:
            identity=fields['class']+'#'+fields['test'];cases[identity]={'test':identity,'status_code':code,'passed':code==0}
        fields={}
passed=sum(x['passed'] for x in cases.values());failed=sum(x['status_code'] in (-1,-2) for x in cases.values());skipped=len(cases)-passed-failed
success_summary=bool(re.search(r'OK \('+str(expected)+r' tests?\)',content))
failure_summary=bool(re.search(r'Tests run: '+str(expected)+r',\s+Failures: \d+',content))
completed=expected>0 and len(cases)==expected and (success_summary or failure_summary)
result={'log':str(a.log),'expected':expected,'completed_cases':len(cases),'passed':passed,'failed':failed,'skipped':skipped,'runner_completed':completed,'all_passed':completed and success_summary and passed==expected,'cases':list(cases.values()),'release_authorized':False}
if a.output:a.output.write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps({k:v for k,v in result.items() if k!='cases'}))
