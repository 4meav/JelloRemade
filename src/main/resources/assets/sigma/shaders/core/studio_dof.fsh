#version 330
#extension GL_ARB_separate_shader_objects : require

// Depth of field: a golden-angle disc gather, each sample weighted by whether its own blur reaches this pixel.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(std140) uniform DofInfo {
    vec4 Lens;   // focus distance (blocks), largest blur radius (px), depth a, depth b
    vec4 Texel;  // 1 / width, 1 / height
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

float distanceAt(vec2 uv) {
    float d = texture(Sampler1, uv).r - Lens.z;
    if (abs(d) < 1.0e-7) {
        return 4096.0;
    }
    float z = Lens.w / d;
    return z <= 0.0 ? 4096.0 : min(z, 4096.0);
}

float blurAt(float dist) {
    return clamp(abs(dist - Lens.x) / max(dist, 0.001), 0.0, 1.0) * Lens.y;
}

void main() {
    float centerDistance = distanceAt(texCoord);
    float centerBlur = blurAt(centerDistance);
    vec3 sum = texture(Sampler0, texCoord).rgb;
    float total = 1.0;
    for (int i = 1; i < 64; i++) {
        float radius = sqrt(float(i) / 64.0) * Lens.y;
        float angle = float(i) * 2.39996323;
        vec2 uv = texCoord + vec2(cos(angle), sin(angle)) * radius * Texel.xy;
        float sampleDistance = distanceAt(uv);
        float sampleBlur = blurAt(sampleDistance);
        if (sampleDistance > centerDistance) {
            sampleBlur = min(sampleBlur, centerBlur * 2.0);
        }
        float w = smoothstep(radius - 0.75, radius + 0.75, sampleBlur);
        sum += mix(sum / total, texture(Sampler0, uv).rgb, w);
        total += 1.0;
    }
    fragColor = vec4(sum / total, 1.0);
}
