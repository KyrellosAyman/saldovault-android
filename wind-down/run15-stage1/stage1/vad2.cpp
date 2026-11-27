#include "whisper.h"
#include <cstdio>
#include <vector>
#include <cstdint>
#include <cstdlib>
int main(int argc,char**argv){
  // usage: vad model raw_s16le_file
  auto p=whisper_vad_default_context_params();p.use_gpu=false;p.n_threads=1;
  auto*c=whisper_vad_init_from_file_with_params(argv[1],p);if(!c){fprintf(stderr,"open fail\n");return 1;} whisper_vad_reset_state(c);
  FILE*f=fopen(argv[2],"rb");std::vector<int16_t> s;int16_t b[4096];size_t n;
  while((n=fread(b,2,4096,f))>0)s.insert(s.end(),b,b+n);
  float fl[512];
  for(size_t i=0;i+512<=s.size();i+=512){
    for(int k=0;k<512;k++)fl[k]=s[i+k]/32768.f;
    float r=-1;if(whisper_vad_detect_speech_no_reset(c,fl,512)&&whisper_vad_n_probs(c)==1)r=whisper_vad_probs(c)[0];
    printf("%zu %.4f\n",i/512,r);
  }
}
