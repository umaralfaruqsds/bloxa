// BLOXA JNI bridge — the ONLY platform glue for the C++ core (documented in docs/ARCHITECTURE.md#android).
//
// Java -> C++ : com.bloxa.android.NativeBridge.init(url, key, dataDir) / call(op, argsJson)
// C++ -> Java : com.bloxa.android.platform.PlatformHttp.send(...)   (socket + TLS via HttpURLConnection)
//               com.bloxa.android.platform.SecureStore.load/save/clear (Android Keystore AES-GCM)
//
// Everything else — auth, token refresh, request building, retries, JSON, error mapping, caching, business
// rules, avatar rendering — runs in C++ (android/native).
#include <jni.h>
#include <android/log.h>

#include <memory>
#include <mutex>
#include <string>

#include "core/authentication/auth_service.hpp"
#include "core/networking/http.hpp"
#include "features/app/app_facade.hpp"

#define LOG_TAG "bloxa-native"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

JavaVM* g_vm = nullptr;
jclass g_http_class = nullptr;      // com/bloxa/android/platform/PlatformHttp
jmethodID g_http_send = nullptr;    // static HttpResult send(String, String, String[], byte[])
jclass g_result_class = nullptr;    // com/bloxa/android/platform/PlatformHttp$HttpResult
jfieldID g_res_status = nullptr, g_res_transport = nullptr, g_res_headers = nullptr, g_res_body = nullptr;
jclass g_store_class = nullptr;     // com/bloxa/android/platform/SecureStore
jmethodID g_store_load = nullptr, g_store_save = nullptr, g_store_clear = nullptr;

std::mutex g_app_mutex;
std::unique_ptr<bloxa::app::App> g_app;

/** Attaches the calling native thread if needed (services may run on any thread). */
class Env {
public:
    Env() {
        if (g_vm->GetEnv(reinterpret_cast<void**>(&env_), JNI_VERSION_1_6) == JNI_EDETACHED) {
            g_vm->AttachCurrentThread(&env_, nullptr);
            attached_ = true;
        }
    }
    ~Env() { if (attached_) g_vm->DetachCurrentThread(); }
    JNIEnv* operator->() const { return env_; }
    JNIEnv* get() const { return env_; }
private:
    JNIEnv* env_ = nullptr;
    bool attached_ = false;
};

std::string to_std(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    env->ReleaseStringUTFChars(s, c);
    return out;
}

// Strings below are ASCII-only (methods, URLs, header names/values). JSON and bodies cross the bridge as
// byte[] so 4-byte UTF-8 (emoji in display names, etc.) is never mangled by JNI "modified UTF-8".
jstring to_j(JNIEnv* env, const std::string& s) { return env->NewStringUTF(s.c_str()); }

std::string from_bytes(JNIEnv* env, jbyteArray a) {
    if (!a) return {};
    const jsize n = env->GetArrayLength(a);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(out.data()));
    return out;
}

jbyteArray to_bytes(JNIEnv* env, const std::string& s) {
    jbyteArray a = env->NewByteArray(static_cast<jsize>(s.size()));
    env->SetByteArrayRegion(a, 0, static_cast<jsize>(s.size()), reinterpret_cast<const jbyte*>(s.data()));
    return a;
}

bool clear_exception(JNIEnv* env) {
    if (env->ExceptionCheck()) {
        env->ExceptionDescribe();
        env->ExceptionClear();
        return true;
    }
    return false;
}

class JniHttpTransport : public bloxa::HttpTransport {
public:
    bloxa::HttpResponse send(const bloxa::HttpRequest& req) override {
        Env env;
        bloxa::HttpResponse out;
        jclass string_class = env->FindClass("java/lang/String");
        jobjectArray headers = env->NewObjectArray(static_cast<jsize>(req.headers.size() * 2), string_class, nullptr);
        jsize i = 0;
        for (const auto& [k, v] : req.headers) {
            env->SetObjectArrayElement(headers, i++, to_j(env.get(), k));
            env->SetObjectArrayElement(headers, i++, to_j(env.get(), v));
        }
        jbyteArray body = nullptr;
        if (req.body) {
            body = env->NewByteArray(static_cast<jsize>(req.body->size()));
            env->SetByteArrayRegion(body, 0, static_cast<jsize>(req.body->size()), reinterpret_cast<const jbyte*>(req.body->data()));
        }
        jobject result = env->CallStaticObjectMethod(g_http_class, g_http_send, to_j(env.get(), req.method), to_j(env.get(), req.url), headers, body);
        if (clear_exception(env.get()) || !result) {
            out.transport_error = true;
            return out;
        }
        out.status = env->GetIntField(result, g_res_status);
        out.transport_error = env->GetBooleanField(result, g_res_transport) == JNI_TRUE;
        auto hdrs = static_cast<jobjectArray>(env->GetObjectField(result, g_res_headers));
        if (hdrs) {
            const jsize n = env->GetArrayLength(hdrs);
            for (jsize k = 0; k + 1 < n; k += 2) {
                auto name = static_cast<jstring>(env->GetObjectArrayElement(hdrs, k));
                auto value = static_cast<jstring>(env->GetObjectArrayElement(hdrs, k + 1));
                out.headers[to_std(env.get(), name)] = to_std(env.get(), value);  // Java side lower-cases names
            }
        }
        auto b = static_cast<jbyteArray>(env->GetObjectField(result, g_res_body));
        if (b) out.body = from_bytes(env.get(), b);
        return out;
    }
};

