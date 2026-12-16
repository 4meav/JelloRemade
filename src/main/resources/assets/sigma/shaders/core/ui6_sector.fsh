#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

// A slice of a ring with flat ends and, optionally, rounded corners. vShape = (inner radius, outer radius), vExtra =
// (angle of the slice's middle clockwise from up, half sweep), radians; a half sweep of pi is the whole ring.
// vParam = corner radius.

void main() {
    // Turn the point so the slice's middle points up (y up here), and fold it onto the right half.
    float s = sin(vExtra.x);
    float c = cos(vExtra.x);
    vec2 q = vec2(vLocal.x, -vLocal.y);
    vec2 r = vec2(q.x * c - q.y * s, q.x * s + q.y * c);
    r.x = abs(r.x);
    float dist = length(r);
    float corner = vParam;
    // Both distances are of the slice shrunk by the corner radius, positive outside: from the two circles...
    float ring = dist - (vShape.y - corner);
    if (vShape.x > 0.0) {
        ring = max(ring, vShape.x + corner - dist);
    }

    // ...and from the flat end, the radius at the half sweep.
    float side = -1.0e5;
    if (vExtra.y < 3.14159) {
        vec2 along = vec2(sin(vExtra.y), cos(vExtra.y));
        float across = r.x * along.y - r.y * along.x;
        side = (dot(r, along) > 0.0 ? across : sign(across) * dist) + corner;
    }

    float d = length(max(vec2(ring, side), vec2(0.0))) + min(max(ring, side), 0.0) - corner;
    float cov = ui6_cover(d, 1.0);
    if (cov <= 0.0) {
        discard;
    }

    vec4 color = vColor * ColorModulator;
    fragColor = vec4(color.rgb, color.a * cov);
}
