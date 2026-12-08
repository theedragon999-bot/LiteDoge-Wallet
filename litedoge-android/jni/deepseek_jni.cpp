#include <jni.h>

#include "llama.h"

#include <algorithm>
#include <cstdint>
#include <cstdio>
#include <string>
#include <thread>
#include <vector>

#ifdef __ANDROID__
#include <android/log.h>
#define LOG_TAG "DeepSeek"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
#define LOGI(...) std::fprintf(stderr, __VA_ARGS__)
#define LOGE(...) std::fprintf(stderr, __VA_ARGS__)
#endif

namespace {

constexpr int GEN_COMPLETED = 0;
constexpr int GEN_STOPPED = 1;
constexpr int GEN_FAILED = 2;

struct Engine {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    /** Tokens already in the context, so a follow-up keeps the conversation. */
    int n_past = 0;
};

/**
 * Calls back into DeepSeekEngine.TokenSink once per decoded piece on the thread that called
 * nativeGenerate, so no AttachCurrentThread is needed. Returning false stops generation.
 */
struct TokenSink {
    JNIEnv * env = nullptr;
    jobject target = nullptr;
    jmethodID onToken = nullptr;
    bool threw = false;

    bool emit(const char * data, int length) {
        if (threw) {
            return false;
        }
        jbyteArray bytes = env->NewByteArray(length);
        if (bytes == nullptr) {
            threw = env->ExceptionCheck();
            return false;
        }
        env->SetByteArrayRegion(bytes, 0, length, reinterpret_cast<const jbyte *>(data));
        const jboolean keep = env->CallBooleanMethod(target, onToken, bytes);
        env->DeleteLocalRef(bytes);
        if (env->ExceptionCheck()) {
            // Leave the pending exception for the Java caller; stop the loop.
            threw = true;
            return false;
        }
        return keep == JNI_TRUE;
    }
};

void throwJava(JNIEnv * env, const char * type, const std::string & message) {
    jclass clazz = env->FindClass(type);
    if (clazz != nullptr) {
        env->ThrowNew(clazz, message.c_str());
        env->DeleteLocalRef(clazz);
    }
}

std::string toString(JNIEnv * env, jstring value) {
    if (value == nullptr) {
        return std::string();
    }
    const char * chars = env->GetStringUTFChars(value, nullptr);
    std::string out = chars == nullptr ? std::string() : std::string(chars);
    if (chars != nullptr) {
        env->ReleaseStringUTFChars(value, chars);
    }
    return out;
}

Engine * engineOf(jlong handle) {
    return reinterpret_cast<Engine *>(static_cast<intptr_t>(handle));
}

std::vector<llama_token> tokenize(const llama_vocab * vocab, const std::string & text,
                                  bool addSpecial) {
    const int count = -llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                                      nullptr, 0, addSpecial, true);
    if (count <= 0) {
        return std::vector<llama_token>();
    }
    std::vector<llama_token> tokens(static_cast<size_t>(count));
    if (llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()), tokens.data(),
                       count, addSpecial, true) < 0) {
        tokens.clear();
    }
    return tokens;
}

bool initSink(JNIEnv * env, jobject target, TokenSink & sink) {
    if (target == nullptr) {
        throwJava(env, "java/lang/IllegalArgumentException", "A token sink is required.");
        return false;
    }
    sink.env = env;
    sink.target = target;
    jclass sinkClass = env->GetObjectClass(target);
    if (sinkClass == nullptr) {
        return false;
    }
    sink.onToken = env->GetMethodID(sinkClass, "onToken", "([B)Z");
    env->DeleteLocalRef(sinkClass);
    if (sink.onToken == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", "The token sink is not usable.");
        return false;
    }
    return true;
}

