#version 330
#extension GL_ARB_separate_shader_objects : require

// Dual Kawase upsample: the source is half the size of the target. Eight taps in a ring (the diagonals twice over).
// UI6_KAWASE_OFFSET is set by the pipeline.

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec2 hp = 0.5 / vec2(textureSize(InSampler, 0));
    vec4 sum = texture(InSampler, texCoord + vec2(-hp.x * 2.0, 0.0) * UI6_KAWASE_OFFSET);
    sum += texture(InSampler, texCoord + vec2(-hp.x, hp.y) * UI6_KAWASE_OFFSET) * 2.0;
    sum += texture(InSampler, texCoord + vec2(0.0, hp.y * 2.0) * UI6_KAWASE_OFFSET);
    sum += texture(InSampler, texCoord + vec2(hp.x, hp.y) * UI6_KAWASE_OFFSET) * 2.0;
    sum += texture(InSampler, texCoord + vec2(hp.x * 2.0, 0.0) * UI6_KAWASE_OFFSET);
    sum += texture(InSampler, texCoord + vec2(hp.x, -hp.y) * UI6_KAWASE_OFFSET) * 2.0;
    sum += texture(InSampler, texCoord + vec2(0.0, -hp.y * 2.0) * UI6_KAWASE_OFFSET);
    sum += texture(InSampler, texCoord + vec2(-hp.x, -hp.y) * UI6_KAWASE_OFFSET) * 2.0;
    fragColor = vec4(sum.rgb / 12.0, 1.0);
}
