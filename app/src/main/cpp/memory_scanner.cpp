#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cmath>
#include <string>
#include <vector>
#include <mutex>
#include <sstream>
#include <fstream>
#include <algorithm>
#include <android/log.h>

#define GG_TAG "RPGForgeMemScan"
#define GG_LOGI(...) __android_log_print(ANDROID_LOG_INFO, GG_TAG, __VA_ARGS__)

namespace {

// GameGuardian-style value types
enum ValType : int {
    TYPE_DWORD = 0,  // int32
    TYPE_QWORD = 1,  // int64
    TYPE_FLOAT = 2,  // float32
    TYPE_DOUBLE = 3  // float64
};

// GameGuardian-style comparison conditions
enum CondType : int {
    COND_EXACT = 0,
    COND_CHANGED = 1,
    COND_UNCHANGED = 2,
    COND_INCREASED = 3,
    COND_DECREASED = 4,
    COND_FUZZY = 5
};

struct MemRegion {
    uintptr_t start;
    uintptr_t end;
};

struct ScanMatch {
    uintptr_t addr;
    double lastVal;
};

struct FrozenEntry {
    uintptr_t addr;
    int type;
    double targetVal;
    std::string label;
};

std::mutex g_mutex;
std::vector<ScanMatch> g_matches;
std::vector<FrozenEntry> g_frozen;
int g_scanType = TYPE_DWORD;
constexpr size_t MAX_MATCHES = 180000;
constexpr size_t MAX_REGION_BYTES = 32 * 1024 * 1024; // 32MB safety cap per segment

std::vector<MemRegion> collectWritableHeapRegions() {
    std::vector<MemRegion> out;
    std::ifstream maps("/proc/self/maps");
    if (!maps.is_open()) return out;

    std::string line;
    while (std::getline(maps, line)) {
        // Parse: start-end perms offset dev inode pathname
        unsigned long long startVal = 0, endVal = 0;
        char perms[8] = {0};
        if (sscanf(line.c_str(), "%llx-%llx %7s", &startVal, &endVal, perms) != 3) continue;
        uintptr_t start = static_cast<uintptr_t>(startVal);
        uintptr_t end = static_cast<uintptr_t>(endVal);
        // Require rw-p (readable, writable, private)
        if (perms[0] != 'r' || perms[1] != 'w' || perms[3] != 'p') continue;
        size_t sz = end - start;
        if (sz < 4096 || sz > MAX_REGION_BYTES) continue;

        // Focus on anonymous heap, scudo/jemalloc, python/dalvik allocations; skip stack/vdso/ashmem/dev
        if (line.find("[stack") != std::string::npos) continue;
        if (line.find("[vvar") != std::string::npos || line.find("[vdso") != std::string::npos) continue;
        if (line.find("/dev/") != std::string::npos) continue;
        if (line.find(".dex") != std::string::npos || line.find(".odex") != std::string::npos) continue;
        if (line.find(".apk") != std::string::npos || line.find(".ttf") != std::string::npos) continue;

        out.push_back({start, end});
    }
    return out;
}

bool readValueAt(int fd, uintptr_t addr, int type, double& outVal) {
    uint8_t buf[8] = {0};
    size_t sz = (type == TYPE_QWORD || type == TYPE_DOUBLE) ? 8 : 4;
    if (pread(fd, buf, sz, static_cast<off_t>(addr)) != static_cast<ssize_t>(sz)) return false;

    switch (type) {
        case TYPE_DWORD: {
            int32_t v = 0;
            memcpy(&v, buf, 4);
            outVal = static_cast<double>(v);
            return true;
        }
        case TYPE_QWORD: {
            int64_t v = 0;
            memcpy(&v, buf, 8);
            outVal = static_cast<double>(v);
            return true;
        }
        case TYPE_FLOAT: {
            float v = 0.0f;
            memcpy(&v, buf, 4);
            if (!std::isfinite(v)) return false;
            outVal = static_cast<double>(v);
            return true;
        }
        case TYPE_DOUBLE: {
            double v = 0.0;
            memcpy(&v, buf, 8);
            if (!std::isfinite(v)) return false;
            outVal = v;
            return true;
        }
    }
    return false;
}

bool writeValueAt(int fd, uintptr_t addr, int type, double val) {
    uint8_t buf[8] = {0};
    size_t sz = (type == TYPE_QWORD || type == TYPE_DOUBLE) ? 8 : 4;
    switch (type) {
        case TYPE_DWORD: {
            int32_t v = static_cast<int32_t>(std::llround(val));
            memcpy(buf, &v, 4);
            break;
        }
        case TYPE_QWORD: {
            int64_t v = static_cast<int64_t>(std::llround(val));
            memcpy(buf, &v, 8);
            break;
        }
        case TYPE_FLOAT: {
            float v = static_cast<float>(val);
            memcpy(buf, &v, 4);
            break;
        }
        case TYPE_DOUBLE: {
            memcpy(buf, &val, 8);
            break;
        }
        default: return false;
    }
    return pwrite(fd, buf, sz, static_cast<off_t>(addr)) == static_cast<ssize_t>(sz);
}

bool matchesVal(double cur, double prev, double target, int type, int cond) {
    const double eps = (type == TYPE_FLOAT || type == TYPE_DOUBLE) ? 0.05 : 0.0001;
    switch (cond) {
        case COND_EXACT:     return std::fabs(cur - target) <= eps;
        case COND_CHANGED:   return std::fabs(cur - prev) > eps;
        case COND_UNCHANGED: return std::fabs(cur - prev) <= eps;
        case COND_INCREASED: return cur > prev + eps;
        case COND_DECREASED: return cur < prev - eps;
        case COND_FUZZY:     return std::isfinite(cur);
        default:             return false;
    }
}

std::string formatDouble(double v, int type) {
    char buf[64];
    if (type == TYPE_DWORD || type == TYPE_QWORD) {
        snprintf(buf, sizeof(buf), "%lld", static_cast<long long>(std::llround(v)));
    } else {
        snprintf(buf, sizeof(buf), "%.3f", v);
    }
    return std::string(buf);
}

} // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeNewScan(
        JNIEnv* /* env */, jobject /* thiz */, jint type, jint cond, jdouble targetVal) {
    std::lock_guard<std::mutex> lk(g_mutex);
    g_matches.clear();
    g_scanType = type;

    int fd = open("/proc/self/mem", O_RDONLY);
    if (fd < 0) return -1;

    auto regions = collectWritableHeapRegions();
    const size_t stride = (type == TYPE_QWORD || type == TYPE_DOUBLE) ? 8 : 4;
    std::vector<uint8_t> chunk(256 * 1024);

    for (const auto& reg : regions) {
        if (g_matches.size() >= MAX_MATCHES) break;
        uintptr_t pos = reg.start;
        while (pos < reg.end && g_matches.size() < MAX_MATCHES) {
            size_t toRead = std::min(chunk.size(), static_cast<size_t>(reg.end - pos));
            ssize_t got = pread(fd, chunk.data(), toRead, static_cast<off_t>(pos));
            if (got <= 0) break;

            for (size_t off = 0; off + stride <= static_cast<size_t>(got); off += stride) {
                double val = 0.0;
                bool ok = true;
                if (type == TYPE_DWORD) {
                    int32_t v; memcpy(&v, chunk.data() + off, 4); val = static_cast<double>(v);
                } else if (type == TYPE_QWORD) {
                    int64_t v; memcpy(&v, chunk.data() + off, 8); val = static_cast<double>(v);
                } else if (type == TYPE_FLOAT) {
                    float v; memcpy(&v, chunk.data() + off, 4);
                    ok = std::isfinite(v);
                    val = static_cast<double>(v);
                } else {
                    double v; memcpy(&v, chunk.data() + off, 8);
                    ok = std::isfinite(v);
                    val = v;
                }
                if (!ok) continue;

                // For fuzzy scan, ignore trivial zeros to keep candidate budget high-signal
                if (cond == COND_FUZZY && std::fabs(val) < 0.0001) continue;

                if (matchesVal(val, val, targetVal, type, cond)) {
                    g_matches.push_back({pos + off, val});
                    if (g_matches.size() >= MAX_MATCHES) break;
                }
            }
            pos += static_cast<uintptr_t>(got);
        }
    }

    close(fd);
    GG_LOGI("NewScan type=%d cond=%d target=%.3f -> %zu matches", type, cond, targetVal, g_matches.size());
    return static_cast<jint>(g_matches.size());
}

