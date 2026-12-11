#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:world_common.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 texCoord0;
layout(location = 2) flat in float alphaTest;

layout(location = 0) out vec4 fragColor;

void main() {
    // GL_MODULATE: texel * primary color.
    float state = alphaTest;
    vec4 color = sigma_texel(Sampler0, texCoord0, state) * vertexColor * ColorModulator;
    if (!sigma_world_test(color.a, state)) {
        discard;
    }
#ifdef SIGMA_MASK_WRITE
    fragColor = vec4(1.0);
#else
    fragColor = color;
#endif
}
