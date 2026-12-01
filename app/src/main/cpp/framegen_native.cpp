#include <jni.h>
#include <cstdint>
#include <cmath>
#include <algorithm>
#include <vector>
#include <android/log.h>

#define FG_TAG "RPGForgeFrameGen"
#define FG_LOGI(...) __android_log_print(ANDROID_LOG_INFO, FG_TAG, __VA_ARGS__)

namespace {

inline int clampi(int v, int lo, int hi) {
    return v < lo ? lo : (v > hi ? hi : v);
}

inline uint8_t lumaFromArgb(uint32_t px) {
    uint32_t r = (px >> 16) & 0xFFu;
    uint32_t g = (px >> 8) & 0xFFu;
    uint32_t b = px & 0xFFu;
    return static_cast<uint8_t>((r * 77u + g * 150u + b * 29u) >> 8);
}

inline uint32_t sampleBilinear(const uint32_t* img, int w, int h, float fx, float fy) {
    if (fx < 0.0f) fx = 0.0f;
    if (fy < 0.0f) fy = 0.0f;
    float maxX = static_cast<float>(w - 1);
    float maxY = static_cast<float>(h - 1);
    if (fx > maxX) fx = maxX;
    if (fy > maxY) fy = maxY;

    int x0 = static_cast<int>(fx);
    int y0 = static_cast<int>(fy);
    int x1 = x0 + 1 < w ? x0 + 1 : x0;
    int y1 = y0 + 1 < h ? y0 + 1 : y0;

    int wx = static_cast<int>((fx - x0) * 256.0f);
    int wy = static_cast<int>((fy - y0) * 256.0f);
    int iwx = 256 - wx;
    int iwy = 256 - wy;

    uint32_t p00 = img[y0 * w + x0];
    uint32_t p10 = img[y0 * w + x1];
    uint32_t p01 = img[y1 * w + x0];
    uint32_t p11 = img[y1 * w + x1];

    int w00 = (iwx * iwy) >> 8;
    int w10 = (wx * iwy) >> 8;
    int w01 = (iwx * wy) >> 8;
    int w11 = 256 - w00 - w10 - w01;

    uint32_t r = (((p00 >> 16) & 0xFFu) * w00 + ((p10 >> 16) & 0xFFu) * w10 +
                  ((p01 >> 16) & 0xFFu) * w01 + ((p11 >> 16) & 0xFFu) * w11) >> 8;
    uint32_t g = (((p00 >> 8) & 0xFFu) * w00 + ((p10 >> 8) & 0xFFu) * w10 +
                  ((p01 >> 8) & 0xFFu) * w01 + ((p11 >> 8) & 0xFFu) * w11) >> 8;
    uint32_t b = ((p00 & 0xFFu) * w00 + (p10 & 0xFFu) * w10 +
                  (p01 & 0xFFu) * w01 + (p11 & 0xFFu) * w11) >> 8;
    return 0xFF000000u | ((r & 0xFFu) << 16) | ((g & 0xFFu) << 8) | (b & 0xFFu);
}

inline uint32_t blendArgb(uint32_t a, uint32_t b, int alpha256) {
    int inv = 256 - alpha256;
    uint32_t r = (((a >> 16) & 0xFFu) * inv + ((b >> 16) & 0xFFu) * alpha256) >> 8;
    uint32_t g = (((a >> 8) & 0xFFu) * inv + ((b >> 8) & 0xFFu) * alpha256) >> 8;
    uint32_t bl = ((a & 0xFFu) * inv + (b & 0xFFu) * alpha256) >> 8;
    return 0xFF000000u | ((r & 0xFFu) << 16) | ((g & 0xFFu) << 8) | (bl & 0xFFu);
}

} // namespace

/**
 * Native C++17 Optical-Flow Motion-Compensated Frame Synthesis:
 * 1) Computes fast block-based motion vectors (16x16 blocks, 2px step, +/-6px search window) on luma.
 * 2) Applies scene-cut protection (if average frame delta > 40 luma units, copies curr cleanly).
 * 3) Synthesizes a real bidirectional motion-compensated intermediate frame at phase alpha in (0, 1).
 * Returns encoded int: (sceneCut ? -1 : avgMotionPxX10).
 */
