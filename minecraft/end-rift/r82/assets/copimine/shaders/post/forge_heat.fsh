#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(std140) uniform CopiMineForgeHeat { vec4 Amount; };
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
float hot(vec3 rgb){float warmth=rgb.r-max(rgb.b*.93,rgb.g*.71);return smoothstep(.075,.34,warmth)*smoothstep(.17,.56,max(rgb.r,dot(rgb,vec3(.30,.58,.12))));}
void main(){vec2 uv=texCoord,px=1./vec2(textureSize(InSampler,0));vec3 source=texture(InSampler,uv).rgb;
// A thermal plume refracts neutral masonry immediately ABOVE bright lava, never an orange veil on the player's entire view.
vec2 off=vec2(0.,max(.011,px.y*5.));float a=hot(source),b=hot(texture(InSampler,clamp(uv-off,px,1.-px)).rgb),c=hot(texture(InSampler,clamp(uv-2.6*off,px,1.-px)).rgb);
float gas=clamp(.24*a+.80*b+.49*c,0.,1.);float t=Amount.y;
// Combine crisp rising convection with a gentle low-frequency heat shimmer.
float lowShimmer=0.45*sin(uv.y*16.-t*0.85+0.9*cos(uv.x*11.+t*0.6));
vec2 flow=vec2(sin(uv.y*65.-t*1.45+1.5*sin(uv.x*38.+t))+.46*sin(uv.x*51.+uv.y*41.+t*1.7)+lowShimmer,.38*cos(uv.x*41.-t+uv.y*34.)+.20*sin(uv.y*19.-t*0.75));
float clearAim=mix(0.,1.,smoothstep(.025,.19,length((uv-.5)*vec2(1.45,1.))));
vec2 bend=px*min(6.5,1.8+.0030/px.y)*gas*clearAim*Amount.x*flow;vec3 scene=texture(InSampler,clamp(uv+bend,px,1.-px)).rgb;
// Chromatic dispersion stays inside the rising plume.
float thin = .38*gas*clearAim*Amount.x;
scene.r = mix(scene.r,texture(InSampler,clamp(uv+1.38*bend,px,1.-px)).r,thin);
scene.b = mix(scene.b,texture(InSampler,clamp(uv+.62*bend,px,1.-px)).b,thin);
vec3 glow=clearAim*vec3(.090,.042,.012)*max(b-.4*a,0.)*Amount.x;// Preserve cold silhouettes. Thin bright seams scatter onto adjacent stone.
vec3 left=texture(InSampler,clamp(uv-vec2(px.x*4.,0.),px,1.-px)).rgb;
vec3 right=texture(InSampler,clamp(uv+vec2(px.x*4.,0.),px,1.-px)).rgb;
float rim=max(0.,max(hot(left),hot(right))-a);
glow+=vec3(.118,.035,.005)*clearAim*Amount.x*rim*(.85+.15*sin(t*2.7+uv.y*15.));
fragColor=vec4(clamp(scene+glow,0.,1.),1.);}
