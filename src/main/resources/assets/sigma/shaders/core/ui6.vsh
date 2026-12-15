#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

// Jello UI 6 vertex shader, shared by every UI 6 GUI pipeline. See include/ui6_common.glsl for what each attribute
// carries. The ints are fixed point and become the flat floats the fragment shaders use.

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;
layout(location = 5) in vec2 UV3;
layout(location = 6) in float LineWidth;

layout(location = 0) out vec4 vColor;
layout(location = 1) out vec2 vLocal;
layout(location = 2) flat out vec2 vHalf;
layout(location = 3) flat out vec2 vShape;
layout(location = 4) out vec2 vUv;
layout(location = 5) flat out vec2 vExtra;
layout(location = 6) flat out float vParam;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    vColor = Color;
    vLocal = UV0;
    vHalf = vec2(UV1) / 8.0;
    vShape = vec2(UV2) / 16.0;
    vUv = UV3;
    vExtra = UV3;
    vParam = LineWidth;
}
