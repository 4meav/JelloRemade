#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

// A ring segment with round caps (Inigo Quilez's arc distance). vShape = (radius of the middle of the stroke, half the
// stroke width), vExtra = (angle of the arc's middle clockwise from up, half sweep), radians.

void main() {
    float s = sin(vExtra.x);
    float c = cos(vExtra.x);
    // Turn the point so the arc's middle points up (y up here).
    vec2 q = vec2(vLocal.x, -vLocal.y);
    vec2 r = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
    r.x = abs(r.x);
    vec2 edge = vec2(sin(vExtra.y), cos(vExtra.y));
    float d = edge.y * r.x > edge.x * r.y ? length(r - edge * vShape.x) : abs(length(r) - vShape.x);
    float cov = ui6_cover(d - vShape.y, 1.0);
    if (cov <= 0.0) {
        discard;
    }

    vec4 color = vColor * ColorModulator;
    fragColor = vec4(color.rgb, color.a * cov);
}
