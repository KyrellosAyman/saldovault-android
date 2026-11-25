#include <jni.h>
#include <string>
#include <vector>
#include <mutex>
#include <atomic>
#include <memory>
#include <unordered_map>
#include <cmath>
#include <android/log.h>
#include <android/asset_manager_jni.h>
#include <algorithm>
#include <climits>
#include <cstring>
#include "whisper.h"

static void configure_logging() {
    static std::once_flag configured;
    std::call_once(configured, [] {
        whisper_log_set([](enum ggml_log_level level,const char * text,void *) {
            if(level==GGML_LOG_LEVEL_WARN||level==GGML_LOG_LEVEL_ERROR)
                __android_log_write(level==GGML_LOG_LEVEL_ERROR?ANDROID_LOG_ERROR:ANDROID_LOG_WARN,"SaldoVaultSpeech",text);
            else if(level==GGML_LOG_LEVEL_INFO&&(std::strncmp(text,"whisper_backend_init_gpu:",sizeof("whisper_backend_init_gpu:")-1)==0||std::strncmp(text,"ggml_backend_vk_graph_compute:",sizeof("ggml_backend_vk_graph_compute:")-1)==0))
                __android_log_write(ANDROID_LOG_INFO,"SaldoVaultSpeech",text);
        },nullptr);
    });
}

struct SpeechEngine {
    explicit SpeechEngine(whisper_context * value):ctx(value) {}
    ~SpeechEngine(){if(ctx)whisper_free(ctx);}
    whisper_context *ctx;
    std::atomic<bool> cancelled{false};
    std::mutex inference;
};
static std::mutex engines_mutex;
static std::unordered_map<jlong,std::shared_ptr<SpeechEngine>> engines;
static std::atomic<jlong> next_engine{1};
static std::shared_ptr<SpeechEngine> engine(jlong handle) {
    std::lock_guard<std::mutex> lock(engines_mutex);
    const auto found=engines.find(handle);return found==engines.end()?nullptr:found->second;
}
static jlong own_context(whisper_context *ctx) {
    if(!ctx)return 0;
    try {
        auto owner=std::make_shared<SpeechEngine>(ctx);ctx=nullptr;
        const jlong handle=next_engine.fetch_add(1);
        std::lock_guard<std::mutex> lock(engines_mutex);engines.emplace(handle,std::move(owner));return handle;
    }catch(...){if(ctx)whisper_free(ctx);return 0;}
}

