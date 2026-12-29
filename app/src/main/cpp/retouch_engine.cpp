#include "retouch_engine.h"
#include "pro_filters.h"
#include <vector>
#include <cmath>
#include <algorithm>
#include <android/bitmap.h>

static inline uint8_t clampU8(float v) {
    return static_cast<uint8_t>(std::max(0.0f, std::min(255.0f, v)));
}

static void boxBlurHorizontal(const std::vector<float>& src, std::vector<float>& dst,
                              int w, int h, int radius) {
    dst.assign(src.size(), 0.0f);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            float sumR = 0, sumG = 0, sumB = 0;
            int count = 0;
            for (int kx = -radius; kx <= radius; ++kx) {
                int nx = std::clamp(x + kx, 0, w - 1);
                int idx = (y * w + nx) * 3;
                sumR += src[idx];
                sumG += src[idx + 1];
                sumB += src[idx + 2];
                count++;
            }
            int outIdx = (y * w + x) * 3;
            dst[outIdx] = sumR / count;
            dst[outIdx + 1] = sumG / count;
            dst[outIdx + 2] = sumB / count;
        }
    }
}

static void boxBlurVertical(const std::vector<float>& src, std::vector<float>& dst,
                            int w, int h, int radius) {
    dst.assign(src.size(), 0.0f);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            float sumR = 0, sumG = 0, sumB = 0;
            int count = 0;
            for (int ky = -radius; ky <= radius; ++ky) {
                int ny = std::clamp(y + ky, 0, h - 1);
                int idx = (ny * w + x) * 3;
                sumR += src[idx];
                sumG += src[idx + 1];
                sumB += src[idx + 2];
                count++;
            }
            int outIdx = (y * w + x) * 3;
            dst[outIdx] = sumR / count;
            dst[outIdx + 1] = sumG / count;
            dst[outIdx + 2] = sumB / count;
        }
    }
}

void applyFrequencySeparation(uint32_t* px,int w,int h,const uint8_t* m,float s){ if(s>0.01f) skinSmooth(px,w,h,m,s); }

void applyLiquifyWarp(uint32_t* src, uint32_t* dst, int width, int height,
                      float cx, float cy, float dx, float dy, float radius, float strength) {
    float r2 = radius * radius;
    for (int y = 0; y < height; ++y) {
        for (int x = 0; x < width; ++x) {
            float vx = x - cx;
            float vy = y - cy;
            float dist2 = vx * vx + vy * vy;
            if (dist2 < r2) {
                float factor = 1.0f - (dist2 / r2);
                factor = factor * factor * strength;
                int sx = std::clamp(static_cast<int>(x - dx * factor), 0, width - 1);
                int sy = std::clamp(static_cast<int>(y - dy * factor), 0, height - 1);
                dst[y * width + x] = src[sy * width + sx];
            } else {
                dst[y * width + x] = src[y * width + x];
            }
        }
    }
}

void applyBlemishHeal(uint32_t* pixels, int width, int height,
                      int cx, int cy, int radius) {
    float sumR = 0, sumG = 0, sumB = 0;
    int count = 0;
    int outerR = radius + 4;

    for (int dy = -outerR; dy <= outerR; ++dy) {
        for (int dx = -outerR; dx <= outerR; ++dx) {
            int d2 = dx * dx + dy * dy;
            if (d2 >= radius * radius && d2 <= outerR * outerR) {
                int nx = std::clamp(cx + dx, 0, width - 1);
                int ny = std::clamp(cy + dy, 0, height - 1);
                uint32_t p = pixels[ny * width + nx];
                sumR += (p & 0xFF);
                sumG += ((p >> 8) & 0xFF);
                sumB += ((p >> 16) & 0xFF);
                count++;
            }
        }
    }
    if (count == 0) return;
    float avgR = sumR / count, avgG = sumG / count, avgB = sumB / count;
    float r2 = static_cast<float>(radius * radius);

    for (int dy = -radius; dy <= radius; ++dy) {
        for (int dx = -radius; dx <= radius; ++dx) {
            float d2 = static_cast<float>(dx * dx + dy * dy);
            if (d2 <= r2) {
                int nx = std::clamp(cx + dx, 0, width - 1);
                int ny = std::clamp(cy + dy, 0, height - 1);
                float w = 1.0f - std::sqrt(d2 / r2);
                uint32_t p = pixels[ny * width + nx];
                uint8_t r = clampU8((p & 0xFF) * (1.0f - w) + avgR * w);
                uint8_t g = clampU8(((p >> 8) & 0xFF) * (1.0f - w) + avgG * w);
                uint8_t b = clampU8(((p >> 16) & 0xFF) * (1.0f - w) + avgB * w);
                uint8_t a = (p >> 24) & 0xFF;
                pixels[ny * width + nx] = (a << 24) | (b << 16) | (g << 8) | r;
            }
        }
    }
}

