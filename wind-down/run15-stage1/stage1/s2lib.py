# Host Silero (vad2 = whisper.cpp VAD from third_party at clone-scratch, WITH whisper_vad_reset_state after init, as vadOpen in 5ad935e8)
# Reports OBSERVED VAD flags / quiet runs / SpeechWindows cuts only. No recognition is run; recognition expectations are not claimed.
import wave,numpy as np,subprocess,json,sys,os
D=os.path.expanduser('~/saldo/clone-scratch/app/src/androidTest/assets/voice/codeswitch/')
M=os.path.expanduser('~/saldo/run14/lab/u_app/assets/ggml-silero-v6.2.0.bin')
VAD=os.path.expanduser('~/saldo/run15/stage1/vad2')
def ld(n):
    w=wave.open(D+n+'.wav');assert w.getframerate()==16000 and w.getnchannels()==1
    return np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(np.int32)
def flags(x):
    x=np.clip(x,-32768,32767).astype('<i2')
    open('/tmp/s2.raw','wb').write(x.tobytes())
    o=subprocess.run([VAD,M,'/tmp/s2.raw'],capture_output=True,text=True).stdout.split('\n')
    p=[float(l.split()[1]) for l in o if l and l[0].isdigit()]
    return p
def cuts(fl,minp,q):
    used=0;seen=False;qf=0;out=[];start=0
    for f in fl:
        used+=512
        if f:seen=True;qf=0
        else:qf+=1
        if used==128000 or (used>=minp and seen and qf>=q):
            out.append((start,start+used,'hard' if used==128000 else 'pause'));start+=used;used=0;seen=False;qf=0
    return out,start,len(fl)*512
def runs(fl):
    # quiet runs strictly between speech flags (interior), in frames, with start frame
    r=[];i=0;n=len(fl);first=next((k for k,f in enumerate(fl) if f),None);last=max((k for k,f in enumerate(fl) if f),default=None)
    if first is None:return r
    k=first
    while k<=last:
        if not fl[k]:
            j=k
            while j<=last and not fl[j]:j+=1
            r.append((k,j-k));k=j
        else:k+=1
    return r
def pink(n,rng):
    w=rng.standard_normal(n);f=np.fft.rfft(w);fr=np.arange(len(f));fr[0]=1;f=f/np.sqrt(fr);y=np.fft.irfft(f,n);return y/np.std(y)
def addnoise(x,snr,seed,speech_ref=None):
    rng=np.random.default_rng(seed);ref=x if speech_ref is None else speech_ref
    rms=np.sqrt(np.mean(ref.astype(np.float64)**2));return x+pink(len(x),rng)*rms/(10**(snr/20))
S={'PROD':(64000,15),'B':(32000,22)}
def report(name,x,spans,note=''):
    """spans: list of (label,startSample,endSample) of source clip regions (clip incl. its own internal quiet) for locating cuts"""
    p=flags(x);fl=[v>=.5 for v in p]
    ir=[(s,l) for s,l in runs(fl)]
    big=[(s,l) for s,l in ir if l>=9]
    o={'case':name,'samples':int(len(x)),'frames':len(fl),'speechFrames':sum(fl),'interiorQuietRuns(start,frames)>=9':big,'note':note}
    for s,(m,q) in S.items():
        c,cov,tot=cuts(fl,m,q)
        where=[]
        for a,b,k in c:
            lab=[l for l,s0,e0 in spans if s0<=a<e0] if False else None
            # cut at sample b (end of window): which span holds it
            inn=[l for l,s0,e0 in spans if s0<b<e0]
            where.append({'end':b,'kind':k,'cutInside':inn[0] if inn else 'gap/outside-clips'})
        o[s]={'cuts':[(a,b,k) for a,b,k in c],'where':where,'uncutTail':tot-cov}
    print(json.dumps(o,ensure_ascii=False))
    return fl
def compose(parts):
    xs=[];spans=[];pos=0
    for n,g in parts:
        a=ld(n) if isinstance(n,str) else n
        xs.append(a);spans.append((n if isinstance(n,str) else 'x',pos,pos+len(a)));pos+=len(a)
        xs.append(np.zeros(g*16,np.int32));pos+=g*16
    return np.concatenate(xs),spans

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
