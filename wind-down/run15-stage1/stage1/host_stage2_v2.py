# Revised construction proof. Host Silero via vad2 (reset after init). Observed flags/quiet runs/cuts only; no recognition.
import json
exec(open('host_stage2_prep.py').read().split("ME={'ME1'")[0])
def vadspan(n):
    x=ld(n);p=flags(x);fl=[v>=.5 for v in p];ix=[i for i,f in enumerate(fl) if f];return x,ix[0]*512,(ix[-1]+1)*512
def crisp(n):  # trim to the VAD-flagged speech span: hard start/stop on first/last flagged frame
    x,a,b=vadspan(n);return x[a:b]
def maxquiet_before(fl,limit_frames):
    best=cur=0;seen=False
    for f in fl[:limit_frames]:
        if f:seen=True;cur=0
        else:
            if seen:cur+=1
        best=max(best,cur)
    return best
def info(name,x):
    p=flags(x);fl=[v>=.5 for v in p];o={'case':name,'samples':len(x),'frames':len(fl),'speechFrames':sum(fl)}
    for s,(m,q) in S.items():
        c,cov,tot=cuts(fl,m,q);o[s]=[(a,b,k) for a,b,k in c];o[s+'_uncutTail']=tot-cov
    o['interiorQuietRuns>=9']=[(s,l) for s,l in runs(fl) if l>=9];return o,fl
ME={'ME1':('ctrl-en-pure','ctrl-ar-pure'),'ME2':('us-en-1','ctrl-ar-pure')}
print('## S1 crisp (both entries trimmed to VAD-flagged span, i.e. hard-ended) and as-fixture (run15 shape)')
for me,(a,b) in ME.items():
    for mode in ['crisp','fixture']:
        for g in ([600,650,700,750,800,1000] if mode=='crisp' else [700,1000]):
            e1=crisp(a) if mode=='crisp' else ld(a);e2=crisp(b) if mode=='crisp' else ld(b)
            x=np.concatenate([e1,np.zeros(g*16,np.int32),e2]);o,fl=info(f'S1 {me} {mode} gap{g}',x)
            o['entry1End']=len(e1);o['entry2Start']=len(e1)+g*16
            gapq=[(s,l) for s,l in o['interiorQuietRuns>=9'] if s*512>=len(e1)-8192]
            o['quietRunAtGap']=gapq;print(json.dumps(o))
print('## S5 forced-cut construction: continuous speech, clips trimmed to VAD span, joined with 0 gap')
order=['us-en-1','ctrl-en-pure','ctrl-ar-pure','eg-ar-en-1','us-en-2','ctrl-en-pure','eg-ar-en-2','gb-en-1','msa-ar-en-1','gulf-ar-en-1']
cand=[]
for k in range(4,len(order)+1):
    x=np.concatenate([crisp(c) for c in order[:k]]);o,fl=info(f'S5 {k}clips0gap',x);o['maxQuietRunFrames(interior)']=max([l for s,l in runs(fl)],default=0)
    o['maxQuietBeforeFirstHardBound']=maxquiet_before(fl,250);print(json.dumps(o))