/** Shared sampling loop. Returns GEN_COMPLETED, GEN_STOPPED or GEN_FAILED. */
int runGeneration(Engine * engine, const std::vector<llama_token> & promptTokens, int maxNew,
                  float temperature, bool reset, TokenSink & sink) {
    const int contextSize = static_cast<int>(llama_n_ctx(engine->ctx));
    std::vector<llama_token> tokens = promptTokens;
    const int promptLimit = std::max(32, contextSize - maxNew - 8);
    if (static_cast<int>(tokens.size()) > promptLimit) {
        // Keep the end of the prompt: that is where the pasted code or the instruction lives.
        tokens.erase(tokens.begin(),
                     tokens.begin() + (tokens.size() - static_cast<size_t>(promptLimit)));
    }
    if (reset || engine->n_past + static_cast<int>(tokens.size()) + maxNew + 8 > contextSize) {
        llama_memory_clear(llama_get_memory(engine->ctx), true);
        engine->n_past = 0;
    }
    const int startPos = engine->n_past;
    const float temp = temperature > 0.0f ? std::min(static_cast<float>(temperature), 2.0f) : 0.2f;

    llama_sampler_chain_params samplerParams = llama_sampler_chain_default_params();
    samplerParams.no_perf = true;
    llama_sampler * sampler = llama_sampler_chain_init(samplerParams);
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.95f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    llama_batch_ext * batch = llama_batch_ext_init(engine->ctx);
    if (batch == nullptr) {
        llama_sampler_free(sampler);
        return GEN_FAILED;
    }

    bool failed = false;
    for (size_t i = 0; i < tokens.size(); i++) {
        const int index = llama_batch_ext_add_token(batch, 0, tokens[i]);
        if (index < 0) {
            failed = true;
            break;
        }
        llama_pos position = static_cast<llama_pos>(startPos + static_cast<int>(i));
        llama_batch_ext_set_pos(batch, index, &position);
        if (i + 1 == tokens.size()) {
            llama_batch_ext_set_output_logits(batch, index, true);
        }
    }
    if (!failed && llama_process(engine->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
        failed = true;
    }

    bool stopped = false;
    int nPast = startPos + static_cast<int>(tokens.size());
    // A fill-in-the-middle answer ends at this model's end marker, which is not an EOG token.
    const llama_token fimEnd = llama_vocab_fim_mid(engine->vocab);
    for (int i = 0; !failed && !stopped && !sink.threw && i < maxNew; i++) {
        const llama_token token = llama_sampler_sample(sampler, engine->ctx, -1);
        if (llama_vocab_is_eog(engine->vocab, token) || (fimEnd >= 0 && token == fimEnd)) {
            break;
        }

        char piece[256];
        const int length = llama_token_to_piece(engine->vocab, token, piece,
                                                static_cast<int32_t>(sizeof(piece)), 0, true);
        if (length > 0 && !sink.emit(piece, length)) {
            stopped = true;
            break;
        }

        llama_batch_ext_clear(batch);
        const int index = llama_batch_ext_add_token(batch, 0, token);
        if (index < 0) {
            failed = true;
            break;
        }
        llama_pos position = static_cast<llama_pos>(nPast++);
        llama_batch_ext_set_pos(batch, index, &position);
        llama_batch_ext_set_output_logits(batch, index, true);
        if (llama_process(engine->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            failed = true;
        }
    }

    engine->n_past = nPast;
    llama_batch_ext_free(batch);
    llama_sampler_free(sampler);

    if (sink.threw) {
        return GEN_STOPPED;
    }
    if (failed) {
        return GEN_FAILED;
    }
    return stopped ? GEN_STOPPED : GEN_COMPLETED;
}

int clampNewTokens(const Engine * engine, int maxTokens) {
    const int contextSize = static_cast<int>(llama_n_ctx(engine->ctx));
    int maxNew = maxTokens > 0 ? maxTokens : 192;
    if (maxNew > contextSize - 64) {
        maxNew = contextSize - 64;
    }
    return maxNew;
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_info_litedoge_wallet_ai_DeepSeekEngine_nativeLoad(JNIEnv * env, jclass, jstring path, jint threads) {
    const std::string modelPath = toString(env, path);
    if (modelPath.empty()) {
        throwJava(env, "java/lang/IllegalArgumentException", "The model path is empty.");
        return 0;
    }

    int nThreads = threads > 0 ? threads : static_cast<int>(std::thread::hardware_concurrency());
    nThreads = std::max(1, std::min(nThreads, 4));

    llama_backend_init();

    llama_model_params modelParams = llama_model_default_params();
    modelParams.n_gpu_layers = 0;

    llama_model * model = llama_model_load_from_file(modelPath.c_str(), modelParams);
    if (model == nullptr) {
        llama_backend_free();
        throwJava(env, "java/lang/IllegalStateException",
                "Could not load the DeepSeek Coder model at " + modelPath);
        return 0;
    }

    llama_context_params contextParams = llama_context_default_params();
    contextParams.n_ctx = 2048;
    contextParams.n_batch = 2048;
    contextParams.n_ubatch = 512;
    contextParams.n_threads = nThreads;
    contextParams.n_threads_batch = nThreads;
    contextParams.no_perf = true;

    llama_context * ctx = llama_init_from_model(model, contextParams);
    if (ctx == nullptr) {
        llama_model_free(model);
        llama_backend_free();
        throwJava(env, "java/lang/IllegalStateException", "Could not create the llama context.");
        return 0;
    }

    Engine * engine = new Engine();
    engine->model = model;
    engine->ctx = ctx;
    engine->vocab = llama_model_get_vocab(model);
    LOGI("loaded %s with %d threads\n", modelPath.c_str(), nThreads);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(engine));
}

/**
 * Returns true when the model finished on its own (end of turn or the token budget), false when
 * the sink asked to stop. Errors are thrown as Java exceptions.
 */
extern "C" JNIEXPORT jboolean JNICALL
Java_info_litedoge_wallet_ai_DeepSeekEngine_nativeGenerate(JNIEnv * env, jclass, jlong handle,
                                                           jstring prompt, jint maxTokens,
                                                           jboolean reset, jobject sink) {
    Engine * engine = engineOf(handle);
    if (engine == nullptr || engine->ctx == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", "Load the model first.");
        return JNI_FALSE;
    }
    TokenSink sinkState;
    if (!initSink(env, sink, sinkState)) {
        return JNI_FALSE;
    }
    const std::string instruction = toString(env, prompt);
    if (instruction.empty()) {
        throwJava(env, "java/lang/IllegalArgumentException", "Enter a request for the model.");
        return JNI_FALSE;
    }

    std::string text = engine->n_past > 0 ? "\n" : "";
    text += "### Instruction:\n" + instruction + "\n### Response:\n";
    std::vector<llama_token> tokens = tokenize(engine->vocab, text, true);
    if (tokens.empty()) {
        throwJava(env, "java/lang/IllegalStateException", "Could not tokenize the request.");
        return JNI_FALSE;
    }

    const int result = runGeneration(engine, tokens, clampNewTokens(engine, maxTokens), 0.2f,
                                     reset != JNI_FALSE, sinkState);
    if (result == GEN_FAILED) {
        throwJava(env, "java/lang/IllegalStateException", "The model stopped while generating.");
    }
    return result == GEN_COMPLETED ? JNI_TRUE : JNI_FALSE;
}

/**
 * Fill-in-the-middle completion. The vocabulary's FIM tokens are inserted as token ids, because
 * this GGUF's tokenizer does not parse their text spelling back into special tokens.
 */
extern "C" JNIEXPORT jboolean JNICALL
Java_info_litedoge_wallet_ai_DeepSeekEngine_nativeFim(JNIEnv * env, jclass, jlong handle,
                                                      jstring prefix, jint maxTokens,
                                                      jboolean reset, jobject sink) {
    Engine * engine = engineOf(handle);
    if (engine == nullptr || engine->ctx == nullptr) {
        throwJava(env, "java/lang/IllegalStateException", "Load the model first.");
        return JNI_FALSE;
    }
    TokenSink sinkState;
    if (!initSink(env, sink, sinkState)) {
        return JNI_FALSE;
    }
    const std::string before = toString(env, prefix);
    if (before.empty()) {
        throwJava(env, "java/lang/IllegalArgumentException", "Enter the code to complete.");
        return JNI_FALSE;
    }

    const llama_token fimPre = llama_vocab_fim_pre(engine->vocab);
    const llama_token fimMid = llama_vocab_fim_mid(engine->vocab);
    if (fimPre < 0 || fimMid < 0) {
        throwJava(env, "java/lang/IllegalStateException",
                "This model has no fill-in-the-middle tokens.");
        return JNI_FALSE;
    }

    std::vector<llama_token> body = tokenize(engine->vocab, before, false);
    if (body.empty()) {
        throwJava(env, "java/lang/IllegalStateException", "Could not tokenize the code.");
        return JNI_FALSE;
    }
    std::vector<llama_token> tokens;
    tokens.reserve(body.size() + 3);
    const llama_token bos = llama_vocab_bos(engine->vocab);
    if (bos >= 0) {
        tokens.push_back(bos);
    }
    tokens.push_back(fimPre);
    tokens.insert(tokens.end(), body.begin(), body.end());
    tokens.push_back(fimMid);

    const int result = runGeneration(engine, tokens, clampNewTokens(engine, maxTokens), 0.1f,
                                     reset != JNI_FALSE, sinkState);
    if (result == GEN_FAILED) {
        throwJava(env, "java/lang/IllegalStateException", "The model stopped while generating.");
    }
    return result == GEN_COMPLETED ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_info_litedoge_wallet_ai_DeepSeekEngine_nativeReset(JNIEnv *, jclass, jlong handle) {
    Engine * engine = engineOf(handle);
    if (engine == nullptr || engine->ctx == nullptr) {
        return;
    }
    llama_memory_clear(llama_get_memory(engine->ctx), true);
    engine->n_past = 0;
}

extern "C" JNIEXPORT void JNICALL
Java_info_litedoge_wallet_ai_DeepSeekEngine_nativeFree(JNIEnv *, jclass, jlong handle) {
    Engine * engine = engineOf(handle);
    if (engine == nullptr) {
        return;
    }
    if (engine->ctx != nullptr) {
        llama_free(engine->ctx);
    }
    if (engine->model != nullptr) {
        llama_model_free(engine->model);
    }
    delete engine;
    llama_backend_free();
}
