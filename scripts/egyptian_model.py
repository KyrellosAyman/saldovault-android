"""Convert Ibrahim Amin's Apache-2.0 Egyptian/English Whisper Small to GGML Q5_1.
Uses the multilingual tokenizer and mel filters of the pinned Whisper Base GGML.
Build-time only. Usage: python3 scripts/egyptian_model.py BASE OUTPUT [SAFETENSORS]
"""
from pathlib import Path
import hashlib
import json
import struct
import subprocess
import sys
import tempfile
import numpy as np

REV = '9e5bb219bc873b87e03fa156a17000a42a0ea3f9'
URL = f'https://huggingface.co/IbrahimAmin/code-switched-egyptian-arabic-whisper-small/resolve/{REV}/model.safetensors'
SHA = 'c73d3f27d829c1ff773f8a23e1d7513f477dbfe8c42fc38276747613cd5f9bd3'
BASE = '422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898'

def check(path, expected):
    with path.open('rb') as f:
        if hashlib.file_digest(f, 'sha256').hexdigest() != expected:
            raise ValueError("Unverified model input")

def ggml_name(key):
    name = key.removeprefix('model.').replace('.layers.', '.blocks.')
    for source, target in [
        ('decoder.layer_norm.', 'decoder.ln.'), ('encoder.layer_norm.', 'encoder.ln_post.'),
        ('embed_positions.weight','positional_embedding'), ('embed_tokens.weight','token_embedding.weight'),
        ('self_attn_layer_norm','attn_ln'), ('encoder_attn_layer_norm','cross_attn_ln'),
        ('self_attn.', 'attn.'), ('encoder_attn.', 'cross_attn.'), ('final_layer_norm','mlp_ln'),
        ('fc1.', 'mlp.0.'), ('fc2.','mlp.2.'), ('q_proj.', 'query.'), ('k_proj.', 'key.'),
        ('v_proj.', 'value.'), ('out_proj.', 'out.')]:
        name = name.replace(source,target)
    return name

def q5(block):
    x = block.reshape(-1,32)
    minimum = x.min(axis=1,keepdims=True)
    scale = (x.max(axis=1,keepdims=True)-minimum)/np.float32(31)
    inv = np.divide(1.,scale,out=np.zeros_like(scale),where=scale!=0)
    codes = ((x-minimum)*inv+np.float32(.5)).astype('u1')
    top = np.packbits(codes >> 4,axis=1,bitorder='little')
    low = (codes[:,:16]&15) | (codes[:,16:]<<4)
    return np.concatenate([scale.astype('<f2').view('u1'), minimum.astype('<f2').view('u1'),top,low],axis=1)

def convert(base, weights, output):
    check(base,BASE)
    check(weights,SHA)
    with weights.open('rb') as src, base.open('rb') as template, output.open('wb') as out:
        header=json.loads(src.read(int.from_bytes(src.read(8),'little')))
        start=src.tell()
        out.write(struct.pack('<12i',0x67676d6c,51865,1500,768,12,12,448,768,12,12,80,1009))
        template.seek(48)
        out.write(template.read(572465-48))
        header.pop('__metadata__')
        if len(header)!=479:
            raise ValueError("Wrong tensor count")
        for key, entry in sorted(header.items()):
            name=ggml_name(key)
            dims=entry['shape']
            begin,end=entry['data_offsets']
            if entry['dtype']!='F32' or end-begin != 4*np.prod(dims):
                raise ValueError("Wrong tensor layout")
            if name in ('encoder.conv1.bias','encoder.conv2.bias'):
                dims=[dims[0],1]
            kind=0 if len(dims)==1 or name.endswith('positional_embedding') or name.endswith(('conv1.bias','conv2.bias')) else (7 if len(dims)==2 else 1)
            out.write(struct.pack('<iii',len(dims),len(name),kind))
            out.write(struct.pack('<'+'i'*len(dims),*reversed(dims)))
            out.write(name.encode('ascii'))
            src.seek(start+begin)
            for offset in range(0,end-begin,4*1024*1024):
                values=np.frombuffer(src.read(min(4*1024*1024,end-begin-offset)),dtype='<f4')
                (q5(values) if kind==7 else values.astype('<f2' if kind==1 else '<f4')).tofile(out)

if __name__=='__main__':
    with tempfile.TemporaryDirectory() as tmp:
        source=Path(sys.argv[3]) if len(sys.argv)>3 else Path(tmp)/'model.safetensors'
        if len(sys.argv)==3:
            subprocess.run(['curl','-fsSL','--max-time','600','--retry','3',URL,'-o',str(source)],check=True)
        convert(Path(sys.argv[1]),source,Path(sys.argv[2]))