extern "C" JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeRefineScan(
        JNIEnv* /* env */, jobject /* thiz */, jint cond, jdouble targetVal) {
    std::lock_guard<std::mutex> lk(g_mutex);
    if (g_matches.empty()) return 0;

    int fd = open("/proc/self/mem", O_RDONLY);
    if (fd < 0) return -1;

    std::vector<ScanMatch> next;
    next.reserve(g_matches.size() / 2 + 16);

    for (const auto& m : g_matches) {
        double cur = 0.0;
        if (!readValueAt(fd, m.addr, g_scanType, cur)) continue;
        if (matchesVal(cur, m.lastVal, targetVal, g_scanType, cond)) {
            next.push_back({m.addr, cur});
        }
    }

    close(fd);
    g_matches.swap(next);
    GG_LOGI("Refine cond=%d target=%.3f -> %zu matches", cond, targetVal, g_matches.size());
    return static_cast<jint>(g_matches.size());
}

extern "C" JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeResetScan(
        JNIEnv* /* env */, jobject /* thiz */) {
    std::lock_guard<std::mutex> lk(g_mutex);
    g_matches.clear();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeGetResults(
        JNIEnv* env, jobject /* thiz */, jint maxItems) {
    std::lock_guard<std::mutex> lk(g_mutex);
    int fd = open("/proc/self/mem", O_RDONLY);
    std::ostringstream oss;
    oss << "[";
    const size_t lim = std::min(g_matches.size(), static_cast<size_t>(std::max(1, maxItems)));
    for (size_t i = 0; i < lim; ++i) {
        double cur = g_matches[i].lastVal;
        if (fd >= 0) readValueAt(fd, g_matches[i].addr, g_scanType, cur);
        if (i > 0) oss << ",";
        char hexAddr[32];
        snprintf(hexAddr, sizeof(hexAddr), "0x%lX", static_cast<unsigned long>(g_matches[i].addr));
        oss << "{\"addr\":\"" << hexAddr << "\","
            << "\"rawAddr\":" << static_cast<unsigned long long>(g_matches[i].addr) << ","
            << "\"type\":" << g_scanType << ","
            << "\"val\":\"" << formatDouble(cur, g_scanType) << "\"}";
    }
    if (fd >= 0) close(fd);
    oss << "]";
    return env->NewStringUTF(oss.str().c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeWriteValue(
        JNIEnv* /* env */, jobject /* thiz */, jlong addr, jint type, jdouble val) {
    int fd = open("/proc/self/mem", O_RDWR);
    if (fd < 0) return JNI_FALSE;
    bool ok = writeValueAt(fd, static_cast<uintptr_t>(addr), type, val);
    close(fd);
    return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeWriteAllMatches(
        JNIEnv* /* env */, jobject /* thiz */, jdouble val, jint maxCount) {
    std::lock_guard<std::mutex> lk(g_mutex);
    int fd = open("/proc/self/mem", O_RDWR);
    if (fd < 0) return 0;
    int written = 0;
    const size_t lim = std::min(g_matches.size(), static_cast<size_t>(std::max(1, maxCount)));
    for (size_t i = 0; i < lim; ++i) {
        if (writeValueAt(fd, g_matches[i].addr, g_scanType, val)) {
            g_matches[i].lastVal = val;
            ++written;
        }
    }
    close(fd);
    return written;
}

extern "C" JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeSetFreeze(
        JNIEnv* env, jobject /* thiz */, jlong addr, jint type, jdouble val, jstring label, jboolean enabled) {
    std::lock_guard<std::mutex> lk(g_mutex);
    uintptr_t target = static_cast<uintptr_t>(addr);
    g_frozen.erase(std::remove_if(g_frozen.begin(), g_frozen.end(),
        [target](const FrozenEntry& e) { return e.addr == target; }), g_frozen.end());
    if (enabled) {
        const char* cLbl = label ? env->GetStringUTFChars(label, nullptr) : nullptr;
        std::string lbl = cLbl ? std::string(cLbl) : "";
        if (cLbl) env->ReleaseStringUTFChars(label, cLbl);
        g_frozen.push_back({target, type, val, lbl});
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeTickFrozen(
        JNIEnv* /* env */, jobject /* thiz */) {
    std::lock_guard<std::mutex> lk(g_mutex);
    if (g_frozen.empty()) return 0;
    int fd = open("/proc/self/mem", O_RDWR);
    if (fd < 0) return 0;
    int count = 0;
    for (const auto& f : g_frozen) {
        if (writeValueAt(fd, f.addr, f.type, f.targetVal)) ++count;
    }
    close(fd);
    return count;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeGetFrozen(
        JNIEnv* env, jobject /* thiz */) {
    std::lock_guard<std::mutex> lk(g_mutex);
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < g_frozen.size(); ++i) {
        if (i > 0) oss << ",";
        char hexAddr[32];
        snprintf(hexAddr, sizeof(hexAddr), "0x%lX", static_cast<unsigned long>(g_frozen[i].addr));
        oss << "{\"addr\":\"" << hexAddr << "\","
            << "\"rawAddr\":" << static_cast<unsigned long long>(g_frozen[i].addr) << ","
            << "\"type\":" << g_frozen[i].type << ","
            << "\"label\":\"" << g_frozen[i].label << "\","
            << "\"val\":\"" << formatDouble(g_frozen[i].targetVal, g_frozen[i].type) << "\"}";
    }
    oss << "]";
    return env->NewStringUTF(oss.str().c_str());
}
