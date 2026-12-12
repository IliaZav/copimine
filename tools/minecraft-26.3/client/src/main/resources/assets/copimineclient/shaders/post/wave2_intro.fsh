#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
layout(location = 0) in vec2 texCoord;
layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};
layout(std140) uniform IntroConfig {
    float InvertStrength;
    float DarknessStrength;
};
layout(location = 0) out vec4 fragColor;

void main() {
    vec4 original = texture(InSampler, texCoord);
    // Same color inversion as vanilla minecraft:post/invert, faded during the scream.
    vec3 color = mix(original.rgb, vec3(1.0) - original.rgb, InvertStrength);
    // A soft iris and peripheral double image follow the authored scream envelope.
    vec2 centered = texCoord * 2.0 - 1.0;
    float edge = smoothstep(0.39, 1.26, length(centered * vec2(0.92, 1.12)));
    float tension = clamp(DarknessStrength * 2.2, 0.0, 1.0);
    float split = tension * edge * InvertStrength;
    vec2 offset = centered * split * 0.008;
    vec3 ghost = vec3(texture(InSampler, clamp(texCoord + offset, 0.0, 1.0)).r,
                      original.g, texture(InSampler, clamp(texCoord - offset, 0.0, 1.0)).b);
    color = mix(color, vec3(1.0) - ghost, 0.32 * split);
    float lid = smoothstep(0.47, 1.02, abs(centered.y) + 0.24 * centered.x * centered.x);
    color *= 1.0 - tension * (0.25 * edge + 0.35 * lid);
    color += vec3(0.08, 0.012, 0.095) * edge * tension * (1.0 - lid);
    fragColor = vec4(color * (1.0 - DarknessStrength), 1.0);
}
