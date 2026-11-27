import json
from s2lib import *
ME={"ME1":("ctrl-en-pure","ctrl-ar-pure"),"ME2":("us-en-1","ctrl-ar-pure")}
def env(x,w=512): return np.array([np.sqrt(np.mean(x[i:i+w].astype(np.float64)**2)) for i in range(0,len(x)-w+1,w)])
print('## S2-late: pinned insertion = min frame RMS inside 60-90% of VAD speech span (after the 32000-sample floor)')
for me,(a,b) in ME.items():
    e=ld(a);p=flags(e);fl=[v>=.5 for v in p];ix=[i for i,f in enumerate(fl) if f];lo=ix[0]+int(.6*(ix[-1]-ix[0]));hi=ix[0]+int(.9*(ix[-1]-ix[0]))
    r=env(e);k=min(range(lo,hi),key=lambda i:r[i]);ip=k*512+256;med=float(np.median(r[ix[0]:ix[-1]+1]))
    print(f'PIN {me} late insertSample={ip} (frame {k}, rms {r[k]:.0f} vs speech median {med:.0f}, VADp={p[k]:.2f}, search {lo}-{hi})')
    for h in [600,700,800,900]:
        e1=np.concatenate([e[:ip],np.zeros(h*16,np.int32),e[ip:]]);x=np.concatenate([e1,np.zeros(16000,np.int32),ld(b)])
        o,fl2=info(f'S2late {me} h{h}@{ip}',x);o['entry1Len']=len(e1)
        o['quietRunAtInsert']=[(s,l) for s,l in o['interiorQuietRuns>=9'] if s*512<=ip+h*16 and s*512+l*512>=ip]
        o['splitInsideEntry1']=[bb for aa,bb,kk in o['B'] if bb<len(e1)-8192];o['PRODsplitInsideEntry1']=[bb for aa,bb,kk in o['PROD'] if bb<len(e1)-8192];print(json.dumps(o))
