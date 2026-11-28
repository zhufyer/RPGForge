#include <jni.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <android/log.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "RPGForgeEasyRPG", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "RPGForgeEasyRPG", __VA_ARGS__)

namespace {
    void* g_easyRpgHandle = nullptr;
    using SetSwitchFn = void (*)(int, bool);
    using SetVarFn = void (*)(int, int);
    using SetGoldFn = void (*)(int);
    using SetSpeedFn = void (*)(float);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_rpgforge_app_engine_easyrpg_EasyRpgNativeBridge_nativeIsCoreAvailable(
        JNIEnv* env, jobject /* thiz */) {
    if (g_easyRpgHandle != nullptr) return JNI_TRUE;
    g_easyRpgHandle = dlopen("libeasyrpg.so", RTLD_LAZY);
    if (g_easyRpgHandle != nullptr) {
        LOGI("libeasyrpg.so loaded successfully.");
        return JNI_TRUE;
    }
    LOGE("libeasyrpg.so not bundled yet: %s", dlerror());
    return JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_easyrpg_EasyRpgNativeBridge_nativeSetSwitch(
        JNIEnv* env, jobject /* thiz */, jint switchId, jboolean value) {
    if (!g_easyRpgHandle) return;
    auto fn = reinterpret_cast<SetSwitchFn>(dlsym(g_easyRpgHandle, "rpgforge_easyrpg_set_switch"));
    if (fn) fn(switchId, value == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_easyrpg_EasyRpgNativeBridge_nativeSetVariable(
        JNIEnv* env, jobject /* thiz */, jint varId, jint value) {
    if (!g_easyRpgHandle) return;
    auto fn = reinterpret_cast<SetVarFn>(dlsym(g_easyRpgHandle, "rpgforge_easyrpg_set_var"));
    if (fn) fn(varId, value);
}

extern "C" JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_easyrpg_EasyRpgNativeBridge_nativeSetGold(
        JNIEnv* env, jobject /* thiz */, jint gold) {
    if (!g_easyRpgHandle) return;
    auto fn = reinterpret_cast<SetGoldFn>(dlsym(g_easyRpgHandle, "rpgforge_easyrpg_set_gold"));
    if (fn) fn(gold);
}

extern "C" JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_easyrpg_EasyRpgNativeBridge_nativeSetSpeed(
        JNIEnv* env, jobject /* thiz */, jfloat speed) {
    if (!g_easyRpgHandle) return;
    auto fn = reinterpret_cast<SetSpeedFn>(dlsym(g_easyRpgHandle, "rpgforge_easyrpg_set_speed"));
    if (fn) fn(speed);
}
