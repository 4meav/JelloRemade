#ifndef SIGMA_WORLD_COMMON_GLSL
#define SIGMA_WORLD_COMMON_GLSL

#include <sigma:gui_common.glsl>

// World mode packs the GL alpha test (func * 4 + ref, see gui_common.glsl) plus the stencil emulation mode times 32:
// 0 none, 1 pass where the mask is set, 2 pass where the mask is clear. Mask-write pipelines (SIGMA_MASK_WRITE)
// output the mask value instead of a color.

#ifdef SIGMA_MASK_TEST
uniform sampler2D SigmaMask;
#endif

// Returns false when the fragment must be discarded.
bool sigma_world_test(float alpha, float packedState) {
    int maskMode = int(floor(packedState / 32.0 + 0.001));
    if (!sigma_alpha_test(alpha, packedState - float(maskMode) * 32.0)) {
        return false;
    }
#ifdef SIGMA_MASK_TEST
    bool maskSet = texelFetch(SigmaMask, ivec2(gl_FragCoord.xy), 0).a > 0.5;
    if (maskMode == 1 && !maskSet) return false;
    if (maskMode == 2 && maskSet) return false;
#endif
    return true;
}

#endif