void applyHighPassDetails(uint32_t* pixels, int width, int height, float amount) {
    if (amount <= 0.01f) return;
    int total = width * height;
    std::vector<float> orig(total * 3), temp(total * 3), blurred(total * 3);

    for (int i = 0; i < total; ++i) {
        uint32_t p = pixels[i];
        orig[i * 3]     = static_cast<float>(p & 0xFF);
        orig[i * 3 + 1] = static_cast<float>((p >> 8) & 0xFF);
        orig[i * 3 + 2] = static_cast<float>((p >> 16) & 0xFF);
    }
    boxBlurHorizontal(orig, temp, width, height, 2);
    boxBlurVertical(temp, blurred, width, height, 2);

    for (int i = 0; i < total; ++i) {
        float detailR = orig[i * 3]     - blurred[i * 3];
        float detailG = orig[i * 3 + 1] - blurred[i * 3 + 1];
        float detailB = orig[i * 3 + 2] - blurred[i * 3 + 2];

        uint8_t outR = clampU8(orig[i * 3]     + detailR * amount * 1.8f);
        uint8_t outG = clampU8(orig[i * 3 + 1] + detailG * amount * 1.8f);
        uint8_t outB = clampU8(orig[i * 3 + 2] + detailB * amount * 1.8f);
        uint8_t a = (pixels[i] >> 24) & 0xFF;

        pixels[i] = (a << 24) | (outB << 16) | (outG << 8) | outR;
    }
}

void applyDepthBokeh(uint32_t* px,int w,int h,const uint8_t* d,float ap,float f){ if(ap>0.01f&&d) lensBlur(px,w,h,d,ap,f); }

static void applyMaskedEnhancement(uint32_t* pixels, int width, int height,
                                 const uint8_t* mask, float amount,
                                 float rBoost, float gBoost, float bBoost,
                                 float contrastBoost) {
    if (amount <= 0.01f || !mask) return;
    int total = width * height;
    for (int i = 0; i < total; ++i) {
        float m = (mask[i] / 255.0f) * amount;
        if (m < 0.02f) continue;
        uint32_t p = pixels[i];
        float r = static_cast<float>(p & 0xFF);
        float g = static_cast<float>((p >> 8) & 0xFF);
        float b = static_cast<float>((p >> 16) & 0xFF);

        float cr = (r - 128.0f) * (1.0f + contrastBoost * m) + 128.0f + rBoost * m;
        float cg = (g - 128.0f) * (1.0f + contrastBoost * m) + 128.0f + gBoost * m;
        float cb = (b - 128.0f) * (1.0f + contrastBoost * m) + 128.0f + bBoost * m;

        uint8_t outR = clampU8(r * (1.0f - m) + cr * m);
        uint8_t outG = clampU8(g * (1.0f - m) + cg * m);
        uint8_t outB = clampU8(b * (1.0f - m) + cb * m);
        uint8_t a = (p >> 24) & 0xFF;
        pixels[i] = (a << 24) | (outB << 16) | (outG << 8) | outR;
    }
}

