#version 330
#extension GL_ARB_separate_shader_objects : require

// Color Saturation: saturation and contrast of InSampler. Saturation 1 and Contrast 1 is an exact copy (the post
// helper uses that as its blit).

uniform sampler2D InSampler;

layout(std140) uniform SigmaPvpGrade {
    float Saturation;
    float Contrast;
};

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

void main() {
    vec4 color = texture(InSampler, texCoord);
    float luma = dot(color.rgb, vec3(0.2126, 0.7152, 0.0722));
    vec3 rgb = mix(vec3(luma), color.rgb, Saturation);
    rgb = (rgb - 0.5) * Contrast + 0.5;
    fragColor = vec4(clamp(rgb, 0.0, 1.0), color.a);
}
