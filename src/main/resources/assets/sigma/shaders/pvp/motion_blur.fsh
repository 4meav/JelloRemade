#version 330
#extension GL_ARB_separate_shader_objects : require

// Motion Blur: the current frame mixed with the previous (already blended) frame. Factor is the previous frame's weight.

uniform sampler2D InSampler;
uniform sampler2D PrevSampler;

layout(std140) uniform SigmaPvpBlur {
    float Factor;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 current = texture(InSampler, texCoord);
    vec4 previous = texture(PrevSampler, texCoord);
    fragColor = vec4(mix(current.rgb, previous.rgb, Factor), current.a);
}