extern "C" JNIEXPORT jint JNICALL
Java_com_rpgforge_app_engine_shared_FrameGenEngine_nativeInterpolateFrame(
        JNIEnv* env,
        jobject /* thiz */,
        jintArray prevArr,
        jintArray currArr,
        jintArray outArr,
        jint width,
        jint height,
        jfloat alpha) {
    if (!prevArr || !currArr || !outArr || width <= 8 || height <= 8) return -1;

    const int total = width * height;
    jint* prev = env->GetIntArrayElements(prevArr, nullptr);
    jint* curr = env->GetIntArrayElements(currArr, nullptr);
    jint* out = env->GetIntArrayElements(outArr, nullptr);
    if (!prev || !curr || !out) {
        if (prev) env->ReleaseIntArrayElements(prevArr, prev, JNI_ABORT);
        if (curr) env->ReleaseIntArrayElements(currArr, curr, JNI_ABORT);
        if (out) env->ReleaseIntArrayElements(outArr, out, JNI_ABORT);
        return -1;
    }

    const auto* pPrev = reinterpret_cast<const uint32_t*>(prev);
    const auto* pCurr = reinterpret_cast<const uint32_t*>(curr);
    auto* pOut = reinterpret_cast<uint32_t*>(out);

    // 1. Build compact luma planes & check scene-cut delta
    std::vector<uint8_t> lPrev(total);
    std::vector<uint8_t> lCurr(total);
    uint64_t diffSum = 0;
    for (int i = 0; i < total; ++i) {
        uint8_t a = lumaFromArgb(pPrev[i]);
        uint8_t b = lumaFromArgb(pCurr[i]);
        lPrev[i] = a;
        lCurr[i] = b;
        diffSum += std::abs(static_cast<int>(b) - static_cast<int>(a));
    }

    const int avgDiff = static_cast<int>(diffSum / total);
    if (avgDiff > 42) {
        // Hard scene cut -> snap cleanly to curr without ghosting
        for (int i = 0; i < total; ++i) pOut[i] = pCurr[i];
        env->ReleaseIntArrayElements(prevArr, prev, JNI_ABORT);
        env->ReleaseIntArrayElements(currArr, curr, JNI_ABORT);
        env->ReleaseIntArrayElements(outArr, out, 0);
        return -1;
    }

    const float clampedAlpha = std::max(0.05f, std::min(0.95f, alpha));
    const int alpha256 = static_cast<int>(clampedAlpha * 256.0f);

    if (avgDiff <= 1) {
        // Static scene -> direct copy (zero blur)
        for (int i = 0; i < total; ++i) pOut[i] = pCurr[i];
        env->ReleaseIntArrayElements(prevArr, prev, JNI_ABORT);
        env->ReleaseIntArrayElements(currArr, curr, JNI_ABORT);
        env->ReleaseIntArrayElements(outArr, out, 0);
        return 0;
    }

    // 2. Block-based 2D Optical Flow Estimation (16x16 tiles)
    const int block = 16;
    const int bxCount = (width + block - 1) / block;
    const int byCount = (height + block - 1) / block;
    std::vector<int8_t> mvX(bxCount * byCount, 0);
    std::vector<int8_t> mvY(bxCount * byCount, 0);

    float totalMag = 0.0f;
    int blockCount = 0;

    for (int by = 0; by < byCount; ++by) {
        int yStart = by * block;
        int yEnd = std::min(yStart + block, height);
        for (int bx = 0; bx < bxCount; ++bx) {
            int xStart = bx * block;
            int xEnd = std::min(xStart + block, width);

            int bestSad = 0x7FFFFFFF;
            int bestDx = 0;
            int bestDy = 0;

            // Coarse 2px diamond/grid search +/-6px
            for (int dy = -6; dy <= 6; dy += 2) {
                for (int dx = -6; dx <= 6; dx += 2) {
                    int sad = 0;
                    for (int y = yStart; y < yEnd; y += 2) {
                        int ny = clampi(y + dy, 0, height - 1);
                        const uint8_t* rowP = &lPrev[y * width];
                        const uint8_t* rowC = &lCurr[ny * width];
                        for (int x = xStart; x < xEnd; x += 2) {
                            int nx = clampi(x + dx, 0, width - 1);
                            sad += std::abs(static_cast<int>(rowC[nx]) - static_cast<int>(rowP[x]));
                        }
                    }
                    // Slight preference for zero motion to prevent noise jitter on static regions
                    sad += (std::abs(dx) + std::abs(dy)) * 3;
                    if (sad < bestSad) {
                        bestSad = sad;
                        bestDx = dx;
                        bestDy = dy;
                    }
                }
            }

            mvX[by * bxCount + bx] = static_cast<int8_t>(bestDx);
            mvY[by * bxCount + bx] = static_cast<int8_t>(bestDy);
            totalMag += std::sqrt(static_cast<float>(bestDx * bestDx + bestDy * bestDy));
            ++blockCount;
        }
    }

    // 3. Bidirectional Motion-Compensated Frame Synthesis
    const float invAlpha = 1.0f - clampedAlpha;
    for (int y = 0; y < height; ++y) {
        int by = y / block;
        uint32_t* outRow = &pOut[y * width];
        for (int x = 0; x < width; ++x) {
            int bx = x / block;
            int idx = by * bxCount + bx;
            float vx = static_cast<float>(mvX[idx]);
            float vy = static_cast<float>(mvY[idx]);

            if (vx == 0.0f && vy == 0.0f) {
                outRow[x] = blendArgb(pPrev[y * width + x], pCurr[y * width + x], alpha256);
            } else {
                uint32_t sPrev = sampleBilinear(pPrev, width, height, x - clampedAlpha * vx, y - clampedAlpha * vy);
                uint32_t sCurr = sampleBilinear(pCurr, width, height, x + invAlpha * vx, y + invAlpha * vy);
                outRow[x] = blendArgb(sPrev, sCurr, alpha256);
            }
        }
    }

    env->ReleaseIntArrayElements(prevArr, prev, JNI_ABORT);
    env->ReleaseIntArrayElements(currArr, curr, JNI_ABORT);
    env->ReleaseIntArrayElements(outArr, out, 0);

    return blockCount > 0 ? static_cast<jint>((totalMag / blockCount) * 10.0f) : 0;
}
