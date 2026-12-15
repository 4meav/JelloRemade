#version 330
#extension GL_ARB_separate_shader_objects : require

// Dual Kawase downsample: the source is twice the size of the target. Five taps (the centre twice over, four corners).
// UI6_KAWASE_OFFSET is set by the pipeline.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 hp = 0.5 / vec2(textureSize(InSampler, 0));
    vec4 sum = texture(InSampler, texCoord) * 4.0;
    sum += texture(InSampler, texCoord - hp * UI6_KAWASE_OFFSET);
    sum += texture(InSampler, texCoord + hp * UI6_KAWASE_OFFSET);
    sum += texture(InSampler, texCoord + vec2(hp.x, -hp.y) * UI6_KAWASE_OFFSET);
    sum += texture(InSampler, texCoord - vec2(hp.x, -hp.y) * UI6_KAWASE_OFFSET);
    fragColor = vec4(sum.rgb / 8.0, 1.0);
}