extern "C" {
JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeFrequencySeparation(
        JNIEnv* env, jobject, jobject bitmap, jbyteArray maskArr, jfloat strength) {
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    jbyte* maskBytes = maskArr ? env->GetByteArrayElements(maskArr, nullptr) : nullptr;
    applyFrequencySeparation(static_cast<uint32_t*>(pixels), info.width, info.height,
                             reinterpret_cast<uint8_t*>(maskBytes), strength);
    if (maskBytes) env->ReleaseByteArrayElements(maskArr, maskBytes, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bitmap);
}

JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeBlemishHeal(
        JNIEnv* env, jobject, jobject bitmap, jint cx, jint cy, jint radius) {
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    applyBlemishHeal(static_cast<uint32_t*>(pixels), info.width, info.height, cx, cy, radius);
    AndroidBitmap_unlockPixels(env, bitmap);
}

JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeLiquifyWarp(
        JNIEnv* env, jobject, jobject srcBitmap, jobject dstBitmap,
        jfloat cx, jfloat cy, jfloat dx, jfloat dy, jfloat radius, jfloat strength) {
    AndroidBitmapInfo srcInfo, dstInfo;
    void* srcPixels = nullptr;
    void* dstPixels = nullptr;
    if (AndroidBitmap_getInfo(env, srcBitmap, &srcInfo) < 0) return;
    if (AndroidBitmap_getInfo(env, dstBitmap, &dstInfo) < 0) return;
    if (AndroidBitmap_lockPixels(env, srcBitmap, &srcPixels) < 0) return;
    if (AndroidBitmap_lockPixels(env, dstBitmap, &dstPixels) < 0) return;

    applyLiquifyWarp(static_cast<uint32_t*>(srcPixels), static_cast<uint32_t*>(dstPixels),
                     srcInfo.width, srcInfo.height, cx, cy, dx, dy, radius, strength);

    AndroidBitmap_unlockPixels(env, dstBitmap);
    AndroidBitmap_unlockPixels(env, srcBitmap);
}

JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeHighPassDetails(
        JNIEnv* env, jobject, jobject bitmap, jfloat amount) {
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    applyHighPassDetails(static_cast<uint32_t*>(pixels), info.width, info.height, amount);
    AndroidBitmap_unlockPixels(env, bitmap);
}

JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeDepthBokeh(
        JNIEnv* env, jobject, jobject bitmap, jbyteArray depthArr, jfloat aperture, jfloat focusDepth) {
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    jbyte* depthBytes = depthArr ? env->GetByteArrayElements(depthArr, nullptr) : nullptr;
    applyDepthBokeh(static_cast<uint32_t*>(pixels), info.width, info.height,
                    reinterpret_cast<uint8_t*>(depthBytes), aperture, focusDepth);
    if (depthBytes) env->ReleaseByteArrayElements(depthArr, depthBytes, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bitmap);
}

JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeApplyEyesPop(
        JNIEnv* env, jobject, jobject bitmap, jbyteArray maskArr, jfloat amount) {
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    jbyte* maskBytes = maskArr ? env->GetByteArrayElements(maskArr, nullptr) : nullptr;
    applyMaskedEnhancement(static_cast<uint32_t*>(pixels), info.width, info.height,
                           reinterpret_cast<uint8_t*>(maskBytes), amount,
                           10.0f, 12.0f, 16.0f, 0.35f);
    if (maskBytes) env->ReleaseByteArrayElements(maskArr, maskBytes, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bitmap);
}

JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeApplyLipsTint(
        JNIEnv* env, jobject, jobject bitmap, jbyteArray maskArr, jfloat amount) {
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    jbyte* maskBytes = maskArr ? env->GetByteArrayElements(maskArr, nullptr) : nullptr;
    applyMaskedEnhancement(static_cast<uint32_t*>(pixels), info.width, info.height,
                           reinterpret_cast<uint8_t*>(maskBytes), amount,
                           22.0f, -6.0f, 2.0f, 0.15f);
    if (maskBytes) env->ReleaseByteArrayElements(maskArr, maskBytes, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bitmap);
}

JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeApplyHairTone(
        JNIEnv* env, jobject, jobject bitmap, jbyteArray maskArr, jfloat amount, jfloat darkness) {
    AndroidBitmapInfo info;
    void* pixels = nullptr;
    if (AndroidBitmap_getInfo(env, bitmap, &info) < 0) return;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) < 0) return;

    jbyte* maskBytes = maskArr ? env->GetByteArrayElements(maskArr, nullptr) : nullptr;
    applyMaskedEnhancement(static_cast<uint32_t*>(pixels), info.width, info.height,
                           reinterpret_cast<uint8_t*>(maskBytes), amount,
                           -darkness * 25.0f, -darkness * 25.0f, -darkness * 22.0f, 0.25f);
    if (maskBytes) env->ReleaseByteArrayElements(maskArr, maskBytes, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bitmap);
}
}

