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
    float state = alphaTest;
    vec4 color = sigma_texel(Sampler0, texCoord0, state) * vertexColor * ColorModulator;
    if (!sigma_gui_test(color.a, state)) {
        discard;
    }
    fragColor = color;
}
