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

// Distance-field glyphs (compat.gl.DistanceFieldFont): the packed alpha-test value carries 128 on top, and the
// texel alpha is a distance to the glyph outline: 0.5 on it, +-0.5 at SIGMA_FIELD_SPREAD texels inside / outside.
// Coverage is the mean of 2 x 2 sub-pixel samples, each with a half-pixel ramp, so strokes thinner than a pixel
// (small or shrunk text) keep their weight. Takes the flag off packedState.
#define SIGMA_FIELD_SPREAD 6.0

vec4 sigma_texel(sampler2D tex, vec2 uv, inout float packedState) {
    vec4 texel = texture(tex, uv);
    vec2 dx = dFdx(uv);
    vec2 dy = dFdy(uv);
    // Legacy GL_CLAMP (compat.gl.CompatTexture#stateFlags): sampled clamp-to-edge, a LINEAR sample within half a texel
    // of an edge takes the transparent border's share. Flags 256 S, 512 T, 1024 only minified, 2048 only magnified.
    if (packedState > 255.5) {
        int flags = int(floor(packedState / 256.0 + 0.001));
        packedState -= float(flags) * 256.0;
        vec2 size = vec2(textureSize(tex, 0));
        bool minified = max(length(dx * size), length(dy * size)) > 1.0;
        if (!((flags & 4) != 0 && !minified) && !((flags & 8) != 0 && minified)) {
            vec2 st = clamp(uv, 0.0, 1.0) * size;
            vec2 border = max(0.5 - st, 0.0) + max(st - (size - 0.5), 0.0);
            texel *= ((flags & 1) != 0 ? 1.0 - border.x : 1.0) * ((flags & 2) != 0 ? 1.0 - border.y : 1.0);
        }
    }
    if (packedState > 127.5) {
        packedState -= 128.0;
        vec2 texels = vec2(textureSize(tex, 0));
        float texelsPerPixel = 0.5 * (length(dx * texels) + length(dy * texels));
        float halfPixel = max(0.5 * texelsPerPixel / (2.0 * SIGMA_FIELD_SPREAD), 1.0 / 255.0);
        float coverage = 0.0;
        for (int i = 0; i < 4; i++) {
            vec2 offset = vec2(i % 2 == 0 ? -0.25 : 0.25, i < 2 ? -0.25 : 0.25);
            float field = textureLod(tex, uv + offset.x * dx + offset.y * dy, 0.0).a;
            coverage += clamp((field - 0.5) / halfPixel + 0.5, 0.0, 1.0);
        }
        texel.a = 0.25 * coverage;
    }
    return texel;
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
