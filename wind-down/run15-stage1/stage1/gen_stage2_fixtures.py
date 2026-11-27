# Generates the 16 new Stage 2 WAV fixtures + Stage2Spec.kt (pinned sha256, expected host cuts). Deterministic. Lab only.
import json,hashlib,wave,os,sys
from s2lib import *
OUT=os.path.expanduser('~/saldo/clone-scratch/app/src/androidTest/assets/voice/stage2/');os.makedirs(OUT,exist_ok=True)
def vspan(n):
    x=ld(n);p=flags(x);fl=[v>=.5 for v in p];ix=[i for i,f in enumerate(fl) if f];return x[ix[0]*512:(ix[-1]+1)*512]
def env(x,w=512): return np.array([np.sqrt(np.mean(x[i:i+w].astype(np.float64)**2)) for i in range(0,len(x)-w+1,w)])
def Z(ms):return np.zeros(ms*16,np.int32)
def pin(a,lo_f,hi_f):
    e=ld(a);p=flags(e);fl=[v>=.5 for v in p];ix=[i for i,f in enumerate(fl) if f]
    lo=ix[0]+int(lo_f*(ix[-1]-ix[0]));hi=ix[0]+int(hi_f*(ix[-1]-ix[0]));r=env(e);k=min(range(lo,hi),key=lambda i:r[i]);return k*512+256
def hes(a,ip,h): e=ld(a);return np.concatenate([e[:ip],Z(h),e[ip:]])
ME1=('ctrl-en-pure','ctrl-ar-pure');ME2=('us-en-1','ctrl-ar-pure')
C={}
C['s1_me1_crisp650']=np.concatenate([vspan(ME1[0]),Z(650),vspan(ME1[1])])
C['s1_me1_crisp700']=np.concatenate([vspan(ME1[0]),Z(700),vspan(ME1[1])])
C['s1_me1_crisp1000']=np.concatenate([vspan(ME1[0]),Z(1000),vspan(ME1[1])])
C['s1_me1_fixture1000']=np.concatenate([ld(ME1[0]),Z(1000),ld(ME1[1])])
ip1e=pin(ME1[0],.3,.7);ip1l=pin(ME1[0],.6,.9);ip2l=pin(ME2[0],.6,.9)
C['s2_me1_early_h800']=np.concatenate([hes(ME1[0],ip1e,800),Z(1000),ld(ME1[1])])
C['s2_me1_late_h700']=np.concatenate([hes(ME1[0],ip1l,700),Z(1000),ld(ME1[1])])
C['s2_me1_late_h800']=np.concatenate([hes(ME1[0],ip1l,800),Z(1000),ld(ME1[1])])
C['s2_me2_late_h600']=np.concatenate([hes(ME2[0],ip2l,600),Z(1000),ld(ME2[1])])
C['s2_me2_late_h700']=np.concatenate([hes(ME2[0],ip2l,700),Z(1000),ld(ME2[1])])
def noisy(me,snr):
    x0=np.concatenate([np.zeros(48000,np.int32),ld(me[0]),Z(1000),ld(me[1])]);p=flags(x0);fl=[v>=.5 for v in p];r=env(x0)
    srms=float(np.sqrt(np.mean([r[i]**2 for i,f in enumerate(fl) if f])));rng=np.random.default_rng(7)
    return x0+pink(len(x0),rng)*srms/(10**(snr/20)),srms
C['s3_me1_20db'],s1r=noisy(ME1,20);C['s3_me1_5db'],_=noisy(ME1,5);C['s3_me2_5db'],s2r=noisy(ME2,5)
C['s4_allquiet5s']=np.zeros(80000,np.int32)
C['s4_noiseonly5s']=pink(80000,np.random.default_rng(7))*s1r/(10**(5/20))
C['s4_short']=vspan('ctrl-ar-pure')
C['s5_6clips0gap']=np.concatenate([vspan(c) for c in ['us-en-1','ctrl-en-pure','ctrl-ar-pure','eg-ar-en-1','us-en-2','ctrl-en-pure']])
ENT={'ME1':[('I spent fifty dollars today',5000,'USD'),('دفعت خمسين جنيه النهارده',5000,'EGP')],'ME2':[('I spent forty dollars on gas at Shell',4000,'USD'),('دفعت خمسين جنيه النهارده',5000,'EGP')]}
ENTRY={'s5_6clips0gap':[('us-en-1 forty dollars',4000,'USD'),('ctrl-en-pure fifty dollars',5000,'USD'),('ctrl-ar-pure fifty pounds',5000,'EGP'),('eg-ar-en-1 fifty pounds',5000,'EGP'),('us-en-2 one hundred twenty five dollars',12500,'USD'),('ctrl-en-pure fifty dollars',5000,'USD')]}
for k in C:
    if k.startswith(('s1_me1','s2_me1','s3_me1')):ENTRY[k]=ENT['ME1']
    elif k.startswith(('s2_me2','s3_me2')):ENTRY[k]=ENT['ME2']
    elif k.startswith('s4'):ENTRY[k]=[]
rows=[]
for k,x in C.items():
    a=np.clip(x,-32768,32767).astype('<i2')   # truncation, identical to the host flags() path
    path=OUT+k+'.wav'
    with wave.open(path,'wb') as w:
        w.setnchannels(1);w.setsampwidth(2);w.setframerate(16000);w.writeframes(a.tobytes())
    sha=hashlib.sha256(open(path,'rb').read()).hexdigest()
    pcm=a.astype(np.int32);p=flags(pcm);fl=[v>=.5 for v in p]
    cp,_,_=cuts(fl,64000,15);cb,_,_=cuts(fl,32000,22)
    rows.append(dict(id=k,samples=len(a),sha=sha,speechFrames=sum(fl),frames=len(fl),maxInteriorQuiet=max([l for s,l in runs(fl)],default=0),PROD=[(s,b-s,kk) for s,b,kk in cp],B=[(s,b-s,kk) for s,b,kk in cb],entries=ENTRY[k]))
json.dump(dict(rows=rows,pins=dict(me1_early=ip1e,me1_late=ip1l,me2_late=ip2l),speechRms=dict(me1=s1r,me2=s2r)),open('stage2-fixtures-manifest.json','w'),ensure_ascii=False,indent=1)
for r in rows:print(r['id'],r['samples'],r['sha'][:12],f"sp{r['speechFrames']}/{r['frames']}",'PROD',r['PROD'],'B',r['B'])
print('pins',ip1e,ip1l,ip2l,'rms',s1r,s2r)
