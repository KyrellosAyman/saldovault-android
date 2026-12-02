#include "transcribe.h"

#include <algorithm>
#include <atomic>
#include <cstring>
#include <jni.h>
#include <memory>
#include <vector>

namespace {
struct Recognizer {
    transcribe_session * session = nullptr;
    std::atomic<bool> cancelled{false};

    ~Recognizer() { transcribe_session_free(session); }
};

Recognizer * recognizer(jlong handle) {
    return reinterpret_cast<Recognizer *>(handle);
}

bool should_abort(void * opaque) {
    return static_cast<Recognizer *>(opaque)->cancelled.load(std::memory_order_relaxed);
}
}

extern "C" JNIEXPORT jlong JNICALL Java_com_saldovault_app_speech_SawtNative_open(
    JNIEnv * env, jclass, jstring path, jint threads) {
    if (path == nullptr) {
        return 0;
    }
    try {
        auto engine = std::make_unique<Recognizer>();
        transcribe_model_load_params model{};
        transcribe_model_load_params_init(&model);
        model.backend = TRANSCRIBE_BACKEND_CPU;
        transcribe_session_params options{};
        transcribe_session_params_init(&options);
        options.n_ctx = 256;
        options.n_threads = std::clamp(threads, 1, 4);

        const char * model_path = env->GetStringUTFChars(path, nullptr);
        if (!model_path) {
            return 0;
        }
        const transcribe_status status = transcribe_open(model_path, &model, &options, &engine->session);
        env->ReleaseStringUTFChars(path, model_path);
        if (status != TRANSCRIBE_OK) {
            return 0;
        }
        transcribe_set_abort_callback(engine->session, should_abort, engine.get());
        return reinterpret_cast<jlong>(engine.release());
    } catch (...) {
        return 0;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_com_saldovault_app_speech_SawtNative_decode(
    JNIEnv * env, jclass, jlong handle, jfloatArray pcm, jint offset, jint count, jboolean arabic) {
    auto * engine = recognizer(handle);
    if (!engine || !pcm || offset < 0 || count < 1 || count > 32000 * 16 ||
        offset > env->GetArrayLength(pcm) - count || should_abort(engine)) {
        return nullptr;
    }
    try {
        std::vector<float> audio(count);
        env->GetFloatArrayRegion(pcm, offset, count, audio.data());
        if (env->ExceptionCheck()) {
            return nullptr;
        }
        transcribe_run_params options{};
        transcribe_run_params_init(&options);
        options.language = arabic ? "ar" : "en";
        options.timestamps = TRANSCRIBE_TIMESTAMPS_NONE;
        const transcribe_status status = transcribe_run(engine->session, audio.data(), count, &options);
        std::fill(audio.begin(), audio.end(), 0.0f);
        if (status != TRANSCRIBE_OK || should_abort(engine)) {
            return nullptr;
        }
        const char * text = transcribe_full_text(engine->session);
        const jsize bytes = text ? static_cast<jsize>(std::strlen(text)) : 0;
        jbyteArray encoded = env->NewByteArray(bytes);
        if (encoded && bytes) {
            env->SetByteArrayRegion(encoded, 0, bytes, reinterpret_cast<const jbyte *>(text));
        }
        return encoded;
    } catch (...) {
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_saldovault_app_speech_SawtNative_cancel(
    JNIEnv *, jclass, jlong handle) {
    if (auto * engine = recognizer(handle)) {
        engine->cancelled.store(true, std::memory_order_relaxed);
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_saldovault_app_speech_SawtNative_close(
    JNIEnv *, jclass, jlong handle) {
    delete recognizer(handle);
}
