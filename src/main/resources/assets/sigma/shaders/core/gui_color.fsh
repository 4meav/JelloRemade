#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <sigma:gui_common.glsl>

layout(location = 0) in vec4 vertexColor;
layout(location = 1) in vec2 fbPos;
layout(location = 2) flat in vec4 scissorRect;
layout(location = 3) flat in float alphaTest;

layout(location = 0) out vec4 fragColor;

void main() {
    if (!sigma_inside_scissor(fbPos, scissorRect)) {
        discard;
    }
    vec4 color = vertexColor * ColorModulator;
    if (!sigma_gui_test(color.a, alphaTest)) {
        discard;
    }
#ifdef SIGMA_GUI_MASK_WRITE
    fragColor = vec4(1.0);
#else
    fragColor = color;
#endif
}
