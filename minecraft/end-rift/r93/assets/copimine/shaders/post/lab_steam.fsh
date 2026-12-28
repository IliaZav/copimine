#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(std140) uniform CopiMineLabSteam {
    vec4 Params;
    vec4 SteamTint;
};
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

float hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

void main() {
    vec2 uv = texCoord;
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    float d = clamp(Params.x, 0.0, 1.0);
    float t = Params.y;

    vec2 p = uv - 0.5;
    float r = length(p * vec2(1.25, 1.0));
    // Keep center aim readable at low density; full steam closes in smoothly above 65%.
    float edgeMask = smoothstep(0.08, 0.62, r);
    float focusMask = edgeMask * (.74 + .26*smoothstep(.55,.98,d));

    if(Params.z>.5){
        // Airborne industrial haze, not a wet lens. Stable low-frequency wisps preserve aim and the HUD.
        vec2 st=uv*vec2(4.0,2.7)+vec2(t*.038,-t*.032);
        vec2 cell=floor(st),q=fract(st);q=q*q*(3.-2.*q);
        float noise=mix(mix(hash21(cell),hash21(cell+vec2(1.,0.)),q.x),
                        mix(hash21(cell+vec2(0.,1.)),hash21(cell+vec2(1.,1.)),q.x),q.y);
        vec3 read=texture(InSampler,uv).rgb;
        float density=d*(.13+.44*edgeMask)*(.67+.30*noise);
        float l=dot(read,vec3(.299,.587,.114));
        vec3 soft=mix(read,vec3(l),d*.19);
        vec3 tint=SteamTint.rgb * (.84+.15*noise);
        fragColor=vec4(clamp(mix(soft,tint,density),0.,1.),1.);return;
    }

    // Gentle disorienting wobble when gas saturation climbs.
    float wobbleAmp = smoothstep(0.32, 0.95, d) * 0.0040 * focusMask;
    vec2 wobble = vec2(
        sin(uv.y * 15.0 + t * 1.15) + 0.45 * cos(uv.x * 11.0 - t * 0.7),
        cos(uv.x * 13.0 + t * 0.92) + 0.4 * sin(uv.y * 17.0 - t * 0.6)
    ) * wobbleAmp;
    vec2 su = clamp(uv + wobble, px, 1.0 - px);

    // 5-tap radial steam softness kernel.
    vec2 rad = px * (1.5 + 7.5 * d * focusMask);
    vec3 col = texture(InSampler, su).rgb * 0.36;
    col += texture(InSampler, clamp(su + vec2(rad.x, 0.0), px, 1.0 - px)).rgb * 0.16;
    col += texture(InSampler, clamp(su - vec2(rad.x, 0.0), px, 1.0 - px)).rgb * 0.16;
    col += texture(InSampler, clamp(su + vec2(0.0, rad.y), px, 1.0 - px)).rgb * 0.16;
    col += texture(InSampler, clamp(su - vec2(0.0, rad.y), px, 1.0 - px)).rgb * 0.16;

    // Double-vision split above 55% density.
    float ghost = smoothstep(0.55, 0.98, d) * 0.011 * edgeMask;
    if (ghost > 0.0005) {
        vec3 gCol = texture(InSampler, clamp(su + vec2(ghost * sin(t * 0.8), ghost * 0.35), px, 1.0 - px)).rgb;
        col = mix(col, gCol, 0.28 * smoothstep(0.55, 1.0, d));
    }

    // Desaturate + tint with brew steam haze rising/billowing softly.
    float luma = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(col, vec3(luma), d * 0.42);
    float billow = 0.5 + 0.5 * sin(uv.x * 6.5 + t * 0.45 + sin(uv.y * 4.2 - t * 0.35));
    float curl=sin(uv.x*13.+2.8*sin(uv.y*8.-t*.52)+t*.16);
    billow=mix(billow,.5+.5*cos(uv.y*21.-t*.87+curl*2.1),.29);
    float veil = clamp(d * (0.20 + 0.34 * edgeMask + 0.14 * billow) * (0.55 + 0.45 * uv.y), 0.0, 0.72);
    col = mix(col, SteamTint.rgb * mix(0.86, 1.04, billow), veil);

    // Subtle lens condensation droplets along edges.
    float band=floor(uv.x*36.);
    float drift=.002+.009*hash21(vec2(band,1.));
    vec2 grid=(uv+vec2(0.,t*drift))*vec2(36.,20.);
    float seed = hash21(floor(grid));
    vec2 lens = fract(grid) - vec2(.32+.34*seed,.50);
    lens.y *= .68;
    float rim = length(lens) / (.07+.18*seed);
    float wet = smoothstep(.57,.98,seed)*edgeMask*smoothstep(.30,.85,d);
    float bead = (1.-smoothstep(.76,1.,rim))*wet;
    col = mix(col, texture(InSampler,clamp(su-lens*px*9.,px,1.-px)).rgb,.29*bead);
    col += (.22*smoothstep(.42,.85,rim)-.036)*bead*(1.+3.*lens.y);
    col = mix(texture(InSampler,uv).rgb,col,smoothstep(.024,.135,length((uv-.5)*vec2(1.6,1.))));

    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
