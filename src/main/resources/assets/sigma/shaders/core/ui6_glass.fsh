#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

uniform sampler2D Sampler0;

// Glass over the world: the blurred backdrop (Sampler0, vUv is where this pixel sits in it) with its saturation
// raised, tinted, with a lit edge. vColor is the tint colour and the card's overall opacity; vShape is
// (radius, border width). vParam packs three bytes: tint strength, border alpha, saturation * 128.

void main() {
    float sd = ui6_sd_round_box(vLocal, vHalf, vShape.x);
    float cov = ui6_cover(sd, 1.0);
    if (cov <= 0.0) {
        discard;
    }

    int pk = int(vParam + 0.5);
    float tintStrength = float(pk & 255) / 255.0;
    float borderAlpha = float((pk >> 8) & 255) / 255.0;
    float saturation = float((pk >> 16) & 255) / 128.0;

    // 0 at the top edge of the card, 1 at the bottom.
    float t = clamp(0.5 + vLocal.y / (2.0 * max(vHalf.y, 1.0)), 0.0, 1.0);

    vec3 bg = texture(Sampler0, vUv).rgb;
    float luma = dot(bg, vec3(0.299, 0.587, 0.114));
    bg = mix(vec3(luma), bg, saturation);
    // Bright worlds (snow, sky, sand) would leave light text on a pale card: pull bright backdrops down so the card keeps
    // contrast. Darker backdrops are untouched.
    // Jello 5 glass leaves them bright, as its panels were: it says so with a negative border width.
    bg *= 1.0 - (vShape.y < -0.5 ? 0.0 : 0.5) * smoothstep(0.45, 0.95, luma);

    // The tint is stronger at the top, like the launcher's glass gradient.
    float k = clamp(tintStrength * mix(1.3, 0.7, t), 0.0, 1.0);
    vec3 rgb = mix(bg, vColor.rgb, k);

    // The lit edge: a ring inside the outline, brighter towards the top, plus a thin highlight along the top edge.
    float bw = vShape.y;
    float ring = bw > 0.0 ? ui6_cover(sd, 1.0) - ui6_cover(sd + bw, 1.0) : 0.0;
    float top = 1.0 - smoothstep(0.0, 2.0, vLocal.y + vHalf.y);
    float edge = ring * borderAlpha * mix(1.0, 0.35, t) + top * borderAlpha * 0.7 * cov;
    rgb = mix(rgb, vec3(1.0), clamp(edge, 0.0, 1.0));

    float alpha = cov * vColor.a * ColorModulator.a;
    fragColor = vec4(rgb, alpha);
}
