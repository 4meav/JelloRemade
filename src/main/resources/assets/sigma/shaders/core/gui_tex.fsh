#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:gui_common.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) in vec2 fbPos;
layout(location = 3) flat in vec4 scissorRect;
layout(location = 4) flat in float alphaTest;

layout(location = 0) out vec4 fragColor;

void main() {
    if (!sigma_inside_scissor(fbPos, scissorRect)) {
        discard;
    }
    // GL_MODULATE: texel * primary color.
    vec4 color = texture(Sampler0, texCoord0) * vertexColor * ColorModulator;
    if (!sigma_alpha_test(color.a, alphaTest)) {
        discard;
    }
    fragColor = color;
}
