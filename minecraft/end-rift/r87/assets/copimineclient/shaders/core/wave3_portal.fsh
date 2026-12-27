#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:oit.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in float sphericalDistance;
layout(location = 1) in float cylindricalDistance;
layout(location = 2) in vec4 modelColor;
layout(location = 3) in vec2 lensUV;
layout(location = 4) in vec3 viewPosition;

#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

const float TAU = 6.28318530718;
vec3 normalOrZero(vec3 p) {
    return p * inversesqrt(max(dot(p,p), 1.0e-8));
}
vec2 rotate(vec2 p,float a) {
    float x=cos(a), y=sin(a);
    return mat2(x,y,-y,x)*p;
}
// Establish the plane's own U/V axes through the actual vertex interpolation;
// e.g. a slanted obelisk and the reverse face still have meaningful parallax.
vec2 lensParallax() {
    vec2 ux = dFdx(lensUV), uy = dFdy(lensUV);
    vec3 px = dFdx(viewPosition), py = dFdy(viewPosition);
    float det = ux.x * uy.y - ux.y * uy.x;
    float orient = sign(det);
    vec3 tx = normalOrZero((px * uy.y - py * ux.y) * orient);
    vec3 ty = normalOrZero((py * ux.x - px * uy.x) * orient);
    vec3 n = normalOrZero(cross(tx,ty));
    vec3 dir = normalOrZero(-viewPosition);
    vec2 off = vec2(dot(tx,dir),dot(ty,dir)) / (0.50 + abs(dot(n,dir)));
    return clamp(off, vec2(-0.75), vec2(0.75)) * 0.077;
}

void main() {
    vec2 q = lensUV - 0.5;
    float r = length(q);
    vec4 actor = modelColor * ColorModulator;
    // Evaluate derivatives before the radial discard, so narrow silhouettes and
    // triangles sharing the rim keep well-defined derivatives inside their quads.
    vec2 stagger = lensParallax();
    // Width follows the real projected ring, not an arbitrary number of fragments.
    // The limit keeps the darkest centre and preserves the exact silhouette at distance.
    float pixel = clamp(0.60 * fwidth(r), 0.0015, 0.012);
    float border = 1.0 - smoothstep(0.478 - pixel, 0.500, r);
    if (border < 0.012 || actor.a < 0.008) discard;

    vec4 plate = texture(Sampler0, lensUV);
    float alpha = min(0.965, plate.a * actor.a * border);
    if (alpha < 0.010) discard;
#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, alpha);
#else
    float clock = TAU * GameTime;
    float breathe = sin(336.0 * clock);
    // Two depths plus the fixed lip. Three texture taps total, with local parallax,
    // small counter-rotating drift and no sampling of scene or depth textures.
    vec2 deep = rotate(q * (1.035 + 0.14*r), 0.085 * breathe) - stagger;
    vec2 near = rotate(q * 0.94, -0.058 * sin(192.0 * clock - 3.2*r)) - 0.42*stagger;
    vec3 farther = texture(Sampler0, clamp(vec2(0.5)+deep,vec2(0.003),vec2(0.997))).rgb;
    vec3 closer = texture(Sampler0, clamp(vec2(0.5)+near,vec2(0.003),vec2(0.997))).rgb;
    float star = smoothstep(0.028, 0.168, farther.b - (farther.r+farther.g)*0.46);
    float thread = max(0.0, closer.r - closer.b*0.68 - 0.042);
    float throat = smoothstep(0.10, 0.33, r);
    float wall = smoothstep(0.31, 0.46, r);
    vec3 c = plate.rgb * (0.61 + 0.27*throat + 0.10*wall);
    // Deep, cool pinpricks and one thin oxidised lip; no light outside the lens.
    float split = smoothstep(0.441 - pixel, 0.471, r) * (1.0 - smoothstep(0.473, 0.500, r));
    c += star * vec3(0.094,0.096,0.168) * (0.68 + 0.26*throat);
    c += thread * vec3(0.56,0.43,0.31) * (0.04 + 0.39*wall);
    c += split * vec3(0.028,0.031,0.038) * (0.52 + 0.48*star);
    // Integer angular harmonics close precisely at the polar seam.
    float phi = atan(q.y,q.x + 0.000001);
    float inner = 0.5+0.5*cos(6.0*phi+11.0*log(.08+r)-72.0*clock);
    float outer = 0.5+0.5*cos(11.0*phi-39.0*r+144.0*clock+breathe*.38);
    float window = smoothstep(.09,.28,r)*(1.-smoothstep(.41,.48,r));
    c += window*(vec3(.11,.046,.20)*pow(inner,9.0)+vec3(.035,.12,.17)*pow(outer,16.0));
    c += split*vec3(.26,.17,.084)*pow(inner,4.0);
    // A charcoal opening near the center with only sparse, receding pin lights.
    c *= 0.52 + 0.48*smoothstep(0.048, 0.25, r);
    float irisRadius=.155+.011*cos(9.*phi+clock*35.)+.014*breathe;
    float iris=exp(-92.*abs(r-irisRadius));
    float tooth=pow(.5+.5*cos(phi*18.+clock*31.+4.*log(.1+r)),8.);
    c*=mix(.19,1.,smoothstep(.035,.145,r));
    c+=vec3(.57,.043,.19)*iris*(.35+.65*tooth);
    c+=vec3(.19,.012,.057)*tooth*exp(-20.*abs(r-irisRadius-.038));
    vec4 colored = apply_fog(vec4(c * actor.rgb, alpha), sphericalDistance, cylindricalDistance,
        FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
#ifdef OIT_ACCUMULATE
    colored = sampleColorForAccumulation(colored);
#endif
    fragColor = colored;
#endif
}
