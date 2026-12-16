#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:ui6_common.glsl>
#include <sigma:ui6_varyings.glsl>

// Jello Atlas HUD: triangles with a per-vertex colour (gradients, anti-aliasing fringes), optionally textured, clipped by a
// rounded box. Uses core/ui6.vsh: vLocal is the position from the mask centre in px, vHalf the mask half size, vShape.x
// the mask corner radius, vUv the texture coordinate, vParam the mode (0 solid, 1 textured).

uniform sampler2D Sampler0;

void main() {
    float sd = ui6_sd_round_box(vLocal, vHalf, vShape.x);
    float cov = ui6_cover(sd, 1.0);
    if (cov <= 0.0) {
        discard;
    }

    vec4 c = vColor;
    if (vParam > 0.5) {
        c *= texture(Sampler0, vUv);
    }

    c *= ColorModulator;
    fragColor = vec4(c.rgb, c.a * cov);
}
