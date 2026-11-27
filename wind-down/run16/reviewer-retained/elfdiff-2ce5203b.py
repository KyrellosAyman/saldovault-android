#!/usr/bin/env python3
"""Compare two aarch64 ELF .so files section by section; classify every differing .text word.
usage: elfdiff.py OLD.so NEW.so   (read-only, stdlib only)"""
import struct,sys,hashlib,collections,re
def load(p):
    d=open(p,'rb').read()
    shoff=struct.unpack_from('<Q',d,0x28)[0]; se,sn,ss=struct.unpack_from('<HHH',d,0x3A)
    hs=[struct.unpack_from('<IIQQQQIIQQ',d,shoff+i*se) for i in range(sn)]
    stro=hs[ss][4]; S={}
    for h in hs:
        n=d[stro+h[0]:d.index(b'\0',stro+h[0])].decode()
        S[n]=dict(type=h[1],addr=h[3],off=h[4],size=h[5])
    return d,S
A=load(sys.argv[1]); B=load(sys.argv[2])
def sec(X,n): d,S=X; s=S[n]; return d[s['off']:s['off']+s['size']] if s['type']!=8 else b''
print('== SECTION ACCOUNTING (%d sections in old, %d in new)'%(len(A[1]),len(B[1])))
same=[];diff=[]
for n in A[1]:
    if not n: continue
    ok=(sec(A,n)==sec(B,n) and A[1][n]['size']==B[1][n]['size'] and A[1][n]['addr']==B[1][n]['addr'])
    (same if ok else diff).append(n)
print('identical (%d): %s'%(len(same),' '.join(same)))
print('differing (%d): %s'%(len(diff),' '.join(diff)))
def cstr(X,addr):
    d,S=X; r=S['.rodata']
    if r['addr']<=addr<r['addr']+r['size']:
        i=r['off']+addr-r['addr']; return d[i:d.index(b'\0',i)]
def inrodata(X,a): r=X[1]['.rodata']; return r['addr']<=a<r['addr']+r['size']
# decode: track ADRP regs; resolve target for ADD imm / LDR|STR unsigned imm / LDP? (only common)
def decode(X):
    d,S=X; t=S['.text']; out={}; last={}
    for i in range(0,t['size'],4):
        w=struct.unpack_from('<I',d,t['off']+i)[0]; pc=t['addr']+i
        if (w&0x9f000000)==0x90000000:
            imm=((w>>5)&0x7ffff)<<2|((w>>29)&3); imm=imm-(1<<21) if imm>>20 else imm
            last[w&31]=((pc&~0xfff)+(imm<<12),i); out[i]=('ADRP',None); continue
        rn=(w>>5)&31
        if (w&0xff800000)==0x91000000 and rn in last and i-last[rn][1]<=256:   # ADD imm 64-bit (sh 0 or 12)
            sh=12 if (w>>22)&1 else 0; out[i]=('ADD',last[rn][0]+(((w>>10)&0xfff)<<sh)); continue
        if (w&0x3b000000)==0x39000000 and rn in last and i-last[rn][1]<=256:   # LDR/STR unsigned imm (any size)
            size=w>>30; out[i]=('LDRSTR',last[rn][0]+(((w>>10)&0xfff)<<size)); continue
        if (w&0x9f000000)==0x10000000:   # ADR
            imm=((w>>5)&0x7ffff)<<2|((w>>29)&3); imm=imm-(1<<21) if imm>>20 else imm
            out[i]=('ADR',pc+imm); continue
        if (w&0x3b000000)==0x18000000: out[i]=('LDRLIT',None); continue
        out[i]=('OTHER',None)
        if (w&0x1f)<32 and (w&0x9f000000)!=0x90000000: pass
    return out
dA=decode(A); dB=decode(B)
d1,S1=A; d2,S2=B; t1=S1['.text']; t2=S2['.text']
tot=0;cls=collections.Counter();unex=[]
for i in range(0,t1['size'],4):
    w1=struct.unpack_from('<I',d1,t1['off']+i)[0]; w2=struct.unpack_from('<I',d2,t2['off']+i)[0]
    if w1==w2: continue
    tot+=1; k1,a1=dA[i]; k2,a2=dB[i]
    if k1!=k2: cls['KIND_MISMATCH']+=1; unex.append((hex(t1['addr']+i),k1,k2)); continue
    if k1=='ADRP':
        cls['ADRP (page of resolved target; validated via consumer)']+=1; continue
    if k1 in('ADD','LDRSTR','ADR'):
        if a1 is None or a2 is None: cls[k1+'_UNRESOLVED']+=1; unex.append((hex(t1['addr']+i),k1,'noadrp')); continue
        if inrodata(A,a1) and inrodata(B,a2):
            s1=cstr(A,a1); s2=cstr(B,a2)
            if s1==s2 and a1!=a2: cls[k1+' -> identical .rodata string at moved address']+=1
            elif s1==s2: cls[k1+' same address']+=1
            else:
                r1=d1[S1['.rodata']['off']+a1-S1['.rodata']['addr']:][:32]; r2=d2[S2['.rodata']['off']+a2-S2['.rodata']['addr']:][:32]
                if r1==r2: cls[k1+' -> identical 32 bytes at moved .rodata address']+=1
                else: cls[k1+' -> .rodata content DIFFERS']+=1; unex.append((hex(t1['addr']+i),k1,hex(a1),hex(a2),s1,s2))
        elif a1==a2: cls[k1+' non-rodata, same address']+=1
        else: cls[k1+' non-rodata, address differs']+=1; unex.append((hex(t1['addr']+i),k1,hex(a1),hex(a2)))
    else: cls[k1+' differing']+=1; unex.append((hex(t1['addr']+i),k1,hex(w1),hex(w2)))
