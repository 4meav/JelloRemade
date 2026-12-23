#version 330
#extension GL_ARB_separate_shader_objects : require

// A plain copy of the screen, top row first (the framebuffer's first row is the bottom one).

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    fragColor = vec4(texture(InSampler, vec2(texCoord.x, 1.0 - texCoord.y)).rgb, 1.0);
}
