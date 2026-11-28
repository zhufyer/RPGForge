#include <jni.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <string>
#include <android/log.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "RPGForgeRGSS", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "RPGForgeRGSS", __VA_ARGS__)

namespace {
    void* g_mkxpHandle = nullptr;
    using MkxpMainFn = int (*)(int, char**);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_rpgforge_app_engine_rgss_RgssNativeBridge_nativeIsCoreAvailable(
        JNIEnv* env, jobject /* thiz */) {
    if (g_mkxpHandle != nullptr) return JNI_TRUE;
    g_mkxpHandle = dlopen("libmkxpz.so", RTLD_LAZY);
    if (g_mkxpHandle != nullptr) {
        LOGI("libmkxpz.so loaded successfully.");
        return JNI_TRUE;
    }
    LOGE("libmkxpz.so not bundled yet: %s", dlerror());
    return JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_rgss_RgssNativeBridge_nativeLaunchGame(
        JNIEnv* env,
        jobject /* thiz */,
        jstring gameDir,
        jstring saveDir,
        jstring preloadScriptPath,
        jint ipcPort) {
    const char* cGameDir = env->GetStringUTFChars(gameDir, nullptr);
    const char* cSaveDir = env->GetStringUTFChars(saveDir, nullptr);
    const char* cPreload = env->GetStringUTFChars(preloadScriptPath, nullptr);

    setenv("RPGFORGE_GAME_DIR", cGameDir, 1);
    setenv("YAMI_DATA_DIR", cSaveDir, 1);
    setenv("RPGFORGE_PRELOAD_RB", cPreload, 1);
    setenv("RPGFORGE_IPC_PORT", std::to_string(ipcPort).c_str(), 1);

    int rc = -1;
    if (g_mkxpHandle == nullptr) {
        g_mkxpHandle = dlopen("libmkxpz.so", RTLD_LAZY);
    }
    if (g_mkxpHandle != nullptr) {
        auto mainFn = reinterpret_cast<MkxpMainFn>(dlsym(g_mkxpHandle, "SDL_main"));
        if (mainFn != nullptr) {
            char arg0[] = "mkxp-z";
            char* argv[] = { arg0, nullptr };
            rc = mainFn(1, argv);
        } else {
            LOGE("SDL_main symbol not found in libmkxpz.so");
            rc = -2;
        }
    }

    env->ReleaseStringUTFChars(gameDir, cGameDir);
    env->ReleaseStringUTFChars(saveDir, cSaveDir);
    env->ReleaseStringUTFChars(preloadScriptPath, cPreload);
    return rc;
}
