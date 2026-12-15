#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

// Soft shadow of a rounded box: a Gaussian-blurred edge, 0.5 on the outline. vShape is (radius, sigma), vHalf the half
// size of the shadow shape (the card grown by the spread), vExtra the shadow's offset from its card (px) and vParam the
// spread (px).
//
// Like a CSS box-shadow, it is cut away inside the card it belongs to, so a see-through card (glass) does not show it.

void main() {
    float sigma = max(vShape.y, 0.5);
    float sd = ui6_sd_round_box(vLocal, vHalf, vShape.x);
    float a = 0.5 - 0.5 * ui6_erf(sd / (sigma * 1.41421356));

    // The card sits at minus the offset from the shadow's centre.
    float spread = vParam;
    float sdCard = ui6_sd_round_box(vLocal + vExtra, max(vHalf - vec2(spread), vec2(0.0)), max(vShape.x - spread, 0.0));
    a *= 1.0 - ui6_cover(sdCard, 1.0);

    vec4 color = vColor * ColorModulator;
    float alpha = color.a * a;
    if (alpha <= 0.002) {
        discard;
    }

    fragColor = vec4(color.rgb, alpha);
}
