#include <jni.h>
#include <android/log.h>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cmath>
#include <fcntl.h>
#include <unistd.h>
#include <vector>
#include <string>
#include <fstream>
#include <sstream>
#include <mutex>
#include <algorithm>

#define LOG_TAG "RPGForgeMemScan"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

enum ValueType : int {
    TYPE_DWORD  = 0,  // int32 (4B)
    TYPE_QWORD  = 1,  // int64 (8B)
    TYPE_FLOAT  = 2,  // float32 (4B)
    TYPE_DOUBLE = 3,  // float64 (8B)
    TYPE_WORD   = 4,  // int16 (2B)
    TYPE_BYTE   = 5,  // int8 / uint8 (1B)
    TYPE_XOR    = 6,  // int32 XOR (uint32_t)(addr & 0xFFFFFFFF)
    TYPE_AUTO   = 7   // Dword + Float
};

enum ScanCondition : int {
    COND_EXACT     = 0,
    COND_CHANGED   = 1,
    COND_UNCHANGED = 2,
    COND_INCREASED = 3,
    COND_DECREASED = 4,
    COND_FUZZY     = 5,
    COND_NOT_EQUAL = 6,
    COND_GREATER   = 7,
    COND_LESS      = 8,
    COND_RANGE     = 9,
    COND_INC_BY    = 10,
    COND_DEC_BY    = 11
};

enum FreezeMode : int {
    FREEZE_NORMAL       = 0, // Lock exact value
    FREEZE_MAY_INCREASE = 1, // Allow increase, prevent decrease
    FREEZE_MAY_DECREASE = 2, // Allow decrease, prevent increase
    FREEZE_IN_RANGE     = 3  // Clamp inside [rangeMin, rangeMax]
};

enum RegionMask : int {
    REG_ANON      = 1 << 0, // [A] Anonymous writable memory
    REG_C_ALLOC   = 1 << 1, // [Ca] scudo / jemalloc / malloc
    REG_C_HEAP    = 1 << 2, // [Ch] [heap]
    REG_JAVA_HEAP = 1 << 3, // [Jh] dalvik / art heap
    REG_OTHER     = 1 << 4, // [O] other rw-p
    REG_ALL       = 0x1F
};

struct MemoryRegion {
    uintptr_t start;
    uintptr_t end;
    int regionBit;
};

struct ScanCandidate {
    uintptr_t addr;
    int type;
    double lastVal;
};

struct FrozenEntry {
    uintptr_t addr;
    int type;
    double value;
    int freezeMode;
    double rangeMin;
    double rangeMax;
    std::string label;
};

std::mutex g_mutex;
std::vector<ScanCandidate> g_candidates;
std::vector<FrozenEntry> g_frozen;
int g_lastType = TYPE_DWORD;
int g_regionMask = REG_ANON | REG_C_ALLOC | REG_C_HEAP | REG_JAVA_HEAP;
constexpr size_t MAX_CANDIDATES = 100000;
constexpr size_t CHUNK_BYTES = 256 * 1024;

inline int typeSize(int type) {
    switch (type) {
        case TYPE_BYTE:   return 1;
        case TYPE_WORD:   return 2;
        case TYPE_DWORD:
        case TYPE_FLOAT:
        case TYPE_XOR:    return 4;
        case TYPE_QWORD:
        case TYPE_DOUBLE: return 8;
        default:          return 4;
    }
}

inline int typeAlign(int type) {
    switch (type) {
        case TYPE_BYTE: return 1;
        case TYPE_WORD: return 2;
        default:        return 4;
    }
}

static int classifyRegion(const std::string& line) {
    if (line.find("[heap]") != std::string::npos) return REG_C_HEAP;
    if (line.find("scudo") != std::string::npos ||
        line.find("libc_malloc") != std::string::npos ||
        line.find("jemalloc") != std::string::npos) return REG_C_ALLOC;
    if (line.find("dalvik") != std::string::npos ||
        line.find("anon:dalvik") != std::string::npos) return REG_JAVA_HEAP;
    // Check if path column is empty or [anon:...]
    if (line.find('/') == std::string::npos) return REG_ANON;
    return REG_OTHER;
}

