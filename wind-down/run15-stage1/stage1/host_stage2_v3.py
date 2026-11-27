import json
from s2lib import *
ME={"ME1":("ctrl-en-pure","ctrl-ar-pure"),"ME2":("us-en-1","ctrl-ar-pure")}
def env(x,w=512):
    return np.array([np.sqrt(np.mean(x[i:i+w].astype(np.float64)**2)) for i in range(0,len(x)-w+1,w)])
print('## S2 pinned hesitation insertion: minimum 32ms-frame RMS inside 30-70% of the VAD speech span of entry 1 (envelope, not forced alignment)')
pins={}
for me,(a,b) in ME.items():
    e=ld(a);p=flags(e);fl=[v>=.5 for v in p];ix=[i for i,f in enumerate(fl) if f];lo=ix[0]+int(.3*(ix[-1]-ix[0]));hi=ix[0]+int(.7*(ix[-1]-ix[0]))
    r=env(e);k=min(range(lo,hi),key=lambda i:r[i]);med=float(np.median(r[ix[0]:ix[-1]+1]))
    pins[me]=k*512+256;print(f'PIN {me} entry1={a} insertSample={pins[me]} (frame {k}, rms {r[k]:.0f} vs speech median {med:.0f}, VADp={p[k]:.2f}, span frames {ix[0]}-{ix[-1]}, search frames {lo}-{hi})')
for me,(a,b) in ME.items():
    e=ld(a);ip=pins[me]
    for h in [400,600,700,800,900]:
        e1=np.concatenate([e[:ip],np.zeros(h*16,np.int32),e[ip:]]);x=np.concatenate([e1,np.zeros(1000*16,np.int32),ld(b)])
        o,fl=info(f'S2 {me} hesitation{h}ms@{ip}',x);o['entry1Len']=len(e1)
        q=[(s,l) for s,l in o['interiorQuietRuns>=9'] if s*512<=ip+h*16 and s*512+l*512>=ip]
        o['quietRunAtInsert']=q;o['splitInsideEntry1']=[bb for aa,bb,k in o['B'] if bb<len(e1)-8192]
        o['PRODsplitInsideEntry1']=[bb for aa,bb,k in o['PROD'] if bb<len(e1)-8192];print(json.dumps(o))
print('## S3 noise: pink, seed 7, gain from SNR vs RMS of VAD-flagged speech frames of the clean composite; same gain over whole extent (3 s lead-in + entries + 1000ms gap); no hesitation')
for me,(a,b) in ME.items():
    x0=np.concatenate([np.zeros(48000,np.int32),ld(a),np.zeros(16000,np.int32),ld(b)])
    p=flags(x0);fl=[v>=.5 for v in p];r=env(x0);srms=float(np.sqrt(np.mean([r[i]**2 for i,f in enumerate(fl) if f])))
    o,_=info(f'S3 {me} clean',x0);print(json.dumps(o))
    for snr in [20,10,5]:
        rng=np.random.default_rng(7);n=pink(len(x0),rng)*srms/(10**(snr/20));x=x0+n
        o,fl2=info(f'S3 {me} snr{snr}dB speechRMS={srms:.0f}',x);o['achievedSNR_dB_check']=round(20*np.log10(srms/np.std(n)),2)
        o['gapQuiet']=[(s,l) for s,l in o['interiorQuietRuns>=9'] if s*512>=48000+len(ld(a))-8192];print(json.dumps(o))
