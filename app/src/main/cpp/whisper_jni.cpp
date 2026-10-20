#include <jni.h>
#include <string>
#include "whisper.h"

extern "C" JNIEXPORT jlong JNICALL Java_com_saldovault_app_speech_WhisperNative_open(JNIEnv *env,jobject,jstring path) {
    if(!path)return 0;
    const char *p=env->GetStringUTFChars(path,nullptr);
    if(!p)return 0;
    whisper_context *ctx=nullptr;
    try {
        auto params=whisper_context_default_params();params.use_gpu=true;params.flash_attn=true;
        ctx=whisper_init_from_file_with_params(p,params);
        if(!ctx){params.use_gpu=false;params.flash_attn=false;ctx=whisper_init_from_file_with_params(p,params);}
    }catch(...){ctx=nullptr;}
    env->ReleaseStringUTFChars(path,p);
    return reinterpret_cast<jlong>(ctx);
}
extern "C" JNIEXPORT void JNICALL Java_com_saldovault_app_speech_WhisperNative_close(JNIEnv *,jobject,jlong handle) {
    if(handle)whisper_free(reinterpret_cast<whisper_context*>(handle));
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_saldovault_app_speech_WhisperNative_transcribe(JNIEnv *env,jobject,jlong handle,jfloatArray samples,jint threads) {
    auto *ctx=reinterpret_cast<whisper_context*>(handle);if(!ctx||!samples)return nullptr;
    auto params=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language="auto";params.translate=false;params.no_context=true;
    params.print_realtime=false;params.print_progress=false;params.print_timestamps=false;
    params.n_threads=threads<1?1:(threads>8?8:threads);params.suppress_blank=true;
    const auto length=env->GetArrayLength(samples);jfloat *data=env->GetFloatArrayElements(samples,nullptr);
    if(!data)return nullptr;
    int status=-1;
    try { status=whisper_full(ctx,params,data,length); }catch(...){status=-1;}
    env->ReleaseFloatArrayElements(samples,data,JNI_ABORT);
    if(status!=0)return nullptr;
    std::string text;for(int i=0;i<whisper_full_n_segments(ctx);i++)text+=whisper_full_get_segment_text(ctx,i);
    auto output=env->NewByteArray(static_cast<jsize>(text.size()));env->SetByteArrayRegion(output,0,static_cast<jsize>(text.size()),reinterpret_cast<const jbyte*>(text.data()));return output;
}
