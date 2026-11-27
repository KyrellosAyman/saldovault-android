#include "whisper.h"
#include <cstdio>
#include <vector>
#include <string>
int main(int c,char**v){ // rep model lang f32file
  auto cp=whisper_context_default_params();cp.use_gpu=false;cp.flash_attn=true;
  auto*ctx=whisper_init_from_file_with_params(v[1],cp);if(!ctx)return 2;
  FILE*f=fopen(v[3],"rb");std::vector<float>d;float x;while(fread(&x,4,1,f)==1)d.push_back(x);fclose(f);
  auto p=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
  p.language=v[2];p.translate=false;p.no_context=true;p.print_realtime=false;p.print_progress=false;p.print_timestamps=false;p.n_threads=1;p.suppress_blank=true;
  if(whisper_full(ctx,p,d.data(),(int)d.size())!=0)return 3;
  std::string t;for(int i=0;i<whisper_full_n_segments(ctx);i++)t+=whisper_full_get_segment_text(ctx,i);
  printf("%s\n",t.c_str());whisper_free(ctx);return 0;}
