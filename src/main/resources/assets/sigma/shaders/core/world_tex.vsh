#version 330
#extension GL_ARB_separate_shader_objects : require

// Sigma GL 1.x world mode: positions arrive already in clip space (transformed and line-expanded on the CPU).
// UV3 = (clip w, packed alpha test).

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in vec2 UV3;

layout(location = 0) out vec4 vertexColor;
layout(location = 1) out vec2 texCoord0;
layout(location = 2) flat out float alphaTest;

void main() {
    gl_Position = vec4(Position, UV3.x);
    vertexColor = Color;
    texCoord0 = UV0;
    alphaTest = UV3.y;
}
