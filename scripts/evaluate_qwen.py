#!/usr/bin/env python3
"""Public-development speech smoke only, not held-out financial or physical-phone acceptance.
Requires sherpa-onnx==1.13.8 and soundfile. Models/fixtures stay outside source distribution.
"""
import argparse,pathlib,json,time,hashlib,re,unicodedata
import numpy as np
import soundfile as sf
import sherpa_onnx
p=argparse.ArgumentParser();p.add_argument('--model',type=pathlib.Path,required=True);p.add_argument('--fixtures',type=pathlib.Path,required=True);p.add_argument('--output',type=pathlib.Path,required=True);a=p.parse_args()
model=a.model
recognizer=sherpa_onnx.OfflineRecognizer.from_qwen3_asr(conv_frontend=str(model/'conv_frontend.onnx'),encoder=str(model/'encoder.int8.onnx'),decoder=str(model/'decoder.int8.onnx'),tokenizer=str(model/'tokenizer'),num_threads=3,max_new_tokens=256,max_total_len=512,provider='cpu',debug=False)
def normalize(s):
 s=unicodedata.normalize('NFKC',s).lower();s=re.sub('[\u064b-\u065f\u0670\u0640]','',s);s=re.sub('[أإآ]','ا',s)
 return re.sub(r'[^\w\s]',' ',s).split()
def edit(ref,hyp):
 old=list(range(len(hyp)+1))
 for i,word in enumerate(ref,1):
  new=[i]
  for k,token in enumerate(hyp,1):new.append(min(new[-1]+1,old[k]+1,old[k-1]+(word!=token)))
  old=new
 return old[-1]
def decode(samples,sr,label,reference=None):
 stream=recognizer.create_stream();stream.accept_waveform(sr,samples);start=time.perf_counter();recognizer.decode_stream(stream);elapsed=time.perf_counter()-start;text=stream.result.text
 result={'sample':label,'sample_sha256':hashlib.sha256(samples.tobytes()).hexdigest(),'audio_seconds':len(samples)/sr,'host_seconds':elapsed,'text':text}
 if reference is not None:result.update(reference_words=len(normalize(reference)),word_edits=edit(normalize(reference),normalize(text)))
 print(json.dumps(result,ensure_ascii=False),flush=True);return result
refs=[('10013199422658976283.wav','قام البرتغاليون بتدميرها وإعادة بنائها تحت اسم "كازا برانكا"، فقط ليهجروها بعد زلزال 1755.'),('10138255891586291976.wav','ومع هذا فمعظم الإشارات يتم التعبير عنها باللغة الكاتالونية لأنها وبموجب القانون تعتبر اللغة الرسمية الأولى.'),('10244002567270267663.wav','عندما سافرت إلى الخارج في البداية، ربما كان الناس صبورين ومتفهمين، مع العلم أن المسافرين في بلد جديد بحاجة إلى التكيف.')]
results=[]
for name,reference in refs:
 audio,sr=sf.read(a.fixtures/name,dtype='float32');results.append(decode(audio,sr,name,reference))
ar,sr=sf.read(a.fixtures/refs[0][0],dtype='float32');en,en_sr=sf.read(a.fixtures/'jfk.wav',dtype='float32');assert sr==en_sr==16000
mixed=np.concatenate([ar,en]);results.append(decode(mixed,sr,'two-public-utterance-language-switch'))
for index,(start,end) in enumerate([(0,8),(7,16),(15,len(mixed)/sr)]):results.append(decode(mixed[int(start*sr):int(end*sr)],sr,f'overlap-window-{index}'))
a.output.write_text(json.dumps({'scope':'Host-only public development smoke. Concatenated utterances are not natural within-sentence financial code switches or phone performance. FLEURS CC BY 4.0 + official whisper.cpp JFK sample.','engine':'sherpa-onnx 1.13.8','model':model.name,'results':results},ensure_ascii=False,indent=2)+'\n')
