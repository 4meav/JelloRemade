#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

// Rounded box with fill and an inside border, at framebuffer resolution. Circles are boxes whose radius is half the
// size; lines are boxes drawn in a rotated frame. vParam is the edge feather in px (1 when unset).

void main() {
    float feather = vParam > 0.0 ? vParam : 1.0;
    float sd = ui6_sd_round_box(vLocal, vHalf, vShape.x);
    float coverOuter = ui6_cover(sd, feather);
    if (coverOuter <= 0.0) {
        discard;
    }

    vec4 fill = vColor * ColorModulator;
    vec4 ring = ui6_unpack_color(vExtra) * ColorModulator;
    float bw = vShape.y;
    float coverInner = bw > 0.0 ? ui6_cover(sd + bw, feather) : 1.0;

    // The fill over the border ring, blended premultiplied, then back to straight alpha for the blend state.
    vec4 pf = vec4(fill.rgb * fill.a, fill.a);
    vec4 pr = vec4(ring.rgb * ring.a, ring.a);
    vec4 p = mix(pr, pf, coverInner) * coverOuter;
    if (p.a <= 0.0) {
        discard;
    }

    fragColor = vec4(p.rgb / p.a, p.a);
}
