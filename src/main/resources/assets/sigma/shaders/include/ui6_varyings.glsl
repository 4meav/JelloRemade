#ifndef SIGMA_UI6_VARYINGS_GLSL
#define SIGMA_UI6_VARYINGS_GLSL

// The fragment-stage interface of core/ui6.vsh. Every UI 6 fragment shader declares all of it, so the stages always
// match location for location; a shader just leaves the inputs it does not use alone.
layout(location = 0) in vec4 vColor;
layout(location = 1) in vec2 vLocal;
layout(location = 2) flat in vec2 vHalf;
layout(location = 3) flat in vec2 vShape;
layout(location = 4) in vec2 vUv;
layout(location = 5) flat in vec2 vExtra;
layout(location = 6) flat in float vParam;

layout(location = 0) out vec4 fragColor;

#endif
