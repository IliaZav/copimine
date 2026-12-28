#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(std140) uniform EuphoriaConfig { vec4 Grade; };
layout(std140) uniform CopimineTripEnvelope { vec4 GradeTime; };
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// A still, restrained vibrance grade. Keep deep shadows neutral and the view geometry unwarped.
void main() {
    vec4 raw = texture(InSampler, texCoord);
    vec3 rgb = raw.rgb;
    float y = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    float c = max(rgb.r, max(rgb.g, rgb.b)) - min(rgb.r, min(rgb.g, rgb.b));
    float envelope = smoothstep(0.03, 0.27, y) * (1.0 - 0.7 * smoothstep(0.77, 1.0, y));
    vec3 vivid = vec3(y) + (rgb - vec3(y)) * (1.0 + Grade.x * envelope * (1.0 - c));
    float warm = c * envelope;
    vivid += vec3(Grade.y, 0.0, -Grade.z) * warm;
    fragColor = vec4(clamp(mix(raw.rgb,vivid,clamp(GradeTime.x*GradeTime.z,0.0,1.33)),0.0,1.0), raw.a);
}
