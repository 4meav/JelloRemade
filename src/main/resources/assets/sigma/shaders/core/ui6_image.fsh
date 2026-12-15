#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

uniform sampler2D Sampler0;

// A texture clipped to a rounded box. vParam packs the visible fraction of the texture on each axis (the crop, for
// "cover" fitting and sub-regions): cropX * 4095 * 4096 + cropY * 4095. vExtra moves the crop's centre from the
// texture's centre. The texture is sampled with its mip chain.

void main() {
    float sd = ui6_sd_round_box(vLocal, vHalf, vShape.x);
    float cov = ui6_cover(sd, 1.0);
    if (cov <= 0.0) {
        discard;
    }

    float cx = floor(vParam / 4096.0);
    float cy = vParam - cx * 4096.0;
    vec2 crop = vec2(cx, cy) / 4095.0;
    vec2 uv = vec2(0.5) + vExtra + vLocal / (2.0 * vHalf) * crop;
    vec4 c = texture(Sampler0, uv) * vColor * ColorModulator;
    fragColor = vec4(c.rgb, c.a * cov);
}