static std::vector<MemoryRegion> getWritableRegions(int mask) {
    std::vector<MemoryRegion> regions;
    std::ifstream maps("/proc/self/maps");
    if (!maps.is_open()) return regions;

    std::string line;
    while (std::getline(maps, line)) {
        unsigned long long startVal = 0, endVal = 0;
        char perms[8] = {0};
        if (sscanf(line.c_str(), "%llx-%llx %7s", &startVal, &endVal, perms) != 3) continue;
        if (perms[0] != 'r' || perms[1] != 'w' || perms[3] != 'p') continue;
        if (endVal <= startVal) continue;
        size_t sz = static_cast<size_t>(endVal - startVal);
        if (sz < 4096 || sz > 96 * 1024 * 1024) continue;

        if (line.find("/dev/") != std::string::npos ||
            line.find("kgsl") != std::string::npos ||
            line.find("mali") != std::string::npos ||
            line.find("[stack]") != std::string::npos ||
            line.find(".dex") != std::string::npos ||
            line.find(".odex") != std::string::npos ||
            line.find(".vdex") != std::string::npos ||
            line.find(".apk") != std::string::npos ||
            line.find(".ttf") != std::string::npos ||
            line.find(".otf") != std::string::npos) {
            continue;
        }

        int bit = classifyRegion(line);
        if ((mask & bit) == 0) continue;

        regions.push_back({static_cast<uintptr_t>(startVal), static_cast<uintptr_t>(endVal), bit});
    }
    return regions;
}

static bool readValueAt(int memFd, uintptr_t addr, int type, double& outVal) {
    uint8_t buf[8] = {0};
    int sz = typeSize(type);
    ssize_t n = pread(memFd, buf, sz, static_cast<off_t>(addr));
    if (n != sz) return false;

    switch (type) {
        case TYPE_BYTE: {
            int8_t v = 0; memcpy(&v, buf, 1); outVal = static_cast<double>(v); return true;
        }
        case TYPE_WORD: {
            int16_t v = 0; memcpy(&v, buf, 2); outVal = static_cast<double>(v); return true;
        }
        case TYPE_DWORD: {
            int32_t v = 0; memcpy(&v, buf, 4); outVal = static_cast<double>(v); return true;
        }
        case TYPE_XOR: {
            uint32_t raw = 0; memcpy(&raw, buf, 4);
            int32_t decoded = static_cast<int32_t>(raw ^ static_cast<uint32_t>(addr & 0xFFFFFFFFULL));
            outVal = static_cast<double>(decoded);
            return true;
        }
        case TYPE_QWORD: {
            int64_t v = 0; memcpy(&v, buf, 8); outVal = static_cast<double>(v); return true;
        }
        case TYPE_FLOAT: {
            float v = 0.f; memcpy(&v, buf, 4);
            if (!std::isfinite(v)) return false;
            outVal = static_cast<double>(v);
            return true;
        }
        case TYPE_DOUBLE: {
            double v = 0.0; memcpy(&v, buf, 8);
            if (!std::isfinite(v)) return false;
            outVal = v;
            return true;
        }
        default: return false;
    }
}

