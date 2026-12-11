#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:gui_common.glsl>

// Jello's floating panel (1.16 floating_corner.png / floating_border.png) at framebuffer resolution.
// texCoord0 is the offset from the panel's inner rectangle in units of the corner radius: the panel
// edge is at length 1, its drop shadow reaches 2.6 radii further. The color is the panel's; the
// shadow is black with the textures' alpha profile, both scaled by the color's alpha.

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec2 fbPos;
layout(location = 3) flat in vec4 scissorRect;
layout(location = 4) flat in float alphaTest;

layout(location = 0) out vec4 fragColor;

// floating_border.png alpha (/255) at 0.5, 1.5, ... 25.5 texels outside the edge; the radius is 10 texels.
const float SHADOW[26] = float[](13.0, 13.0, 12.0, 11.0, 10.0, 9.0, 9.0, 8.0, 7.0, 6.0, 6.0, 5.0, 5.0,
                                 4.0, 4.0, 3.0, 3.0, 2.0, 2.0, 2.0, 2.0, 1.0, 1.0, 1.0, 1.0, 1.0);

float shadowAlpha(float texels) {
    if (texels >= 26.0) {
        return 0.0;
    }
    float f = clamp(texels - 0.5, 0.0, 25.0);
    int k = int(f);
    return mix(SHADOW[k], SHADOW[min(k + 1, 25)], f - float(k)) / 255.0;
}

void main() {
    // Derivatives before any discard.
    float len = length(texCoord0);
    float radiiPerPx = length(vec2(dFdx(len), dFdy(len)));
    if (!sigma_inside_scissor(fbPos, scissorRect)) {
        discard;
    }

    float dist = len - 1.0;
    // floating_corner.png's quarter disc has radius 10.3 texels against the border texture's straight edge at 10,
    // so 1.16 corners bulge 0.3 px: the corner cells (both coordinates off the panel) use that radius.
    float edge = len - (texCoord0.x > 0.0 && texCoord0.y > 0.0 ? 1.03 : 1.0);
    float coverage = radiiPerPx > 0.0 ? clamp(0.5 - edge / radiiPerPx, 0.0, 1.0) : (edge <= 0.0 ? 1.0 : 0.0);
    float shadow = shadowAlpha(max(dist, 0.0) * 10.0);
    float alpha = coverage + (1.0 - coverage) * shadow;
    vec3 rgb = alpha > 0.0 ? vertexColor.rgb * (coverage / alpha) : vec3(0.0);
    vec4 color = vec4(rgb, alpha * vertexColor.a) * ColorModulator;
    if (!sigma_alpha_test(color.a, alphaTest)) {
        discard;
    }
    fragColor = color;
}
