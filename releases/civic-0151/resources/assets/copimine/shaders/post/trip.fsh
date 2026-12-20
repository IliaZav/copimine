#version 330
#extension GL_ARB_separate_shader_objects : require
#moj_import <minecraft:globals.glsl>

uniform sampler2D InSampler;
layout(std140) uniform TripConfig {
    vec4 Dye;
    vec4 Drift;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main(){
    vec2 p = texCoord - vec2(.5);
    float r2 = dot(p,p);
    float edge = smoothstep(.015,.42,r2);
    float t = GameTime * 6.2831853 * 137.0;
    float wave = sin(17.0*p.y + t) * cos(13.0*p.x - t);
    vec2 tangent = vec2(-p.y,p.x);
    vec2 shift = p * Drift.x * sin(t + 22.0*r2)
               + tangent * Drift.y * cos(t - 7.0*r2)
               + vec2(wave, -wave) * Drift.z;
    vec2 uv = clamp(texCoord + shift*edge,vec2(.001),vec2(.999));
    vec2 split = edge * p * Drift.w;
    vec4 src = texture(InSampler,uv);
    vec3 col = vec3(texture(InSampler,clamp(uv+split,.001,.999)).r,
                    src.g,texture(InSampler,clamp(uv-split,.001,.999)).b);
    vec3 hue = Dye.rgb;
    if(Dye.w < 0.0) hue = .96 + .24*cos(vec3(0.,2.094,4.189) + t + p.y*7.);
    fragColor = vec4(mix(col,col*hue,edge*abs(Dye.w)),src.a);
}