static bool writeValueAt(int memFd, uintptr_t addr, int type, double val) {
    uint8_t buf[8] = {0};
    int sz = typeSize(type);
    switch (type) {
        case TYPE_BYTE: {
            int8_t v = static_cast<int8_t>(std::llround(val));
            memcpy(buf, &v, 1);
            break;
        }
        case TYPE_WORD: {
            int16_t v = static_cast<int16_t>(std::llround(val));
            memcpy(buf, &v, 2);
            break;
        }
        case TYPE_DWORD: {
            int32_t v = static_cast<int32_t>(std::llround(val));
            memcpy(buf, &v, 4);
            break;
        }
        case TYPE_XOR: {
            uint32_t enc = static_cast<uint32_t>(static_cast<int32_t>(std::llround(val))) ^
                           static_cast<uint32_t>(addr & 0xFFFFFFFFULL);
            memcpy(buf, &enc, 4);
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
            double v = val;
            memcpy(buf, &v, 8);
            break;
        }
        default: return false;
    }
    return pwrite(memFd, buf, sz, static_cast<off_t>(addr)) == sz;
}

static double decodeFromChunk(const uint8_t* ptr, uintptr_t addr, int type, bool& valid) {
    valid = true;
    switch (type) {
        case TYPE_BYTE: {
            int8_t v; memcpy(&v, ptr, 1); return static_cast<double>(v);
        }
        case TYPE_WORD: {
            int16_t v; memcpy(&v, ptr, 2); return static_cast<double>(v);
        }
        case TYPE_DWORD: {
            int32_t v; memcpy(&v, ptr, 4); return static_cast<double>(v);
        }
        case TYPE_XOR: {
            uint32_t raw; memcpy(&raw, ptr, 4);
            int32_t dec = static_cast<int32_t>(raw ^ static_cast<uint32_t>(addr & 0xFFFFFFFFULL));
            return static_cast<double>(dec);
        }
        case TYPE_QWORD: {
            int64_t v; memcpy(&v, ptr, 8); return static_cast<double>(v);
        }
        case TYPE_FLOAT: {
            float v; memcpy(&v, ptr, 4);
            if (!std::isfinite(v)) { valid = false; return 0.0; }
            return static_cast<double>(v);
        }
        case TYPE_DOUBLE: {
            double v; memcpy(&v, ptr, 8);
            if (!std::isfinite(v)) { valid = false; return 0.0; }
            return v;
        }
        default: valid = false; return 0.0;
    }
}

static inline bool matchCondition(
    double cur, double prev, int type, int cond, double target, double target2
) {
    const double eps = (type == TYPE_FLOAT || type == TYPE_DOUBLE) ? 0.05 : 0.001;
    switch (cond) {
        case COND_EXACT:     return std::fabs(cur - target) <= eps;
        case COND_NOT_EQUAL: return std::fabs(cur - target) > eps;
        case COND_GREATER:   return cur > target + eps;
        case COND_LESS:      return cur < target - eps;
        case COND_RANGE: {
            double lo = std::min(target, target2);
            double hi = std::max(target, target2);
            return cur >= lo - eps && cur <= hi + eps;
        }
        case COND_CHANGED:   return std::fabs(cur - prev) > eps;
        case COND_UNCHANGED: return std::fabs(cur - prev) <= eps;
        case COND_INCREASED: return cur > prev + eps;
        case COND_DECREASED: return cur < prev - eps;
        case COND_INC_BY:    return std::fabs((cur - prev) - target) <= eps;
        case COND_DEC_BY:    return std::fabs((prev - cur) - target) <= eps;
        case COND_FUZZY:     return std::isfinite(cur);
        default:             return false;
    }
}

static std::string formatValue(double val, int type) {
    char buf[64];
    if (type == TYPE_FLOAT || type == TYPE_DOUBLE) {
        snprintf(buf, sizeof(buf), "%.3f", val);
    } else {
        snprintf(buf, sizeof(buf), "%lld", static_cast<long long>(std::llround(val)));
    }
    return std::string(buf);
}

static std::string escapeJson(const std::string& s) {
    std::string out;
    out.reserve(s.size() + 4);
    for (char c : s) {
        if (c == '"' || c == '\\') { out.push_back('\\'); out.push_back(c); }
        else if (static_cast<unsigned char>(c) >= 0x20) out.push_back(c);
    }
    return out;
}

} // namespace

