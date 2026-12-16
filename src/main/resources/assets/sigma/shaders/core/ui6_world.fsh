#version 330
#extension GL_ARB_separate_shader_objects : require

// Jello UI 6 world canvas. Flags: 0 solid, 1 textured, 2 line, plus 4 when the fragment must stay outside Ui6Mask.
// UI6_WORLD_MASK (the mask pass) writes coverage instead of a color.

#ifndef UI6_WORLD_MASK
uniform sampler2D Sampler0;
uniform sampler2D Ui6Mask;
#endif

layout(location = 0) in vec4 vColor;
layout(location = 1) in vec2 vUv;
layout(location = 2) noperspective in vec2 vLine;
layout(location = 3) flat in float vFlags;

layout(location = 0) out vec4 fragColor;

void main() {
    int flags = int(vFlags + 0.5);
    int kind = flags & 3;
    float coverage = kind == 2 ? clamp(vLine.y + 0.5 - abs(vLine.x), 0.0, 1.0) : 1.0;
#ifdef UI6_WORLD_MASK
    if (coverage < 0.5) {
        discard;
    }
    fragColor = vec4(1.0);
#else
    if ((flags & 4) != 0 && texelFetch(Ui6Mask, ivec2(gl_FragCoord.xy), 0).a > 0.5) {
        discard;
    }
    vec4 color = vColor;
    if (kind == 1) {
        color *= texture(Sampler0, vUv);
    }
    color.a *= coverage;
    if (color.a <= 0.0) {
        discard;
    }
    fragColor = color;
#endif
}
