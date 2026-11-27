#include "whisper.h"
#include <cstdio>
#include <vector>
int main(int c,char**v){ // probe model f32 : prints ar en (in ALLOWED order) via same calls as detectLanguageAmong, 1 thread
  auto cp=whisper_context_default_params();cp.use_gpu=false;cp.flash_attn=true;
  auto*ctx=whisper_init_from_file_with_params(v[1],cp);if(!ctx)return 2;
  FILE*f=fopen(v[2],"rb");std::vector<float>d;float x;while(fread(&x,4,1,f)==1)d.push_back(x);fclose(f);
  std::vector<float> probs(whisper_lang_max_id()+1,0.f);
  if(whisper_pcm_to_mel(ctx,d.data(),(int)d.size(),1)!=0)return 3;
  if(whisper_lang_auto_detect(ctx,0,1,probs.data())<0)return 4;
  printf("%.9g %.9g\n",probs[whisper_lang_id("ar")],probs[whisper_lang_id("en")]);whisper_free(ctx);return 0;}
