#ifndef SIGMA_GUI_COMMON_GLSL
#define SIGMA_GUI_COMMON_GLSL

// Shared fragment logic for the Sigma GL 1.x compat pipelines.
//
// Scissor: the vertex carries its own framebuffer-pixel position (top-left origin) in UV3 and the
// active scissor rect (x0, y0, x1, y1, framebuffer px, top-left origin) in UV1/UV2. Testing the
// interpolated position keeps 1-px granularity on every backend without relying on gl_FragCoord.
//
// Alpha test: GL 1.x glAlphaFunc packed per vertex as func * 4 + ref, func in
// 0 NEVER, 1 LESS, 2 EQUAL, 3 LEQUAL, 4 GREATER, 5 NOTEQUAL, 6 GEQUAL, 7 ALWAYS.

bool sigma_inside_scissor(vec2 fbPos, vec4 rect) {
    return fbPos.x >= rect.x && fbPos.y >= rect.y && fbPos.x < rect.z && fbPos.y < rect.w;
}

bool sigma_alpha_test(float alpha, float packedAlphaTest) {
    int func = int(floor(packedAlphaTest / 4.0 + 0.001));
    float ref = clamp(packedAlphaTest - float(func) * 4.0, 0.0, 1.0);
    if (func == 0) return false;
    if (func == 1) return alpha < ref;
    if (func == 2) return alpha == ref;
    if (func == 3) return alpha <= ref;
    if (func == 4) return alpha > ref;
    if (func == 5) return alpha != ref;
    if (func == 6) return alpha >= ref;
    return true;
}

// GUI stencil emulation (SIGMA_GUI_MASK_TEST pipelines): the mask texture is Sampler1, and the alpha-test value
// carries the test times 32 on top: 1 pass where the mask is set, 2 pass where it is clear.
#ifdef SIGMA_GUI_MASK_TEST
uniform sampler2D Sampler1;
#endif

bool sigma_gui_test(float alpha, float packedState) {
    int maskMode = int(floor(packedState / 32.0 + 0.001));
    if (!sigma_alpha_test(alpha, packedState - float(maskMode) * 32.0)) {
        return false;
    }
#ifdef SIGMA_GUI_MASK_TEST
    bool maskSet = texelFetch(Sampler1, ivec2(gl_FragCoord.xy), 0).a > 0.5;
    if (maskMode == 1 && !maskSet) return false;
    if (maskMode == 2 && maskSet) return false;
#endif
    return true;
}

#endif
