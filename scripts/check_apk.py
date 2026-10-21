#!/usr/bin/env python3
"""Inspect an internal APK; this does not authorize release or test a physical phone."""
import argparse, hashlib, json, os, pathlib, struct, subprocess, zipfile
p=argparse.ArgumentParser();p.add_argument('apk',type=pathlib.Path);p.add_argument('--build-tools',required=True,type=pathlib.Path);p.add_argument('--output',type=pathlib.Path);a=p.parse_args()
libraries=[]
with zipfile.ZipFile(a.apk) as archive:
    for name in archive.namelist():
        if not (name.startswith('lib/') and name.endswith('.so')):continue
        data=archive.read(name)
        if data[:4]!=b'\x7fELF' or data[4:6]!=b'\x02\x01':raise SystemExit('Expected a little-endian 64-bit ELF: '+name)
        offset=struct.unpack_from('<Q',data,32)[0];size,count=struct.unpack_from('<HH',data,54)
        alignments=[struct.unpack_from('<Q',data,offset+i*size+48)[0] for i in range(count) if struct.unpack_from('<I',data,offset+i*size)[0]==1]
        libraries.append({'path':name,'alignments':alignments,'passed':bool(alignments) and all(x>=16384 for x in alignments)})
if not libraries or not all(x['passed'] for x in libraries):raise SystemExit('Native ELF alignment failed')
subprocess.run([str(a.build_tools/('zipalign.exe' if os.name=='nt' else 'zipalign')),'-c','-P','16','4',str(a.apk)],check=True,capture_output=True)
signature=subprocess.run([str(a.build_tools/('apksigner.bat' if os.name=='nt' else 'apksigner')),'verify','--print-certs',str(a.apk)],check=True,capture_output=True,text=True).stdout
result={'apk_sha256':hashlib.sha256(a.apk.read_bytes()).hexdigest(),'libraries':libraries,'zip_alignment_16kb':True,'signer_report':signature,'release_authorized':False}
if a.output:a.output.write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps({'packaged_libraries':len(libraries),'elf_and_zip_alignment_passed':True,'signature_verified':True,'release_authorized':False}))
