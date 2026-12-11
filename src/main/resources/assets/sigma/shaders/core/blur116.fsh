#version 330
#extension GL_ARB_separate_shader_objects : require

// 1.16's "blur" post program (screen blur and HQ in-game blur): an unweighted box of 2 * Radius + 1 texels along
// BlurDir, sampled at texel centres; the output alpha is the sum of the alphas.

uniform sampler2D InSampler;

layout(std140) uniform SigmaBlur {
    vec2 BlurDir;
    float Radius;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 texelStep = BlurDir / vec2(textureSize(InSampler, 0));
    vec4 sum = vec4(0.0);
    for (float r = -Radius; r <= Radius; r += 1.0) {
        sum += texture(InSampler, texCoord + texelStep * r);
    }

    fragColor = vec4(sum.rgb / (Radius * 2.0 + 1.0), sum.a);
}
