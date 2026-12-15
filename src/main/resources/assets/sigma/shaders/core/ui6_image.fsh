#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

uniform sampler2D Sampler0;

// A texture clipped to a rounded box. vParam packs the visible fraction of the texture on each axis (a centred crop,
// for "cover" fitting): cropX * 1023 * 1024 + cropY * 1023. The texture is sampled with its mip chain.

void main() {
    float sd = ui6_sd_round_box(vLocal, vHalf, vShape.x);
    float cov = ui6_cover(sd, 1.0);
    if (cov <= 0.0) {
        discard;
    }

    float cx = floor(vParam / 1024.0);
    float cy = vParam - cx * 1024.0;
    vec2 crop = vec2(cx, cy) / 1023.0;
    vec2 uv = vec2(0.5) + vLocal / (2.0 * vHalf) * crop;
    vec4 c = texture(Sampler0, uv) * vColor * ColorModulator;
    fragColor = vec4(c.rgb, c.a * cov);
}