extern "C" JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeLensBlur(JNIEnv* env, jobject, jobject bmp, jbyteArray depth, jbyteArray brush, jint bw, jint bh, jfloatArray prm) {
    AndroidBitmapInfo info; void* px = nullptr;
    if (!depth || AndroidBitmap_getInfo(env, bmp, &info) < 0 || AndroidBitmap_lockPixels(env, bmp, &px) < 0) return;
    jbyte* d = env->GetByteArrayElements(depth, nullptr);
    jbyte* b = brush ? env->GetByteArrayElements(brush, nullptr) : nullptr;
    float p[6]; env->GetFloatArrayRegion(prm, 0, 6, p);
    lensBlurPro((uint32_t*)px, info.width, info.height, (const uint8_t*)d, (const uint8_t*)b, bw, bh, p);
    env->ReleaseByteArrayElements(depth, d, JNI_ABORT);
    if (b) env->ReleaseByteArrayElements(brush, b, JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bmp);
}

extern "C" JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeProRetouch(JNIEnv* env, jobject, jobject bmp, jbyteArray a, jbyteArray b, jbyteArray c, jbyteArray d, jbyteArray e, jbyteArray f, jfloatArray prm) {
    AndroidBitmapInfo info; void* px = nullptr;
    if (AndroidBitmap_getInfo(env, bmp, &info) < 0 || AndroidBitmap_lockPixels(env, bmp, &px) < 0) return;
    jbyteArray arr[6] = {a, b, c, d, e, f}; jbyte* m[6];
    for (int i = 0; i < 6; i++) m[i] = arr[i] ? env->GetByteArrayElements(arr[i], nullptr) : nullptr;
    float p[6]; env->GetFloatArrayRegion(prm, 0, 6, p);
    proRetouch((uint32_t*)px, info.width, info.height, (uint8_t*)m[0], (uint8_t*)m[1], (uint8_t*)m[2], (uint8_t*)m[3], (uint8_t*)m[4], (uint8_t*)m[5], p);
    for (int i = 0; i < 6; i++) if (m[i]) env->ReleaseByteArrayElements(arr[i], m[i], JNI_ABORT);
    AndroidBitmap_unlockPixels(env, bmp);
}

extern "C" JNIEXPORT void JNICALL
Java_com_mix_retouch_core_NativeRetouchEngine_nativeGrade(JNIEnv* env, jobject, jobject bmp, jobject lutBmp, jfloat mix, jfloatArray prm) {
    AndroidBitmapInfo info, li; void* px = nullptr; void* lut = nullptr; int n = 0;
    if (AndroidBitmap_getInfo(env, bmp, &info) < 0 || AndroidBitmap_lockPixels(env, bmp, &px) < 0) return;
    if (lutBmp && AndroidBitmap_getInfo(env, lutBmp, &li) >= 0 && li.format == ANDROID_BITMAP_FORMAT_RGBA_8888) {
        n = (int)(std::cbrt((double)li.width * li.height) + 0.5);
        if (AndroidBitmap_lockPixels(env, lutBmp, &lut) < 0) lut = nullptr;
    }
    float p[11]; env->GetFloatArrayRegion(prm, 0, 11, p);
    grade((uint32_t*)px, info.width, info.height, (const uint32_t*)lut, n, mix, p);
    if (lut) AndroidBitmap_unlockPixels(env, lutBmp);
    AndroidBitmap_unlockPixels(env, bmp);
}
