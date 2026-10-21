#!/usr/bin/env python3
"""Sign an internal candidate with the existing pinned owner key; never generates a new key.

Keep the signing directory outside Git. Passing this check is not release authorization.
"""
import argparse,hashlib,json,os,pathlib,subprocess
p=argparse.ArgumentParser();p.add_argument('--signing-dir',type=pathlib.Path,required=True);p.add_argument('--build-tools',type=pathlib.Path,required=True);p.add_argument('--keytool',type=pathlib.Path,required=True);p.add_argument('--apk',type=pathlib.Path,required=True);p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
if a.out.exists():raise SystemExit('Refusing to overwrite an existing APK output. Choose a new candidate filename.')
root=pathlib.Path(__file__).resolve().parents[1]
credential_file=a.signing_dir/'signing-credentials.json';keystore=a.signing_dir/'SaldoVault-Release.p12'
if not credential_file.is_file() or not keystore.is_file():raise SystemExit('Restore the existing private signing recovery package outside Git. Do not replace the signer for an update.')
credentials=json.loads(credential_file.read_text());env=os.environ.copy();env['SALDOVAULT_KEYSTORE_PASSWORD']=credentials['password']
cert=subprocess.run([str(a.keytool),'-exportcert','-keystore',str(keystore),'-alias',credentials['alias'],'-storepass:env','SALDOVAULT_KEYSTORE_PASSWORD'],env=env,capture_output=True,check=True).stdout
actual=hashlib.sha256(cert).hexdigest();expected=json.loads((root/'docs/evidence/release-certificate.json').read_text())['fingerprints']['sha256'].replace(':','').lower()
if actual!=expected:raise SystemExit('Refusing a signing certificate that differs from the pinned owner certificate.')
a.out.parent.mkdir(parents=True,exist_ok=True)
apksigner=a.build_tools/('apksigner.bat' if os.name=='nt' else 'apksigner')
subprocess.run([str(apksigner),'sign','--ks',str(keystore),'--ks-key-alias',credentials['alias'],'--ks-pass','env:SALDOVAULT_KEYSTORE_PASSWORD','--key-pass','env:SALDOVAULT_KEYSTORE_PASSWORD','--out',str(a.out),str(a.apk)],env=env,check=True)
subprocess.run([str(apksigner),'verify',str(a.out)],check=True)
print(json.dumps({'signed_candidate':str(a.out),'pinned_owner_certificate':True,'release_authorized':False}))
