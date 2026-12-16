#version 330
#extension GL_ARB_separate_shader_objects : require

// Jello UI 6 world canvas (Ui6World): positions arrive already in clip space (transformed and line-expanded on the CPU).
// UV3 = (clip w, fragment flags). UV0 = the texture coordinate, or for lines (distance from the centre, half width) in px.

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in vec2 UV3;

layout(location = 0) out vec4 vColor;
layout(location = 1) out vec2 vUv;
// A line's distance is linear on screen, not in the world.
layout(location = 2) noperspective out vec2 vLine;
layout(location = 3) flat out float vFlags;

void main() {
    gl_Position = vec4(Position, UV3.x);
    vColor = Color;
    vUv = UV0;
    vLine = UV0;
    vFlags = UV3.y;
}