extern "C" JNIEXPORT jlong JNICALL Java_com_saldovault_app_speech_WhisperNative_open(JNIEnv *env,jobject,jstring path) {
    if(!path)return 0;
    configure_logging();
    const char *p=env->GetStringUTFChars(path,nullptr);
    if(!p)return 0;
    whisper_context *ctx=nullptr;
    try {
        // CPU backend chosen explicitly at context creation. On a Test Lab Adreno driver (0762.39) the
        // Vulkan path logged a shader-link failure, then a later detect call never returned; cause unproven.
        auto params=whisper_context_default_params();params.use_gpu=false;params.flash_attn=true;
        ctx=whisper_init_from_file_with_params(p,params);
    }catch(...){ctx=nullptr;}
    env->ReleaseStringUTFChars(path,p);
    return own_context(ctx);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_saldovault_app_speech_WhisperNative_openAsset(JNIEnv *env,jobject,jobject assets,jstring name) {
    if(!assets||!name)return 0;
    auto *manager=AAssetManager_fromJava(env,assets);if(!manager)return 0;
    const char *path=env->GetStringUTFChars(name,nullptr);if(!path)return 0;
    configure_logging();whisper_context *ctx=nullptr;
    try {
        // CPU backend chosen explicitly (see open); a failed load is retried once on the same CPU params.
        auto params=whisper_context_default_params();params.use_gpu=false;params.flash_attn=true;
        for(int attempt=0;attempt<2&&!ctx;attempt++) {
            std::unique_ptr<AAsset,decltype(&AAsset_close)> asset(AAssetManager_open(manager,path,AASSET_MODE_RANDOM),AAsset_close);
            if(!asset)break;
            whisper_model_loader loader{};loader.context=asset.get();
            loader.read=[](void *data,void *out,size_t count)->size_t {
                const int n=AAsset_read(static_cast<AAsset*>(data),out,std::min(count,static_cast<size_t>(INT_MAX)));
                return n>0?static_cast<size_t>(n):0;
            };
            loader.eof=[](void *data){return AAsset_getRemainingLength64(static_cast<AAsset*>(data))==0;};
            loader.close=[](void *){}; // The owning asset closes after each load attempt.
            ctx=whisper_init_with_params(&loader,params);
        }
    }catch(...){ctx=nullptr;}
    env->ReleaseStringUTFChars(name,path);return own_context(ctx);
}

extern "C" JNIEXPORT jlong JNICALL Java_com_saldovault_app_speech_WhisperNative_vadOpen(JNIEnv *env,jobject,jstring path) {
    if(!path)return 0;
    configure_logging();
    const char *p=env->GetStringUTFChars(path,nullptr);if(!p)return 0;
    whisper_vad_context *ctx=nullptr;
    try { auto params=whisper_vad_default_context_params();params.use_gpu=false;params.n_threads=1;ctx=whisper_vad_init_from_file_with_params(p,params);if(ctx)whisper_vad_reset_state(ctx); }catch(...){ctx=nullptr;} // init leaves the LSTM h/c state buffer uninitialised (posix_memalign, no clear); reset gives a deterministic clean state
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
    std::shared_ptr<SpeechEngine> owner;
    { std::lock_guard<std::mutex> lock(engines_mutex);auto found=engines.find(handle);if(found==engines.end())return;owner=std::move(found->second);engines.erase(found); }
    owner->cancelled.store(true);
}
extern "C" JNIEXPORT void JNICALL Java_com_saldovault_app_speech_WhisperNative_cancel(JNIEnv *,jobject,jlong handle) {
    auto owner=engine(handle);if(owner)owner->cancelled.store(true);
}
extern "C" JNIEXPORT jbyteArray JNICALL Java_com_saldovault_app_speech_WhisperNative_transcribeIn(JNIEnv *env,jobject,jlong handle,jfloatArray samples,jint threads,jstring language) {
    auto owner=engine(handle);if(!owner||!samples||owner->cancelled.load())return nullptr;
    // null language keeps the previous automatic detection; a code must be a language Whisper knows.
    std::string chosen="auto";
    if(language) {
        const char *c=env->GetStringUTFChars(language,nullptr);if(!c)return nullptr;
        std::string v(c);env->ReleaseStringUTFChars(language,c);
        if(v.size()<2||v.size()>3||whisper_lang_id(v.c_str())<0)return nullptr;
        chosen=v;
    }
    std::lock_guard<std::mutex> lock(owner->inference);if(owner->cancelled.load())return nullptr;
    auto *ctx=owner->ctx;
    auto params=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language=chosen.c_str();params.translate=false;params.no_context=true;
    params.print_realtime=false;params.print_progress=false;params.print_timestamps=false;
    params.abort_callback=[](void *data){return static_cast<SpeechEngine*>(data)->cancelled.load();};
    params.abort_callback_user_data=owner.get();
    params.n_threads=threads<1?1:(threads>8?8:threads);params.suppress_blank=true;
    const auto length=env->GetArrayLength(samples);if(length<=0||length>16000*120)return nullptr;jfloat *data=env->GetFloatArrayElements(samples,nullptr);
    if(!data)return nullptr;
    for(jsize i=0;i<length;i++)if(!std::isfinite(data[i])){env->ReleaseFloatArrayElements(samples,data,JNI_ABORT);return nullptr;}
    int status=-1;
    try { status=whisper_full(ctx,params,data,length); }catch(...){status=-1;}
    env->ReleaseFloatArrayElements(samples,data,JNI_ABORT);
    if(status!=0||owner->cancelled.load())return nullptr;
    std::string text;for(int i=0;i<whisper_full_n_segments(ctx);i++)text+=whisper_full_get_segment_text(ctx,i);
    auto output=env->NewByteArray(static_cast<jsize>(text.size()));if(!output)return nullptr;env->SetByteArrayRegion(output,0,static_cast<jsize>(text.size()),reinterpret_cast<const jbyte*>(text.data()));return output;
}

// Probability Whisper assigns each requested language for this window, in the order requested.
// Null on cancel, bad input or failure. Does not choose a language; the caller applies its routing policy.
extern "C" JNIEXPORT jfloatArray JNICALL Java_com_saldovault_app_speech_WhisperNative_detectLanguageAmong(JNIEnv *env,jobject,jlong handle,jfloatArray samples,jint threads,jobjectArray allowed) {
    auto owner=engine(handle);if(!owner||!samples||!allowed||owner->cancelled.load())return nullptr;
    const jsize count=env->GetArrayLength(allowed);if(count<1||count>8)return nullptr;
    std::vector<int> ids;
    for(jsize i=0;i<count;i++) {
        auto item=static_cast<jstring>(env->GetObjectArrayElement(allowed,i));if(!item)return nullptr;
        const char *c=env->GetStringUTFChars(item,nullptr);
        if(!c){env->DeleteLocalRef(item);return nullptr;}
        std::string v(c);env->ReleaseStringUTFChars(item,c);env->DeleteLocalRef(item);
        const int id=(v.size()>=2&&v.size()<=3)?whisper_lang_id(v.c_str()):-1;if(id<0)return nullptr;
        ids.push_back(id);
    }
    std::lock_guard<std::mutex> lock(owner->inference);if(owner->cancelled.load())return nullptr;
    const auto length=env->GetArrayLength(samples);if(length<=0||length>16000*120)return nullptr;
    jfloat *data=env->GetFloatArrayElements(samples,nullptr);if(!data)return nullptr;
    for(jsize i=0;i<length;i++)if(!std::isfinite(data[i])){env->ReleaseFloatArrayElements(samples,data,JNI_ABORT);return nullptr;}
    std::vector<float> probs(static_cast<size_t>(whisper_lang_max_id()+1),0.0f);
    int status=-1;
    try {
        status=whisper_pcm_to_mel(owner->ctx,data,length,threads<1?1:(threads>8?8:threads));
        if(status==0&&!owner->cancelled.load())status=whisper_lang_auto_detect(owner->ctx,0,threads<1?1:(threads>8?8:threads),probs.data())<0?-1:0;
    }catch(...){status=-1;}
    env->ReleaseFloatArrayElements(samples,data,JNI_ABORT);
    if(status!=0||owner->cancelled.load())return nullptr;
    std::vector<float> out;for(int id:ids)out.push_back(probs[static_cast<size_t>(id)]);
    auto result=env->NewFloatArray(static_cast<jsize>(out.size()));if(!result)return nullptr;
    env->SetFloatArrayRegion(result,0,static_cast<jsize>(out.size()),out.data());return result;
}

extern "C" JNIEXPORT jstring JNICALL Java_com_saldovault_app_speech_WhisperNative_detectLanguage(JNIEnv *env,jobject,jlong handle,jfloatArray samples,jint threads) {
    auto owner=engine(handle);if(!owner||!samples||owner->cancelled.load())return nullptr;
    std::lock_guard<std::mutex> lock(owner->inference);if(owner->cancelled.load())return nullptr;
    auto params=whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.language="auto";params.detect_language=true;params.translate=false;params.no_context=true;
    params.print_realtime=false;params.print_progress=false;params.print_timestamps=false;
    params.abort_callback=[](void *data){return static_cast<SpeechEngine*>(data)->cancelled.load();};
    params.abort_callback_user_data=owner.get();params.n_threads=threads<1?1:(threads>8?8:threads);
    const auto length=env->GetArrayLength(samples);if(length<=0||length>16000*120)return nullptr;
    jfloat *data=env->GetFloatArrayElements(samples,nullptr);if(!data)return nullptr;
    for(jsize i=0;i<length;i++)if(!std::isfinite(data[i])){env->ReleaseFloatArrayElements(samples,data,JNI_ABORT);return nullptr;}
    int status=-1;
    try { status=whisper_full(owner->ctx,params,data,length); }catch(...){status=-1;}
    env->ReleaseFloatArrayElements(samples,data,JNI_ABORT);
    if(status!=0||owner->cancelled.load())return nullptr;
    const auto *language=whisper_lang_str(whisper_full_lang_id(owner->ctx));
    return language?env->NewStringUTF(language):nullptr;
}