class KeystoreSessionStore : public bloxa::SessionStore {
public:
    std::optional<std::string> load() override {
        Env env;
        auto s = static_cast<jbyteArray>(env->CallStaticObjectMethod(g_store_class, g_store_load));
        if (clear_exception(env.get()) || !s) return std::nullopt;
        return from_bytes(env.get(), s);
    }
    void save(const std::string& v) override {
        Env env;
        env->CallStaticVoidMethod(g_store_class, g_store_save, to_bytes(env.get(), v));
        clear_exception(env.get());
    }
    void clear() override {
        Env env;
        env->CallStaticVoidMethod(g_store_class, g_store_clear);
        clear_exception(env.get());
    }
};

jclass global_class(JNIEnv* env, const char* name) {
    jclass local = env->FindClass(name);
    if (!local) return nullptr;
    auto global = static_cast<jclass>(env->NewGlobalRef(local));
    env->DeleteLocalRef(local);
    return global;
}

}  // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    JNIEnv* env = nullptr;
    if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    // Resolve classes here: FindClass from native-created threads cannot see app classes.
    g_http_class = global_class(env, "com/bloxa/android/platform/PlatformHttp");
    g_result_class = global_class(env, "com/bloxa/android/platform/PlatformHttp$HttpResult");
    g_store_class = global_class(env, "com/bloxa/android/platform/SecureStore");
    if (!g_http_class || !g_result_class || !g_store_class) { LOGE("platform classes missing"); return JNI_ERR; }
    g_http_send = env->GetStaticMethodID(g_http_class, "send",
        "(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;[B)Lcom/bloxa/android/platform/PlatformHttp$HttpResult;");
    g_res_status = env->GetFieldID(g_result_class, "status", "I");
    g_res_transport = env->GetFieldID(g_result_class, "transportError", "Z");
    g_res_headers = env->GetFieldID(g_result_class, "headers", "[Ljava/lang/String;");
    g_res_body = env->GetFieldID(g_result_class, "body", "[B");
    g_store_load = env->GetStaticMethodID(g_store_class, "load", "()[B");
    g_store_save = env->GetStaticMethodID(g_store_class, "save", "([B)V");
    g_store_clear = env->GetStaticMethodID(g_store_class, "clear", "()V");
    if (clear_exception(env)) return JNI_ERR;
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_bloxa_android_NativeBridge_init(JNIEnv* env, jclass, jstring url, jstring key, jstring data_dir) {
    try {
        std::lock_guard<std::mutex> lock(g_app_mutex);
        bloxa::Config cfg{to_std(env, url), to_std(env, key)};
        g_app = std::make_unique<bloxa::app::App>(cfg, std::make_shared<JniHttpTransport>(),
                                                  std::make_shared<KeystoreSessionStore>(), to_std(env, data_dir));
        return to_j(env, R"({"ok":true,"data":true})");
    } catch (const std::exception& e) {
        LOGE("init failed: %s", e.what());
        nlohmann::json err{{"ok", false}, {"error", {{"code", "VALIDATION_FAILED"}, {"message", e.what()}}}};
        return to_j(env, err.dump());
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_bloxa_android_NativeBridge_call(JNIEnv* env, jclass, jstring op, jbyteArray args) {
    bloxa::app::App* app;
    {
        std::lock_guard<std::mutex> lock(g_app_mutex);
        app = g_app.get();
    }
    if (!app) return to_bytes(env, R"({"ok":false,"error":{"code":"UNKNOWN","message":"BLOXA is not initialized."}})");
    return to_bytes(env, app->dispatch(to_std(env, op), from_bytes(env, args)));  // dispatch never throws
}
