#include <jni.h>
#include <string>
#include <mutex>
#include <android/log.h>
#include "whisper.h"

static void configure_logging() {
    static std::once_flag configured;
    std::call_once(configured, [] {
        whisper_log_set([](enum ggml_log_level level,const char * text,void *) {
            if(level==GGML_LOG_LEVEL_WARN||level==GGML_LOG_LEVEL_ERROR)
                __android_log_write(level==GGML_LOG_LEVEL_ERROR?ANDROID_LOG_ERROR:ANDROID_LOG_WARN,"SaldoVaultSpeech",text);
        },nullptr);
    });
}

extern "C" JNIEXPORT jlong JNICALL Java_com_saldovault_app_speech_WhisperNative_open(JNIEnv *env,jobject,jstring path) {
    if(!path)return 0;
    configure_logging();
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

extern "C" JNIEXPORT jlong JNICALL Java_com_saldovault_app_speech_WhisperNative_vadOpen(JNIEnv *env,jobject,jstring path) {
    if(!path)return 0;
    configure_logging();
    const char *p=env->GetStringUTFChars(path,nullptr);if(!p)return 0;
    whisper_vad_context *ctx=nullptr;
    try { auto params=whisper_vad_default_context_params();params.use_gpu=false;params.n_threads=1;ctx=whisper_vad_init_from_file_with_params(p,params); }catch(...){ctx=nullptr;}
    env->ReleaseStringUTFChars(path,p);return reinterpret_cast<jlong>(ctx);
}
extern "C" JNIEXPORT jfloat JNICALL Java_com_saldovault_app_speech_WhisperNative_speechProbability(JNIEnv *env,jobject,jlong handle,jfloatArray frame) {
    auto *ctx=reinterpret_cast<whisper_vad_context*>(handle);
    if(!ctx||!frame||env->GetArrayLength(frame)!=512)return -1.0f;
    jfloat *data=env->GetFloatArrayElements(frame,nullptr);if(!data)return -1.0f;
    float result=-1.0f;
    try { if(whisper_vad_detect_speech_no_reset(ctx,data,512)&&whisper_vad_n_probs(ctx)==1)result=whisper_vad_probs(ctx)[0]; }catch(...){result=-1.0f;}
    env->ReleaseFloatArrayElements(frame,data,JNI_ABORT);return result;
}
extern "C" JNIEXPORT void JNICALL Java_com_saldovault_app_speech_WhisperNative_vadClose(JNIEnv *,jobject,jlong handle) {
    if(handle)whisper_vad_free(reinterpret_cast<whisper_vad_context*>(handle));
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
