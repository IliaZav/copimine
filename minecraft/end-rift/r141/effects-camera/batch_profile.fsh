#version 330
#extension GL_ARB_separate_shader_objects : require
// Local fantasy visuals only. A single world pass before the HUD; no feedback buffer.
uniform sampler2D InSampler;
layout(std140) uniform TripConfig { vec4 Dye; vec4 Drift; vec4 Style; };
layout(std140) uniform CopimineTripEnvelope { vec4 GradeTime; };
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

const vec3 LUMA = vec3(.2126,.7152,.0722);
const float TAU = 6.28318530718;
vec2 safeUV(vec2 p){return clamp(p,vec2(.001),vec2(.999));}
vec3 world(vec2 p){return texture(InSampler,safeUV(p)).rgb;}
float yof(vec3 c){return dot(c,LUMA);}
float hash2(vec2 a){return fract(sin(dot(a,vec2(57.371,21.123)))*4378.53);}
vec3 chroma(vec3 c,vec3 dye,float sat,float amount){
    float l=yof(c);vec3 tinted=vec3(l)+(c-vec3(l))*sat;
    tinted=tinted*dye; tinted+=vec3(l-yof(tinted));
    return mix(c,clamp(tinted,0.,1.),clamp(amount,0.,1.));
}
vec3 hue(float t){
    vec3 rgb=.77+.34*cos(t+vec3(0.,2.0943951,4.1887902));
    return rgb+vec3(1.-yof(rgb));
}
vec2 rotate(vec2 p,float a){return mat2(cos(a),-sin(a),sin(a),cos(a))*p;}
vec2 cap(vec2 d,float maxLen){return d*min(1.,maxLen/max(length(d),.00001));}
vec3 thermal(float l){
    vec3 cold=vec3(.11,.07,.30),amber=vec3(.91,.34,.145),hot=vec3(1.,.79,.37);
    return mix(mix(cold,amber,smoothstep(.04,.62,l)),hot,smoothstep(.55,.95,l));
}
void main(){
    vec2 uv=texCoord;
    vec4 raw=texture(InSampler,uv);
    float en=clamp(GradeTime.x,0.,1.33),access=clamp(GradeTime.z,0.,1.);
    if(en<.0001||access<.0001){fragColor=raw;return;}
    // Authentic potency/elapsed/remaining envelope plus the user's native screen-effects slider.
    float k=(1.-exp(-1.72*en))*access;
    float t=GradeTime.y;
    float power=clamp(Style.y,.80,1.35);
    int m=int(Style.x+.5);
    vec2 dims=vec2(textureSize(InSampler,0)),pixel=1./max(dims,vec2(1.));
    vec2 p=uv-.5;
    float asp=clamp(dims.x/max(1.,dims.y),1.,2.3);
    vec2 field=p*vec2(sqrt(asp),1.);
    float r=length(field),a=atan(field.y,field.x+1e-6);
    float edge=smoothstep(.11,.54,r),outer=smoothstep(.21,.56,r);
    // Keep targeting and the center of the arena usable. No world inversion or full-screen flash.
    float aim=smoothstep(.035,.21,r);
    vec2 tangent=vec2(-p.y,p.x);
    vec2 shift=vec2(0),glintUV=uv;
    vec3 c=raw.rgb,accent=vec3(0);
    float ca=0.,amount=.28+.38*edge;
    vec3 dye=Dye.rgb;

    if(m==1){ // FETA: cyan-gold dimensional velocity corridors.
        float lanes=pow(.5+.5*cos(a*18.+.55*sin(a*5.)),5.);
        float swell=sin(19.*r-t*2.35);
        shift=-p*edge*(.09+.055*swell)*(.72+.28*lanes);
        vec2 q=uv+cap(shift,.078)*k*aim;
        c=world(q);
        vec3 trails=world(q-p*(.042*k*outer));
        c=mix(c,trails,.28*k*outer);
        accent=vec3(.055,.105,.135)*lanes*outer*(.68+.17*swell);
        ca=.043;
    }else if(m==2){ // KOLA: layered rising glass bubbles, warm refracted rims.
        float rim=0.;
        for(int i=0;i<12;i++){
            float n=float(i);
            vec2 b=vec2(fract(n*.317+.12+.018*sin(t*.31+n)),fract(n*.631+t*(.027+n*.0015))*1.28-.14);
            vec2 d=(uv-b)*vec2(asp,1.);
            float rad=.044+.035*fract(n*.443),u=length(d)/rad;
            float disk=1.-smoothstep(.64,1.,u);
            shift-=(uv-b)*.78*disk;
            rim+=(1.-smoothstep(.035,.16,abs(u-.85)))*(.35+.50*smoothstep(-.4,.4,(d.y-d.x)/rad));
        }
        c=world(uv+cap(shift,.061)*k*aim);
        accent=vec3(.178,.113,.063)*min(rim,1.)*aim;
        dye=vec3(1.16,.94,.73);ca=.018;
    }else if(m==3){ // GIRION: liquid jade meniscus and rolling caustics.
        vec2 flow=vec2(sin(p.y*11.-t*1.25)+.35*sin(p.y*25.+t*.72),cos(p.x*9.+t*.92));
        shift=flow*vec2(.038,.027)*edge;
        c=world(uv+cap(shift,.062)*k*aim);
        float filament=pow(.5+.5*cos(p.x*14.+p.y*11.+2.1*flow.x-t*.66),5.);
        accent=vec3(.022,.102,.069)*filament*edge;
        dye=vec3(.70,1.21,.91);ca=.027;
    }else if(m==4){ // SBP: dreamy amber/lilac color clarity, no moving geometric distortions.
        c=raw.rgb;float lum=yof(c);
        float vivid=(1.-smoothstep(.76,1.,lum))*smoothstep(.025,.25,lum);
        c=chroma(c,vec3(1.12,1.,.88),1.78,k*(.61+.28*vivid));
        vec3 soft=(world(uv+vec2(.004,0))+world(uv-vec2(.004,0))+world(uv+vec2(0,.004))+world(uv-vec2(0,.004)))*.25;
        c=mix(c,soft*vec3(1.025,1.,1.045),k*edge*.18);
        dye=vec3(1.09,.98,1.06);amount=.24+.36*edge;
        accent=vec3(.036,.024,.044)*edge*vivid;
    }else if(m==5){ // SOS: weighty concave rim, slow crimson pulse without flashing.
        float beat=.5+.5*cos(t*1.75);
        shift=p*edge*(.13*r+.041*(beat-.5));
        c=world(uv+cap(shift,.067)*k*aim);
        dye=mix(vec3(1.23,.90,.86),vec3(1.27,.85,.82),beat*.45);
        amount=.39+.46*edge;ca=.020;
        accent=vec3(.10,.024,.018)*outer*.55;
    }else if(m==6){ // DRUN: curved and shifting prism mirror, stable center.
        float sway=.17*sin(t*.70)+.12*sin(t*.39+r*6.);
        shift=(rotate(p,sway)-p)*edge+vec2(p.y*sin(t*.8+p.x*4.),-p.x*cos(t*.62-p.y*4.))*.075*edge;
        vec2 q=uv+cap(shift,.086)*k*aim;
        c=mix(world(q),world(q+vec2(.034*outer,.010*sin(t*.5)))*vec3(1.04,.98,1.05),k*.31*outer);
        dye=hue(a*.85+r*5.+t*.46);ca=.049;
    }else if(m==7){ // CHUPS: retro stained-glass pixels and comic pigment.
        vec2 grid=max(vec2(1.),floor(dims/11.));
        vec2 mosaic=(floor(uv*grid)+.5)/grid;
        vec3 pp=world(mosaic);
        vec3 poster=floor(pp*7.+.5)/7.;
        float bevel=smoothstep(.78,.97,fract(uv.x*grid.x))*smoothstep(.78,.97,fract(uv.y*grid.y));
        c=mix(raw.rgb,poster*vec3(1.03,.96,1.04)+bevel*.032,k*(.25+.68*edge)*aim);
        dye=hue(t*.39+a*1.1);amount=.36+.44*edge;
    }else if(m==8){ // BORSHEVIK: split foliage silhouettes and green-gold double exposure.
        vec2 d=vec2(.038+.009*cos(t*.63),.016*sin(t*.71))*aim*edge*k;
        vec3 echoA=world(uv+d)*vec3(.81,1.14,.86),echoB=world(uv-d*.73)*vec3(1.11,.94,.72);
        c=mix(raw.rgb,mix(echoA,echoB,.34),k*edge*.56);
        float leaf=pow(.5+.5*cos(a*9.+r*15.+t*.43),5.);
        accent=vec3(.025,.09,.032)*leaf*edge;
        dye=vec3(.76,1.20,.85);ca=.018;
    }else if(m==9){ // ASHVEIL: living heat haze, deep ember palette.
        shift=vec2(.028*sin(p.y*28.-t*2.05+1.6*sin(p.x*7.)),.008*cos(p.x*18.+t*.71))*edge;
        c=world(uv+cap(shift,.055)*aim*k);
        vec3 heat=thermal(yof(c));heat+=vec3(yof(c)-yof(heat))*.72;
        c=mix(c,clamp(heat,0.,1.),k*(.36+.45*edge));
        dye=vec3(1.17,.92,.79);ca=.014;
    }else if(m==10){ // SOULFIRE: spectral teal live-geometry outlines.
        vec2 px=pixel*2.6;
        vec3 l=world(uv-vec2(px.x,0)),rr=world(uv+vec2(px.x,0)),d=world(uv-vec2(0,px.y)),u=world(uv+vec2(0,px.y));
        float contour=smoothstep(.055,.48,length(l-rr)+length(d-u));
        c=chroma(raw.rgb,vec3(.58,1.12,1.34),1.27,k*.77);
        c=mix(c,vec3(.24,.74,.88)*(.54+.46*yof(c)),k*contour*(.22+.48*edge));
        dye=vec3(.73,1.04,1.19);amount=.22+.4*edge;
        accent=vec3(.013,.031,.048)*edge;
    }else if(m==11){ // VOIDTEAR: glass fracture shards mirror the outer field, never the whole view.
        vec2 q=uv*vec2(7.,5.);vec2 cell=floor(q);float h=hash2(cell);
        float slash=fract(q.x)+.62*fract(q.y)-.83;float facet=step(.49,h)*smoothstep(.045,.13,abs(slash));
        float mask=outer*facet;
        vec2 v=vec2(uv.x+.041*sin(t*.55+h*7.),1.-uv.y);
        vec3 glass=world(v)*vec3(.84,.72,1.07);
        c=mix(raw.rgb,glass,k*mask*.58);
        accent=vec3(.073,.028,.115)*(1.-smoothstep(.014,.064,abs(slash)))*edge;
        dye=vec3(.88,.77,1.25);ca=.037;
    }else if(m==12){ // ZHUZEVO: dimensional carousel through layered, softly rotating stained-glass currents.
        shift=(rotate(p,.14*sin(t*.64+r*6.))-p)*edge+vec2(.023*sin(p.y*12.+t*.89),.019*cos(p.x*9.-t*.71))*edge;
        c=world(uv+cap(shift,.079)*k*aim);
        float curls=pow(.5+.5*cos(17.*r-4.*a+t*.98),8.);
        accent=vec3(.064,.046,.09)*curls*edge;
        dye=hue(r*8.+a*.9+t*.52);ca=.04;
    }else if(m==13){ // Roulette PRISM: iridescent concentric refraction.
        shift=tangent*edge*(.05+.057*sin(r*16.-t*1.02));
        c=world(uv+cap(shift,.062)*k*aim);
        dye=hue(a*1.7+r*10.+t*.54);ca=.06;amount=.35+.44*edge;
    }else if(m==14){ // Roulette EMBER: heavy copper, volcanic convection.
        shift=vec2(sin(p.y*16.-t*1.25)*.033,cos(p.x*8.+t*.65)*.013)*edge;
        c=world(uv+cap(shift,.054)*aim*k);
        dye=vec3(1.28,.88,.67);amount=.44+.44*edge;
        accent=vec3(.081,.036,.009)*edge*(.7+.3*sin(p.y*18.-t*.8));ca=.021;
    }else if(m==15){ // Roulette CURRENT: crystalline water ripples and azure double image.
        shift=(p*sin(19.*r-t*2.2)*.07+tangent*.09*cos(t*.8-r*4.))*edge;
        c=world(uv+cap(shift,.065)*aim*k);
        dye=vec3(.66,1.09,1.27);ca=.029;amount=.37+.41*edge;
    }else if(m==16){ // Roulette ECLIPSE: purple-black curvature and a soft halo.
        shift=p*outer*(.18*r+.065*sin(t*.92+r*8.));
        c=world(uv+cap(shift,.075)*aim*k);
        dye=vec3(.84,.69,1.29);ca=.031;amount=.43+.42*edge;
        accent=vec3(.053,.023,.09)*pow(.5+.5*cos(r*22.-t*.5),7.)*edge;
    }

    // Stronger edge separation without losing the target or stacking several full-screen passes.
    if(ca>0.){
        vec2 d=cap(p*ca*edge*aim*k,.027);
        vec3 plus=world(uv+cap(shift,.086)*aim*k+d),minus=world(uv+cap(shift,.086)*aim*k-d);
        c=mix(c,vec3(plus.r,c.g,minus.b),.62*k*outer);
    }
    c=chroma(c,dye,1.24+.19*outer,k*amount*power);
    c+=accent*k*aim;
    // Keep the center geometrically recognizable; the bounded, luminance-aware grade remains noticeable.
    vec3 central=chroma(raw.rgb,dye,1.24,k*.31*power);
    c=mix(central,c,.18+.82*aim);
    // Soft contrast guard preserves shadows and highlights. No time-varying fullscreen brightness term.
    float oldY=yof(raw.rgb),newY=yof(c);
    float lim=(.18+.20*edge)*access;
    c+=vec3(clamp(newY,oldY-lim,oldY+lim)-newY);
    fragColor=vec4(clamp(c,0.,1.),raw.a);
}
