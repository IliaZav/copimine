#version 330
#extension GL_ARB_separate_shader_objects : require
// Post-chain shaders are compiled by RenderPearl without the core shader import preprocessor.
layout(std140) uniform Globals {
    ivec3 CameraBlockPos; float GlintAlpha;
    vec3 CameraOffset; float GameTime;
    vec2 ScreenSize; int MenuBlurRadius; int UseRgss;
};

uniform sampler2D InSampler;
layout(std140) uniform TripConfig {
    vec4 Dye;
    vec4 Drift;
    vec4 Style;
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

vec3 hsv2rgb(vec3 c) {
    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
}

void main() {
    int mode = int(Style.x + 0.5);
    float power = clamp(Style.y, 0.2, 2.0);
    float t = GameTime * 6.2831853 * 137.0;
    vec2 baseUv = texCoord;

    // Mode 11 (VOIDTEAR): Hilarious upside-down gravity-flipped void world + black-hole center lens!
    if (mode == 11) {
        baseUv.y = 1.0 - baseUv.y;
        vec2 cp = baseUv - vec2(0.5);
        float d = length(cp);
        float pull = exp(-d * 4.8) * 0.14 * (0.75 + 0.25 * sin(t * 0.9));
        float ang = pull * 3.8;
        mat2 rot = mat2(cos(ang), -sin(ang), sin(ang), cos(ang));
        baseUv = clamp(vec2(0.5) + rot * (cp * (1.0 - pull * 0.6)), vec2(0.001), vec2(0.999));
    }

    // Mode 6 (DRUN): Bent funhouse mirror + psychedelic spiral fold!
    if (mode == 6) {
        vec2 cp = baseUv - vec2(0.5);
        float ang = sin(t * 0.55) * 0.18 + 0.24 * length(cp) * cos(t * 0.7);
        mat2 rot = mat2(cos(ang), -sin(ang), sin(ang), cos(ang));
        cp = rot * cp;
        // Subtle wavy mirror crease near edges
        cp.x = mix(cp.x, abs(cp.x) * sign(sin(t * 0.35 + cp.y * 5.0) + 0.001), smoothstep(0.24, 0.52, abs(cp.x)) * 0.42);
        baseUv = clamp(cp + vec2(0.5), vec2(0.001), vec2(0.999));
    }

    // Mode 7 (CHUPS): Retro 8-bit chunky pixel mosaic quantization!
    if (mode == 7) {
        float px = mix(115.0, 145.0, 0.5 + 0.5 * sin(t * 0.6));
        baseUv = (floor(baseUv * vec2(px, px * 0.62)) + vec2(0.5)) / vec2(px, px * 0.62);
    }

    vec2 p = baseUv - vec2(0.5);
    float r2 = dot(p, p);
    float edge = smoothstep(0.015, 0.42, r2);
    float wave = sin(17.0 * p.y + t) * cos(13.0 * p.x - t);
    vec2 tangent = vec2(-p.y, p.x);
    vec2 shift = p * Drift.x * sin(t + 22.0 * r2)
               + tangent * Drift.y * cos(t - 7.0 * r2)
               + vec2(wave, -wave) * Drift.z;

    // Mode 1 (FETA): Hyper speed-tunnel zoom pulse!
    if (mode == 1) {
        float zoom = 0.045 * sin(t * 2.2) + 0.03 * sin(26.0 * length(p) - t * 3.0);
        shift -= p * zoom;
    }
    // Mode 2 (KOLA): Rising fizzy circular bubble lenses refracting the view!
    if (mode == 2) {
        for (int i = 0; i < 6; i++) {
            float fi = float(i);
            vec2 bc = vec2(fract(fi * 0.37 + 0.13 * sin(t * 0.2 + fi)), fract(t * (0.09 + fi * 0.015) + fi * 0.29));
            vec2 bd = baseUv - bc;
            float br = length(bd);
            float rad = 0.055 + 0.025 * sin(fi * 2.1);
            if (br < rad) {
                float k = (1.0 - br / rad);
                shift -= bd * k * 0.48;
            }
        }
    }
    // Mode 3 (GIRION): Elastic liquid jelly melting waves!
    if (mode == 3) {
        shift.x += sin(baseUv.y * 14.0 + t * 1.1) * 0.024 * power;
        shift.y += cos(baseUv.x * 11.0 - t * 0.9) * 0.022 * power;
    }
    // Mode 5 (SOS): Heavy barrel fisheye + pulsing giant heartbeat zoom!
    if (mode == 5) {
        float beat = pow(max(0.0, sin(t * 1.15)), 6.0);
        shift += p * (r2 * 0.28 - beat * 0.055);
    }
    // Mode 9 (ASHVEIL): Rising Nether heat-mirage ripples!
    if (mode == 9) {
        shift.x += sin(baseUv.y * 34.0 - t * 2.6) * 0.011;
        shift.y += cos(baseUv.x * 18.0 - t * 1.8) * 0.005;
    }
    // Mode 12 (ZHUZEVO): Drunken wobbling swamp sway + fisheye hiccup!
    if (mode == 12) {
        shift.x += sin(t * 0.75 + baseUv.y * 6.0) * 0.032;
        shift.y += cos(t * 0.55 + baseUv.x * 5.0) * 0.020;
        shift += p * r2 * 0.16;
    }

    vec2 uv = clamp(baseUv + shift * mix(0.45, 1.0, edge), vec2(0.001), vec2(0.999));
    vec2 split = (0.35 + edge) * p * Drift.w * power;
    vec4 src = texture(InSampler, uv);
    vec3 col = vec3(
        texture(InSampler, clamp(uv + split, vec2(0.001), vec2(0.999))).r,
        src.g,
        texture(InSampler, clamp(uv - split, vec2(0.001), vec2(0.999))).b
    );

    // Mode 8 (BORSHEVIK): Double-vision ghost copy drifting out of phase!
    if (mode == 8) {
        vec2 ghostOff = vec2(cos(t * 0.65) * 0.024, sin(t * 0.50) * 0.014);
        vec3 ghost = texture(InSampler, clamp(uv + ghostOff, vec2(0.001), vec2(0.999))).rgb;
        col = mix(col, ghost * vec3(0.75, 1.25, 0.85), 0.36);
    }

    // Mode 7 (CHUPS): Pop-art neon comic posterization + smooth disco color cycle!
    if (mode == 7) {
        vec3 poster = floor(col * 5.5 + 0.5) / 5.5;
        vec3 disco = hsv2rgb(vec3(fract(t * 0.06 + p.x * 0.5 + p.y * 0.5), 0.72, 1.0));
        col = mix(col, poster * mix(vec3(1.0), disco * 1.25, 0.45), 0.72);
    }

    // Mode 9 (ASHVEIL): Thermal infrared heat-vision palette!
    if (mode == 9) {
        float lum = dot(col, vec3(0.299, 0.587, 0.114));
        vec3 cold = vec3(0.08, 0.06, 0.34);
        vec3 mid  = vec3(0.82, 0.16, 0.36);
        vec3 hot  = vec3(1.00, 0.72, 0.12);
        vec3 peak = vec3(1.00, 0.98, 0.88);
        vec3 therm = lum < 0.33 ? mix(cold, mid, lum / 0.33)
                   : lum < 0.68 ? mix(mid, hot, (lum - 0.33) / 0.35)
                   : mix(hot, peak, (lum - 0.68) / 0.32);
        col = mix(col, therm, 0.68);
    }

    // Mode 10 (SOULFIRE): Spectral cyan X-ray Sobel edge glow!
    if (mode == 10) {
        vec2 pxStep = vec2(0.0022, 0.0036);
        vec3 cL = texture(InSampler, clamp(uv - vec2(pxStep.x, 0.0), vec2(0.001), vec2(0.999))).rgb;
        vec3 cR = texture(InSampler, clamp(uv + vec2(pxStep.x, 0.0), vec2(0.001), vec2(0.999))).rgb;
        vec3 cD = texture(InSampler, clamp(uv - vec2(0.0, pxStep.y), vec2(0.001), vec2(0.999))).rgb;
        vec3 cU = texture(InSampler, clamp(uv + vec2(0.0, pxStep.y), vec2(0.001), vec2(0.999))).rgb;
        float gx = length(cR - cL);
        float gy = length(cU - cD);
        float edgeStr = clamp((gx + gy) * 3.2, 0.0, 1.0);
        vec3 astralBg = col * vec3(0.32, 0.56, 0.78);
        vec3 cyanGlow = vec3(0.28, 0.96, 1.00) * (1.2 + 0.25 * sin(t * 1.4));
        col = mix(astralBg, cyanGlow, edgeStr * 0.85);
    }

    // Mode 4 (SBP): Golden disco rays & sparkling diamond shimmer!
    if (mode == 4) {
        float ang = atan(p.y, p.x);
        float rays = pow(0.5 + 0.5 * sin(ang * 10.0 + t * 1.2), 4.0);
        float glint = smoothstep(0.86, 0.99, sin(baseUv.x * 95.0 + t * 2.0) * cos(baseUv.y * 75.0 - t * 1.7));
        col += vec3(1.0, 0.86, 0.32) * (rays * edge * 0.22 + glint * 0.35);
    }

    // Mode 11 (VOIDTEAR): Deep violet void rim + subtle negative inversion ring!
    if (mode == 11) {
        vec3 inv = vec3(1.0) - col;
        col = mix(col, inv * vec3(0.75, 0.45, 1.15), edge * 0.38);
    }

    vec3 hue = Dye.rgb;
    if (Dye.w < 0.0) {
        hue = 0.96 + 0.32 * cos(vec3(0.0, 2.094, 4.189) + t * 0.9 + p.y * 7.0 + p.x * 4.0);
    }
    vec3 outCol = mix(col, col * hue, clamp(edge * abs(Dye.w) + (mode > 0 ? 0.14 : 0.0), 0.0, 0.95));

    // Mode 5 (SOS): Rhythmic crimson heartbeat border pulse
    if (mode == 5) {
        float beat = pow(max(0.0, sin(t * 1.15)), 5.0);
        outCol = mix(outCol, outCol * vec3(1.25, 0.55, 0.45), edge * (0.22 + beat * 0.40));
    }

    fragColor = vec4(clamp(outCol, 0.0, 1.0), src.a);
}