print('\n== .text: %d words, %d differ'%(t1['size']//4,tot))
for k,v in cls.most_common(): print('  %6d  %s'%(v,k))
print('  unclassified/unexplained entries:',len(unex)); [print('   ',u) for u in unex[:40]]
# rodata
rA=sec(A,'.rodata'); rB=sec(B,'.rodata')
fa=re.findall(rb'[\x20-\x7e]{4,}',rA); fb=re.findall(rb'[\x20-\x7e]{4,}',rB)
oa=set(fa)-set(fb); ob=set(fb)-set(fa)
print('\n== .rodata: strings %d vs %d; only-old=%s only-new=%s; order of remaining strings equal: %s'%(len(fa),len(fb),sorted(oa),sorted(ob),[s for s in fa if s not in oa]==[s for s in fb if s not in ob]))
# relative-offset words
ra=0;dl=collections.Counter()
for i in range(0,len(rA)-3,4):
    a=struct.unpack_from('<i',rA,i)[0]; b=struct.unpack_from('<i',rB,i)[0]
    if a!=b and a<0 and b<0 and abs(a)<0x200000 and abs(b)<0x200000: dl[b-a]+=1
print('   negative-offset (jump-table-like) words changed, by delta:',dict(dl))
# which differing rodata bytes are covered: strings region vs table words vs commit
diffb=[i for i in range(len(rA)) if rA[i]!=rB[i]]
print('   differing .rodata bytes:',len(diffb),'; regions:',end=' ')
runs=[];s=p=diffb[0]
for i in diffb[1:]:
    if i>p+64: runs.append((s,p)); s=i
    p=i
runs.append((s,p)); print([(hex(a),hex(b)) for a,b in runs])
# account every differing rodata byte: inside moved-string shift zone or jump-table words or commit string
# simple account: byte offsets within region 0 are string-pool shift; regions 1..n are 4-byte table words
covered=0
for a,b in runs[1:]:
    for i in range(a&~3,(b|3)+1,4):
        x=struct.unpack_from('<i',rA,i)[0]; y=struct.unpack_from('<i',rB,i)[0]
        if x!=y and (y-x)==-9: covered+=1
print('   table words with delta -9 inside non-string regions:',covered)
# rela.dyn
q1=sec(A,'.rela.dyn'); q2=sec(B,'.rela.dyn'); ok=bad=0; badl=[]
for i in range(0,len(q1),24):
    a=struct.unpack_from('<QQq',q1,i); b=struct.unpack_from('<QQq',q2,i)
    if a==b: continue
    if a[0]!=b[0] or a[1]!=b[1]: bad+=1; badl.append(('hdr',hex(a[0]))); continue
    s1=cstr(A,a[2]); s2=cstr(B,b[2])
    if s1 is not None and s1==s2: ok+=1
    else:
        # table of relative/absolute pointers into rodata/text: check numeric delta
        bad+=1; badl.append((hex(a[0]),hex(a[2]),hex(b[2])))
print('\n== .rela.dyn: %d entries, %d differ; %d point to identical string, %d other'%(len(q1)//24,ok+bad,ok,bad)); print('  other:',badl[:10])

# --- complete .rodata byte accounting: move the commit string, then diff remainder
o=rA.find(b'b53296c7\0') if rA.find(b'b53296c7\0')>=0 else None
import sys as _s
old_s=sorted(oa)[0]; new_s=sorted(ob)[0]
oo=rA.find(old_s+b'\0'); no=rB.find(new_s+b'\0')
t=bytearray(rA); del t[oo:oo+len(old_s)+1]; t[no:no]=new_s+b'\0'
print('\n== .rodata reconstruction: remove old commit string at %d, insert new at %d'%(oo,no))
rem=[i for i in range(len(t)) if t[i]!=rB[i]]
print('   residual differing bytes after reconstruction:',len(rem))
words=sorted(set(i&~3 for i in rem)); allm9=all(struct.unpack_from('<i',rB,i)[0]-struct.unpack_from('<i',bytes(t),i)[0]==-9 for i in words)
print('   residual 4-byte words:',len(words),'; every residual word is an int32 offset that is exactly -9 lower in new:',allm9)
