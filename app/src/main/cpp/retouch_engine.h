#pragma once
#include <jni.h>
#include <cstdint>

void applyFrequencySeparation(uint32_t* pixels, int width, int height,
                              const uint8_t* skinMask, float strength);

void applyLiquifyWarp(uint32_t* src, uint32_t* dst, int width, int height,
                      float cx, float cy, float dx, float dy, float radius, float strength);

void applyBlemishHeal(uint32_t* pixels, int width, int height,
                      int cx, int cy, int radius);

void applyHighPassDetails(uint32_t* pixels, int width, int height, float amount);

void applyDepthBokeh(uint32_t* pixels, int width, int height,
                     const uint8_t* depthMap, float aperture, float focusDepth);
