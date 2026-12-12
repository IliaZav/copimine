#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;
uniform sampler2D DepthSampler;
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;
layout(std140) uniform Wave5VolumeConfig {
    vec4 InvClip0; vec4 InvClip1; vec4 InvClip2; vec4 InvClip3;
    vec4 InvView0; vec4 InvView1; vec4 InvView2; vec4 InvView3;
    vec4 EyeTime; vec4 SafeMin; vec4 SafeMax; vec4 VolumeState;
    vec4 ArenaMin; vec4 ArenaMax;
    vec4 Guide0; vec4 Guide1; vec4 Guide2; vec4 Guide3;
    vec4 Guide4; vec4 Guide5; vec4 Guide6; vec4 Guide7;
};

float hash31(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.yzx + 33.33);
    return fract((p.x + p.y) * p.z);
}
float cloudNoise(vec3 p) {
    vec3 cell = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash31(cell), hash31(cell+vec3(1,0,0)), f.x),
                   mix(hash31(cell+vec3(0,1,0)), hash31(cell+vec3(1,1,0)), f.x), f.y),
               mix(mix(hash31(cell+vec3(0,0,1)), hash31(cell+vec3(1,0,1)), f.x),
                   mix(hash31(cell+vec3(0,1,1)), hash31(cell+vec3(1,1,1)), f.x), f.y), f.z);
}
// Near silhouettes and ground remain spatially readable; dense eddies build with distance.
float distanceDensityGain(float distanceAlongRay) {
    return smoothstep(1.15, 3.85, distanceAlongRay);
}
// Signed world-space guide columns are luminous through smoke, but real depth still occludes them.
float guideGlow(vec3 origin, vec3 direction, float sceneDistance) {
    vec4 guides[8] = vec4[8](Guide0, Guide1, Guide2, Guide3, Guide4, Guide5, Guide6, Guide7);
    float light = 0.0;
    float horizontalRay = dot(direction.xz, direction.xz);
    if (horizontalRay < 0.00001) return 0.0;
    for (int i = 0; i < 8; ++i) {
        vec4 guide = guides[i];
        if (guide.w <= 0.0) continue;
        float travel = dot(guide.xz - origin.xz, direction.xz) / horizontalRay;
        if (travel < 0.0 || travel > sceneDistance) continue;
        vec3 nearest = origin + direction * travel;
        float radial = 1.0 - smoothstep(0.045, 0.24, length(nearest.xz - guide.xz));
        float vertical = smoothstep(guide.y - 0.1, guide.y + 0.12, nearest.y)
                * (1.0 - smoothstep(guide.y + 2.6, guide.y + 3.1, nearest.y));
        float wisps = 0.7 + 0.3 * sin(nearest.y * 11.0 - EyeTime.w * 2.1 + guide.x * 0.3);
        light = max(light, radial * vertical * wisps * guide.w);
    }
    return light;
}
vec2 axisSpan(float origin, float direction, float low, float high) {
    if (abs(direction) < 0.00001) return origin < low || origin > high
            ? vec2(1.0, -1.0) : vec2(-100000.0, 100000.0);
    float a = (low - origin) / direction;
    float b = (high - origin) / direction;
    return vec2(min(a, b), max(a, b));
}
vec2 arenaSpan(vec3 origin, vec3 direction) {
    vec2 x = axisSpan(origin.x, direction.x, ArenaMin.x, ArenaMax.x);
    vec2 y = axisSpan(origin.y, direction.y, ArenaMin.y, ArenaMax.y);
    vec2 z = axisSpan(origin.z, direction.z, ArenaMin.z, ArenaMax.z);
    return vec2(max(0.0, max(x.x, max(y.x, z.x))), min(x.y, min(y.y, z.y)));
}
void main() {
    vec4 source = texture(InSampler, texCoord);
    float depth = texture(DepthSampler, texCoord).r;
    mat4 inverseClip = mat4(InvClip0, InvClip1, InvClip2, InvClip3);
    mat4 inverseView = mat4(InvView0, InvView1, InvView2, InvView3);
    // 26.3 uses zero-to-one reversed depth: zero is sky, one is the near plane.
    vec4 viewPoint = inverseClip * vec4(texCoord * 2.0 - 1.0, max(depth, 0.000001), 1.0);
    vec3 viewPosition = viewPoint.xyz / max(abs(viewPoint.w), 0.000001);
    float sceneDistance = depth <= 0.000001 ? VolumeState.w : min(length(viewPosition), VolumeState.w);
    // Depth reconstruction preserves nearby world geometry rather than painting a screen tint.
    if (VolumeState.x <= 0.0) { fragColor = source; return; }
    vec3 direction = normalize((inverseView * vec4(normalize(viewPosition), 0.0)).xyz);
    vec2 arena = arenaSpan(EyeTime.xyz, direction);
    float begin = arena.x;
    float end = min(arena.y, min(sceneDistance, begin + 7.5));
    if (end <= begin) { fragColor = source; return; }
    float stride = (end - begin) / 12.0;
    float transmittance = 1.0;
    vec3 scattered = vec3(0);
    for (int i = 0; i < 12; ++i) {
        float distanceAlongRay = begin + (float(i) + 0.5) * stride;
        float nearGain = distanceDensityGain(distanceAlongRay);
        if (nearGain <= 0.0001) continue;
        vec3 point = EyeTime.xyz + direction * distanceAlongRay;
        if (any(lessThan(point, ArenaMin.xyz)) || any(greaterThan(point, ArenaMax.xyz))) continue;
        // Floor ash, eye-height streamers and a broader upper veil share a world-space flow.
        // The field stays coherent when the camera turns or crosses a chunk boundary.
        float height = max(0.0, point.y - ArenaMin.y);
        vec3 drift = vec3(EyeTime.w * 0.045, 0.0, -EyeTime.w * 0.070);
        // Shear the banks in world space so turning the camera never drags the smoke.
        float tide = sin(point.z * 0.46 + point.x * 0.23 + EyeTime.w * 0.48);
        float backwash = cos(point.x * 0.37 - point.z * 0.26 - EyeTime.w * 0.29);
        drift += vec3(tide, backwash * 0.26, -tide * backwash) * 0.53;
        float ash = cloudNoise(point * vec3(0.45, 2.0, 0.52) + drift);
        float veil = cloudNoise(point * vec3(0.24, 0.38, 0.21) - drift * 0.55);
        float streamer = cloudNoise(point * vec3(1.32, 0.76, 0.53) + drift * 2.05);
        float floorLayer = exp(-height * 1.4) * smoothstep(0.20, 0.74, ash);
        float shear = sin(point.x * 0.24 + point.z * 0.18 + EyeTime.w * 0.31 + veil * 3.2);
        float eyeLayer = exp(-abs(height - (1.32 + shear * 0.26)) * 1.48)
                * smoothstep(0.45, 0.77, streamer);
        float upperLayer = smoothstep(1.1, 2.75, height) * smoothstep(0.12, 0.78, veil);
        // Crosswinds compress the eye-height layer into rolling banks. The signed
        // arena clip, near-ground visibility and guide glow still run independently.
        float front = smoothstep(0.39, 0.72,
                cloudNoise(point * vec3(0.37, 0.19, 0.52) - drift * 1.35));
        float boundary = smoothstep(0.0, 0.64, min(ArenaMax.y - point.y,
                min(min(ArenaMax.x - point.x, point.x - ArenaMin.x),
                    min(ArenaMax.z - point.z, point.z - ArenaMin.z))));
        float density = VolumeState.y * nearGain * boundary
                * clamp(0.64 + floorLayer * 0.71 + eyeLayer * (0.44 + front * 0.65) + upperLayer * 0.46, 0.64, 1.95);
        float curl = abs(veil - 0.48 + 0.19 * tide + 0.11 * backwash);
        float filament = (1.0 - smoothstep(0.012, 0.086, curl)) * smoothstep(0.34, 0.79, streamer);
        float overhead = smoothstep(1.65, 3.8, height);
        float eddy = smoothstep(0.27, 0.86, veil * 0.6 + front * 0.4);
        density *= mix(0.91, 1.13, eddy) + 0.13 * filament * eyeLayer;
        float extinction = 1.0 - exp(-density * stride);
        vec3 charcoal = vec3(0.010, 0.006, 0.011);
        vec3 coalAsh = vec3(0.080, 0.041, 0.026);
        vec3 violet = vec3(0.052, 0.023, 0.069);
        vec3 ink = mix(charcoal, coalAsh, floorLayer * 0.67);
        ink = mix(ink, violet, clamp(upperLayer * 0.65 + eyeLayer * 0.55, 0.0, 0.7));
        float wispCore = smoothstep(0.66, 0.90, streamer) * eyeLayer * front;
        ink += wispCore * vec3(0.14, 0.038, 0.18);
        ink *= 0.78 + 0.22 * front;
        ink += vec3(0.039, 0.028, 0.081) * overhead * eddy;
        ink += mix(vec3(0.135, 0.049, 0.016), vec3(0.071, 0.022, 0.118), eyeLayer)
                * filament * (0.36 + 0.64 * eddy);
        scattered += transmittance * extinction * ink;
        transmittance *= 1.0 - extinction;
        if (transmittance < 0.004) break;
    }
    vec3 fogged = source.rgb * transmittance + scattered;
    vec3 surface = EyeTime.xyz + direction * sceneDistance;
    float ground = depth > 0.000001 && direction.y < -0.25
            && surface.y >= ArenaMin.y - 0.25 && surface.y <= ArenaMin.y + 0.45 ? 1.0 : 0.0;
    float nearGround = ground * (1.0 - smoothstep(1.8, 3.1, length(surface.xz - EyeTime.xz)))
            * (1.0 - smoothstep(2.7, 3.8, sceneDistance));
    // A little local scattering preserves textured ground in a dark arena;
    // unlike a screen tint it applies only to reconstructed nearby floor pixels.
    vec3 nearbyTerrain = source.rgb * vec3(0.72, 0.64, 0.74) + vec3(0.012, 0.009, 0.015);
    fogged = mix(fogged, nearbyTerrain, nearGround);
    fogged = mix(fogged, vec3(0.12, 0.95, 0.44), min(0.9, guideGlow(EyeTime.xyz, direction, sceneDistance)));
    fragColor = vec4(mix(source.rgb, fogged, VolumeState.x), source.a);
}