extern "C" {

JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeSetRegionMask(
    JNIEnv*, jobject, jint mask
) {
    std::lock_guard<std::mutex> lk(g_mutex);
    g_regionMask = (mask == 0) ? REG_ALL : mask;
}

JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeNewScan(
    JNIEnv*, jobject, jint type, jint cond, jdouble targetVal, jdouble targetVal2
) {
    std::lock_guard<std::mutex> lk(g_mutex);
    g_candidates.clear();
    g_lastType = type;

    int memFd = open("/proc/self/mem", O_RDONLY);
    if (memFd < 0) return -1;

    std::vector<int> scanTypes;
    if (type == TYPE_AUTO) {
        scanTypes.push_back(TYPE_DWORD);
        scanTypes.push_back(TYPE_FLOAT);
    } else {
        scanTypes.push_back(type);
    }

    auto regions = getWritableRegions(g_regionMask);
    std::vector<uint8_t> chunk(CHUNK_BYTES);

    for (const auto& reg : regions) {
        uintptr_t curAddr = reg.start;
        while (curAddr < reg.end && g_candidates.size() < MAX_CANDIDATES) {
            size_t toRead = std::min(CHUNK_BYTES, static_cast<size_t>(reg.end - curAddr));
            ssize_t got = pread(memFd, chunk.data(), toRead, static_cast<off_t>(curAddr));
            if (got <= 0) break;

            for (int st : scanTypes) {
                const int sz = typeSize(st);
                const int step = typeAlign(st);
                for (size_t off = 0; off + sz <= static_cast<size_t>(got); off += step) {
                    uintptr_t addr = curAddr + off;
                    bool valid = false;
                    double v = decodeFromChunk(chunk.data() + off, addr, st, valid);
                    if (!valid) continue;

                    if (cond == COND_FUZZY) {
                        if (st == TYPE_FLOAT || st == TYPE_DOUBLE) {
                            if (std::fabs(v) < 0.001 || std::fabs(v) > 1e8) continue;
                        } else {
                            if (v < 0 || v > 100000000) continue;
                        }
                        g_candidates.push_back({addr, st, v});
                    } else if (matchCondition(v, v, st, cond, targetVal, targetVal2)) {
                        g_candidates.push_back({addr, st, v});
                    }
                    if (g_candidates.size() >= MAX_CANDIDATES) break;
                }
                if (g_candidates.size() >= MAX_CANDIDATES) break;
            }
            curAddr += static_cast<size_t>(got);
        }
        if (g_candidates.size() >= MAX_CANDIDATES) break;
    }

    close(memFd);
    LOGI("nativeNewScan(type=%d, cond=%d, v=%.2f..%.2f) -> %zu",
         type, cond, targetVal, targetVal2, g_candidates.size());
    return static_cast<jint>(g_candidates.size());
}

/**
 * Authentic GameGuardian Group Search: e.g. 100;50;20 within `groupRange` bytes.
 */
JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeGroupScan(
    JNIEnv* env, jobject, jint type, jdoubleArray jValues, jint groupRange
) {
    std::lock_guard<std::mutex> lk(g_mutex);
    g_candidates.clear();
    if (!jValues) return 0;

    jsize count = env->GetArrayLength(jValues);
    if (count < 2 || count > 16) return 0;
    std::vector<double> targets(count);
    env->GetDoubleArrayRegion(jValues, 0, count, targets.data());

    const int scanType = (type == TYPE_AUTO) ? TYPE_DWORD : type;
    const int sz = typeSize(scanType);
    const int step = typeAlign(scanType);
    const int rangeBytes = std::max(sz * 2, std::min(static_cast<int>(groupRange), 4096));
    g_lastType = scanType;

    int memFd = open("/proc/self/mem", O_RDONLY);
    if (memFd < 0) return -1;

    auto regions = getWritableRegions(g_regionMask);
    std::vector<uint8_t> chunk(CHUNK_BYTES);

    for (const auto& reg : regions) {
        uintptr_t curAddr = reg.start;
        while (curAddr < reg.end && g_candidates.size() < MAX_CANDIDATES) {
            size_t toRead = std::min(CHUNK_BYTES, static_cast<size_t>(reg.end - curAddr));
            ssize_t got = pread(memFd, chunk.data(), toRead, static_cast<off_t>(curAddr));
            if (got <= 0) break;

            for (size_t off = 0; off + sz <= static_cast<size_t>(got); off += step) {
                bool valid = false;
                double v0 = decodeFromChunk(chunk.data() + off, curAddr + off, scanType, valid);
                if (!valid || !matchCondition(v0, v0, scanType, COND_EXACT, targets[0], 0.0)) continue;

                // Search window [off - rangeBytes/2, off + rangeBytes] for all remaining targets
                size_t winStart = (off > static_cast<size_t>(rangeBytes / 2)) ? (off - rangeBytes / 2) : 0;
                winStart = (winStart / step) * step;
                size_t winEnd = std::min(static_cast<size_t>(got), off + static_cast<size_t>(rangeBytes));

                std::vector<ScanCandidate> matchedGroup;
                matchedGroup.push_back({curAddr + off, scanType, v0});

                bool allFound = true;
                for (jsize ti = 1; ti < count; ++ti) {
                    bool foundOne = false;
                    for (size_t w = winStart; w + sz <= winEnd; w += step) {
                        if (w == off) continue;
                        bool vOk = false;
                        double vw = decodeFromChunk(chunk.data() + w, curAddr + w, scanType, vOk);
                        if (vOk && matchCondition(vw, vw, scanType, COND_EXACT, targets[ti], 0.0)) {
                            matchedGroup.push_back({curAddr + w, scanType, vw});
                            foundOne = true;
                            break;
                        }
                    }
                    if (!foundOne) { allFound = false; break; }
                }

                if (allFound) {
                    for (const auto& mc : matchedGroup) {
                        if (g_candidates.size() < MAX_CANDIDATES) g_candidates.push_back(mc);
                    }
                }
            }
            curAddr += static_cast<size_t>(got);
        }
    }

    close(memFd);
    return static_cast<jint>(g_candidates.size());
}

JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeRefineScan(
    JNIEnv*, jobject, jint cond, jdouble targetVal, jdouble targetVal2
) {
    std::lock_guard<std::mutex> lk(g_mutex);
    if (g_candidates.empty()) return 0;

    int memFd = open("/proc/self/mem", O_RDONLY);
    if (memFd < 0) return -1;

    std::vector<ScanCandidate> next;
    next.reserve(g_candidates.size() / 4 + 16);

    for (const auto& c : g_candidates) {
        double cur = 0.0;
        if (!readValueAt(memFd, c.addr, c.type, cur)) continue;
        if (matchCondition(cur, c.lastVal, c.type, cond, targetVal, targetVal2)) {
            next.push_back({c.addr, c.type, cur});
        }
    }
    close(memFd);
    g_candidates.swap(next);
    return static_cast<jint>(g_candidates.size());
}

JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeResetScan(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lk(g_mutex);
    g_candidates.clear();
}

JNIEXPORT jstring JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeGetResults(
    JNIEnv* env, jobject, jint maxItems
) {
    std::lock_guard<std::mutex> lk(g_mutex);
    int memFd = open("/proc/self/mem", O_RDONLY);
    std::ostringstream oss;
    oss << "[";
    const size_t limit = std::min(g_candidates.size(), static_cast<size_t>(std::max(1, maxItems)));
    for (size_t i = 0; i < limit; ++i) {
        auto& c = g_candidates[i];
        double liveVal = c.lastVal;
        if (memFd >= 0) readValueAt(memFd, c.addr, c.type, liveVal);
        if (i > 0) oss << ",";
        char hexAddr[32];
        snprintf(hexAddr, sizeof(hexAddr), "0x%llX", static_cast<unsigned long long>(c.addr));
        oss << "{\"addr\":\"" << hexAddr
            << "\",\"rawAddr\":" << static_cast<long long>(c.addr)
            << ",\"type\":" << c.type
            << ",\"val\":\"" << formatValue(liveVal, c.type) << "\"}";
    }
    oss << "]";
    if (memFd >= 0) close(memFd);
    return env->NewStringUTF(oss.str().c_str());
}

JNIEXPORT jboolean JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeWriteValue(
    JNIEnv*, jobject, jlong addr, jint type, jdouble value
) {
    int memFd = open("/proc/self/mem", O_RDWR);
    if (memFd < 0) return JNI_FALSE;
    bool ok = writeValueAt(memFd, static_cast<uintptr_t>(addr), type, value);
    close(memFd);
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeWriteAllMatches(
    JNIEnv*, jobject, jdouble value, jdouble incrementStep, jint maxCount
) {
    std::lock_guard<std::mutex> lk(g_mutex);
    int memFd = open("/proc/self/mem", O_RDWR);
    if (memFd < 0) return 0;

    int written = 0;
    const size_t limit = std::min(g_candidates.size(), static_cast<size_t>(std::max(1, maxCount)));
    for (size_t i = 0; i < limit; ++i) {
        double v = value + incrementStep * static_cast<double>(i);
        if (writeValueAt(memFd, g_candidates[i].addr, g_candidates[i].type, v)) {
            g_candidates[i].lastVal = v;
            written++;
        }
    }
    close(memFd);
    return written;
}

JNIEXPORT void JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeSetFreeze(
    JNIEnv* env, jobject, jlong addr, jint type, jdouble value,
    jint freezeMode, jdouble rangeMin, jdouble rangeMax, jstring label, jboolean enabled
) {
    std::lock_guard<std::mutex> lk(g_mutex);
    uintptr_t target = static_cast<uintptr_t>(addr);
    g_frozen.erase(
        std::remove_if(g_frozen.begin(), g_frozen.end(),
                       [target](const FrozenEntry& f) { return f.addr == target; }),
        g_frozen.end()
    );
    if (enabled) {
        const char* rawLbl = label ? env->GetStringUTFChars(label, nullptr) : "";
        std::string lblStr(rawLbl ? rawLbl : "");
        if (label && rawLbl) env->ReleaseStringUTFChars(label, rawLbl);
        g_frozen.push_back({target, type, value, freezeMode, rangeMin, rangeMax, lblStr});
    }
}

JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeTickFrozen(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lk(g_mutex);
    if (g_frozen.empty()) return 0;
    int memFd = open("/proc/self/mem", O_RDWR);
    if (memFd < 0) return 0;

    int applied = 0;
    for (auto& f : g_frozen) {
        if (f.freezeMode == FREEZE_NORMAL) {
            if (writeValueAt(memFd, f.addr, f.type, f.value)) applied++;
        } else {
            double cur = 0.0;
            if (!readValueAt(memFd, f.addr, f.type, cur)) continue;
            if (f.freezeMode == FREEZE_MAY_INCREASE) {
                if (cur < f.value) {
                    if (writeValueAt(memFd, f.addr, f.type, f.value)) applied++;
                } else {
                    f.value = cur; // Accept increase!
                }
            } else if (f.freezeMode == FREEZE_MAY_DECREASE) {
                if (cur > f.value) {
                    if (writeValueAt(memFd, f.addr, f.type, f.value)) applied++;
                } else {
                    f.value = cur; // Accept decrease!
                }
            } else if (f.freezeMode == FREEZE_IN_RANGE) {
                double lo = std::min(f.rangeMin, f.rangeMax);
                double hi = std::max(f.rangeMin, f.rangeMax);
                if (cur < lo) { if (writeValueAt(memFd, f.addr, f.type, lo)) applied++; }
                else if (cur > hi) { if (writeValueAt(memFd, f.addr, f.type, hi)) applied++; }
            }
        }
    }
    close(memFd);
    return applied;
}

JNIEXPORT jstring JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeGetFrozen(JNIEnv* env, jobject) {
    std::lock_guard<std::mutex> lk(g_mutex);
    std::ostringstream oss;
    oss << "[";
    for (size_t i = 0; i < g_frozen.size(); ++i) {
        const auto& f = g_frozen[i];
        if (i > 0) oss << ",";
        char hexAddr[32];
        snprintf(hexAddr, sizeof(hexAddr), "0x%llX", static_cast<unsigned long long>(f.addr));
        oss << "{\"addr\":\"" << hexAddr
            << "\",\"rawAddr\":" << static_cast<long long>(f.addr)
            << ",\"type\":" << f.type
            << ",\"freezeMode\":" << f.freezeMode
            << ",\"rangeMin\":" << f.rangeMin
            << ",\"rangeMax\":" << f.rangeMax
            << ",\"val\":\"" << formatValue(f.value, f.type)
            << "\",\"label\":\"" << escapeJson(f.label) << "\"}";
    }
    oss << "]";
    return env->NewStringUTF(oss.str().c_str());
}

/**
 * Real GameGuardian Memory Editor Inspector:
 * Reads `rowCount` consecutive 4-byte cells starting at `baseAddr` and returns
 * Address, Hex, Dword, Float, Word, Byte values as JSON!
 */
JNIEXPORT jstring JNICALL
Java_com_rpgforge_app_engine_shared_NativeMemoryScanner_nativeReadMemoryBlock(
    JNIEnv* env, jobject, jlong baseAddr, jint rowCount
) {
    int rows = std::max(4, std::min(static_cast<int>(rowCount), 64));
    uintptr_t aligned = static_cast<uintptr_t>(baseAddr) & ~static_cast<uintptr_t>(3);
    int memFd = open("/proc/self/mem", O_RDONLY);
    if (memFd < 0) return env->NewStringUTF("[]");

    std::ostringstream oss;
    oss << "[";
    bool first = true;
    for (int i = 0; i < rows; ++i) {
        uintptr_t addr = aligned + static_cast<uintptr_t>(i * 4);
        uint8_t b[4] = {0};
        if (pread(memFd, b, 4, static_cast<off_t>(addr)) != 4) continue;
        int32_t dVal = 0; memcpy(&dVal, b, 4);
        float fVal = 0.f; memcpy(&fVal, b, 4);
        int16_t wVal = 0; memcpy(&wVal, b, 2);
        uint32_t uHex = 0; memcpy(&uHex, b, 4);

        char hexAddr[32], hexWord[16], fBuf[32];
        snprintf(hexAddr, sizeof(hexAddr), "0x%llX", static_cast<unsigned long long>(addr));
        snprintf(hexWord, sizeof(hexWord), "%08X", uHex);
        if (std::isfinite(fVal) && std::fabs(fVal) < 1e9f) {
            snprintf(fBuf, sizeof(fBuf), "%.2f", fVal);
        } else {
            snprintf(fBuf, sizeof(fBuf), "NaN");
        }
        if (!first) oss << ",";
        first = false;
        oss << "{\"addr\":\"" << hexAddr
            << "\",\"rawAddr\":" << static_cast<long long>(addr)
            << ",\"hex\":\"" << hexWord
            << "\",\"dword\":" << dVal
            << ",\"float\":\"" << fBuf
            << "\",\"word\":" << wVal
            << ",\"byte\":" << static_cast<int>(static_cast<int8_t>(b[0])) << "}";
    }
    oss << "]";
    close(memFd);
    return env->NewStringUTF(oss.str().c_str());
}

} // extern "C"
