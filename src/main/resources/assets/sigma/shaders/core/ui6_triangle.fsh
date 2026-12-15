#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

// A filled triangle. The corners relative to the quad's centre, px: vHalf, vShape and vExtra; vParam grows the shape
// with rounded corners.

void main() {
    vec2 p0 = vHalf;
    vec2 p1 = vShape;
    vec2 p2 = vExtra;
    vec2 e0 = p1 - p0, e1 = p2 - p1, e2 = p0 - p2;
    vec2 v0 = vLocal - p0, v1 = vLocal - p1, v2 = vLocal - p2;
    vec2 q0 = v0 - e0 * clamp(dot(v0, e0) / max(dot(e0, e0), 1.0e-6), 0.0, 1.0);
    vec2 q1 = v1 - e1 * clamp(dot(v1, e1) / max(dot(e1, e1), 1.0e-6), 0.0, 1.0);
    vec2 q2 = v2 - e2 * clamp(dot(v2, e2) / max(dot(e2, e2), 1.0e-6), 0.0, 1.0);
    float winding = sign(e0.x * e2.y - e0.y * e2.x);
    vec2 d = min(min(vec2(dot(q0, q0), winding * (v0.x * e0.y - v0.y * e0.x)),
                     vec2(dot(q1, q1), winding * (v1.x * e1.y - v1.y * e1.x))),
                 vec2(dot(q2, q2), winding * (v2.x * e2.y - v2.y * e2.x)));
    float sd = -sqrt(d.x) * sign(d.y) - vParam;
    float cov = ui6_cover(sd, 1.0);
    if (cov <= 0.0) {
        discard;
    }

    vec4 color = vColor * ColorModulator;
    fragColor = vec4(color.rgb, color.a * cov);
}
