#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

uniform sampler2D Sampler0;

// Glyphs from a per-size atlas (white, with the coverage in alpha), placed on whole framebuffer pixels: the colour
// times the coverage. vLocal is the atlas coordinate.

void main() {
    vec4 color = vColor * ColorModulator;
    float alpha = color.a * texture(Sampler0, vLocal).a;
    if (alpha <= 0.002) {
        discard;
    }

    fragColor = vec4(color.rgb, alpha);
}
