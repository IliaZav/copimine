#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(std140) uniform TripConfig {vec4 Dye;vec4 Drift;vec4 Style;};
layout(std140) uniform CopimineTripEnvelope {vec4 GradeTime;};
layout(location=0) in vec2 texCoord;layout(location=0) out vec4 fragColor;
vec2 safeUV(vec2 uv){return clamp(uv,vec2(.001),vec2(.999));}
vec3 world(vec2 uv){return texture(InSampler,safeUV(uv)).rgb;}
float yof(vec3 s){return dot(s,vec3(.2126,.7152,.0722));}
float hash2(vec2 a){return fract(sin(dot(a,vec2(57.371,21.123)))*4378.53);}
void main(){
 vec2 uv=texCoord,p=uv-.5;vec2 dims=vec2(textureSize(InSampler,0)),pixel=1./max(dims,vec2(1));int m=int(Style.x+.5);
 float t=GradeTime.y,k=clamp(GradeTime.x*GradeTime.z,0.,1.33),angle=atan(p.y,p.x),r=length(p);
 float edge=smoothstep(.15,.55,r);vec2 shift=vec2(0);vec3 c=world(uv);vec3 orig=c;float lens=0.;
 if(m==1){ // Feta: receding flight grooves, pale cyan and amber split on the periphery.
    float lanes=pow(.5+.5*cos(angle*44.+2.*sin(angle*5.)),12.);shift=-p*edge*(.012+.011*sin(24.*r-t*2.5))*(.5+.5*lanes);
    c=world(uv+k*shift);vec3 trails=world(uv+k*shift-p*.014*k*edge);
    c=mix(c,trails,.20*k*edge);c+=vec3(.10,.19,.22)*lanes*edge*(.55+.45*sin(25.*r-t*1.6))*k;
 }else if(m==2){ // Kola: a handful of little rising lenses, not a screen stain.
    for(int i=0;i<9;i++){float n=float(i);vec2 b=vec2(fract(n*.317+.12+.012*sin(t*.4+n)),fract(n*.631+t*(.032+n*.002)) *1.15-.075);
      vec2 d=(uv-b)*vec2(dims.x/dims.y,1.);float radius=.019+.011*fract(n*.443);float u=length(d)/radius;float inside=1.-smoothstep(.76,1.,u);
      shift-=(uv-b)*.37*inside;float rim=(1.-smoothstep(.04,.17,abs(u-.87)))*(.4+.6*smoothstep(-.3,.5,(d.y-d.x)/radius));lens+=rim;}
    c=world(uv+k*shift)+k*lens*vec3(.19,.13,.057);
 }else if(m==3){ // Girion: elastic meniscus with secondary jade/cyan caustics.
    float tx=sin(p.y*10.-t*1.05),ty=cos(p.x*8.+t*.88);shift=vec2(tx*.014,ty*.010)*(.14+.86*edge);
    c=world(uv+k*shift);float glint=pow(.5+.5*cos(p.x*17.+p.y*12.+tx*1.8-t*.8),10.);c+=k*edge*glint*vec3(.012,.076,.059);
 }else if(m==5){ // SOS: weight through a broad convex rim and a slow copper pulse.
    float beat=.5+.5*cos(t*2.25);shift=p*edge*(.048*r-.007*beat);c=world(uv+k*shift);
    c=mix(c,c*vec3(1.11,.925,.86),k*edge*(.52+.22*beat));
 }else if(m==6){ // Drun: a bent mirror frame; ground, center and HUD remain stable.
    shift=vec2(p.y*sin(t*.65+p.x*4.),-p.x*cos(t*.62-p.y*4.))*.045*edge;
    c=world(uv+k*shift);vec3 echo=world(uv+k*shift+vec2(.009*edge,0));c=mix(c,echo*vec3(1.04,.98,1.05),k*.18*edge);
 }else if(m==7){ // Chups: chunky lilac tile and little bevel pixels, never colour-cycles luminance.
    vec2 grid=max(vec2(1.),floor(dims/4.));vec2 mosaic=(floor(uv*grid)+.5)/grid;float a=clamp(k*(.16+.63*edge),0.,.86);vec3 pp=world(mosaic);
    vec3 poster=floor(pp*13.+.5)/13.;float press=smoothstep(.80,.98,fract(uv.x*grid.x))*smoothstep(.84,.98,fract(uv.y*grid.y));
    c=mix(orig,poster*vec3(1.02,.985,1.04)+press*.035,a);
 }else if(m==8){ // Borshevik: leaves of double exposure grow toward edges, keep the target sharp.
    float drift=.5+.5*sin(t*.85);vec2 s=vec2(.014+.005*drift,.006*sin(t*.75))*k*edge;
    c=mix(orig,world(uv+s)*vec3(.94,1.11,.98),.30*k*edge);c+=edge*.023*k*vec3(.15,1.,.34)*pow(.5+.5*cos(angle*14.+r*23.+t*.29),6.);
 }else if(m==9){ // Ash veil: slightly mirrored hot air above glows and ember-coloured mids.
    float ripple=sin(p.y*39.-t*2.45+2.*sin(p.x*8.));shift.x=.0075*ripple*(.25+.75*edge);
    c=world(uv+k*shift);float v=yof(c);vec3 thermal=mix(vec3(.13,.135,.21),vec3(.95,.39,.155),smoothstep(.12,.75,v));thermal=mix(thermal,vec3(1.,.91,.73),smoothstep(.69,.98,v));
    c=mix(c,thermal,k*(.13+.20*edge));
 }else if(m==10){ // Soulfire: teal spectral pencil following geometry that is really visible.
    vec3 a=world(uv+vec2(pixel.x*1.6,0)),b=world(uv-vec2(pixel.x*1.6,0));vec3 d=world(uv+vec2(0,pixel.y*1.6)),e=world(uv-vec2(0,pixel.y*1.6));
    float contour=smoothstep(.07,.55,length(a-b)+length(d-e));c=mix(c,c*vec3(.88,1.01,1.07),k*.54);c=mix(c,vec3(.32,.85,.85),k*contour*(.16+.22*edge));
 }else if(m==11){ // Voidtear: mirrored fragments float in the frame, never invert the whole view.
    vec2 q=uv*vec2(9.,6.);float rnd=hash2(floor(q));float slant=fract(q.x)+.62*fract(q.y)-.83;float facet=step(.51,rnd)*smoothstep(.04,.18,abs(slant));
    float mask=smoothstep(.25,.57,r)*facet;vec2 mirror=vec2(uv.x+.026*sin(t*.55+rnd*7.0),1.-uv.y);
    c=mix(c,world(mirror)*vec3(1.04,.90,1.15),min(.48,k*mask*.35));float seam=1.-smoothstep(.018,.083,abs(slant));
    c+=vec3(.12,.052,.21)*k*seam*edge*(.4+.5*rnd);
 }
 // Final soft shoulder preserves black level, crosshair contrast and bright whites. World pass is before HUD.
 fragColor=vec4(clamp(c,0.,1.),texture(InSampler,uv).a);
}
