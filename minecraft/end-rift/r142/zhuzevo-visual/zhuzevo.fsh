#version 330
#extension GL_ARB_separate_shader_objects : require
// Fictional Жужево: one fixed random main view per dose, independently seeded transient anomalies.
// One world-only pass. No text, overlays, exposure flashes, feedback or camera changes.
uniform sampler2D InSampler;
layout(std140) uniform TripConfig { vec4 Dye; vec4 Drift; vec4 Style; };
layout(std140) uniform CopimineTripEnvelope { vec4 GradeTime; };
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
const vec3 LUMA=vec3(.2126,.7152,.0722);
const float TAU=6.28318530718;
uint hashU(uint x){x^=x>>16u;x*=0x7feb352du;x^=x>>15u;x*=0x846ca68bu;x^=x>>16u;return x;}
float rnd(uint x){return float(hashU(x)&0x00ffffffu)/16777216.;}
float lum(vec3 c){return dot(c,LUMA);}
vec3 world(vec2 p){return texture(InSampler,clamp(p,vec2(.001),vec2(.999))).rgb;}
vec2 rot(vec2 p,float a){return mat2(cos(a),-sin(a),sin(a),cos(a))*p;}
vec2 cap(vec2 d,float r){return d*min(1.,r/max(length(d),.00001));}
vec3 tint(vec3 c,vec3 tone,float saturation){float y=lum(c);vec3 p=(vec3(y)+(c-y)*saturation)*tone;return clamp(p+vec3(y-lum(p)),0.,1.);}
float softNoise(vec2 p){vec2 s=floor(p),f=fract(p);f=f*f*(3.-2.*f);uint a=uint(int(s.x)+8192)*73856093u,b=uint(int(s.y)+8192)*19349663u;return mix(mix(rnd(a^b),rnd((a+73856093u)^b),f.x),mix(rnd(a^(b+19349663u)),rnd((a+73856093u)^(b+19349663u)),f.x),f.y);}
vec3 chromatic(vec2 q,vec2 d){vec3 a=world(q+d),b=world(q),c=world(q-d);return vec3(a.r,b.g,c.b);}
vec3 spectral(float l,vec3 a,vec3 b,vec3 c){return mix(mix(a,b,smoothstep(.04,.60,l)),c,smoothstep(.46,.93,l));}
float contour(vec2 q,vec2 px){return smoothstep(.08,.58,length(world(q+vec2(px.x,0))-world(q-vec2(px.x,0)))+length(world(q+vec2(0,px.y))-world(q-vec2(0,px.y))));}
vec3 mainView(int id,vec2 uv,vec2 p,vec2 px,float asp,float r,float a,float e,float o,float t,float k){
 vec3 raw=world(uv),c=raw;vec2 q=uv;float y=lum(raw);
 if(id==0){ // Hollow tunnel: closing ink-blue depth rings and asymmetric corridor squeeze.
  float b=.5+.5*sin(r*27.-t*.8);q=uv+cap(-p*(.20+.13*b)*e,.12)*k;
  c=tint(world(q),vec3(.51,.68,1.51),.61);c*=1.-.40*o; c+=vec3(.018,.04,.12)*pow(b,8.)*o;
 }else if(id==1){ // Red phantom twin: separated silhouette with cold negative ghost.
  vec2 d=vec2(.045+.016*sin(t*.71),-.025)*e*k;c=mix(tint(world(uv+d),vec3(1.63,.43,.48),1.45),tint(world(uv-d*.83),vec3(.34,1.28,1.38),.53),.38+.14*o);c+=vec3(.095,.012,.018)*o;
 }else if(id==2){ // Broken reflection: uneven reflective shards around peripheral field.
  vec2 cell=floor(uv*vec2(8.,6.));float h=softNoise(cell*7.31);vec2 f=fract(uv*vec2(8.,6.));float seam=abs(f.x+.77*f.y-.93);float m=smoothstep(.035,.12,seam)*smoothstep(.20,.43,h)*o;
  vec3 reflected=world(vec2(1.-uv.x,uv.y)+vec2(.022*sin(h*9.+t*.55),.015*cos(t*.62+h*5.)));c=mix(tint(raw,vec3(.71,.91,1.31),.42),reflected*vec3(.96,.80,1.05),m*.76);c+=vec3(.09,.021,.12)*(1.-smoothstep(.014,.067,seam))*o;
 }else if(id==3){ // Charcoal pressure: dark drawn contours with narrow burnt ochre relief.
  float line=contour(uv,px*3.);c=mix(vec3(y*.75),vec3(.60,.38,.20)*(.38+.45*y),line*.78);c*=1.-o*.24;c=tint(c,vec3(1.35,.86,.54),.65);
 }else if(id==4){ // Violet mercury: fluid shear and bruised, deep-purple light.
  vec2 d=vec2(sin(p.y*18.-t*.85+cos(p.x*11.)*1.6)*.049,cos(p.x*15.+t*.78)*.034);q=uv+cap(d,.075)*e*k;c=tint(world(q),vec3(.96,.42,1.66),1.42);c=mix(c,c.bgr,.17*o);
 }else if(id==5){ // Dissonant ribbons: separated vertical planes, acid cyan and green.
  float bands=sin(p.x*41.+sin(t*.36)*.85);float slope=smoothstep(-.40,.40,bands)*2.-1.;q=uv+vec2(.024*slope,.065*slope*sin(p.y*7.+t*.68))*e*k;c=tint(world(q),vec3(.46,1.45,.82),1.2);c+=vec3(.014,.08,.065)*pow(.5+.5*bands,9.)*o;
 }else if(id==6){ // Ink bloom: softly drifting irregular islands consume peripheral colors.
  float n=softNoise(uv*7.+vec2(.07*t,-.04*t))*.70+.30*softNoise(uv*18.-vec2(.045*t,.1));float blot=smoothstep(.28,.65,n)*o;
  c=mix(tint(raw,vec3(.69,1.07,.62),.56),vec3(.10,.17,.12)+raw*.32,blot*.78);c+=vec3(.01,.06,.02)*smoothstep(.45,.54,n)*(1.-smoothstep(.55,.65,n))*o;
 }else if(id==7){ // Bleached nightmare: silver monochrome, high but bounded contrast.
  float n=smoothstep(.16,.88,y);c=vec3(n*.82+.07);c=mix(c,vec3(.24,.21,.27)*(.55+.55*n),o*.48);c+=vec3(.05,.02,.08)*contour(uv,px*2.7)*e;
 }else if(id==8){ // Impossible rings: an off-axis optical iris without any HUD glyph.
  vec2 d=(uv-vec2(.56+.035*sin(t*.36),.47+.028*cos(t*.45)))*vec2(asp,1.);float l=length(d),theta=atan(d.y,d.x+1e-5);float ring=sin(38.*l+2.2*sin(theta*5.)-t*.66);q=uv+cap(p*ring*.10,.075)*e*k;c=tint(world(q),vec3(1.39,.62,.91),1.1);c*=1.-.28*pow(.5+.5*ring,7.)*o;
 }else if(id==9){ // Shadow echoes: offset dark parallax silhouettes, muted steel and plum.
  vec2 d=vec2(-.059,.024+.012*sin(t*.62))*e*k;vec3 a=world(uv+d),b=world(uv-d*.32);float ghost=clamp(lum(b)-lum(a)+.32,.16,.90);c=mix(tint(b,vec3(.75,.82,1.14),.30),vec3(lum(a)*.70)*vec3(.72,.79,1.14),ghost*.68*e);c*=.93-.16*o;
 }else if(id==10){ // Angular kaleidoscope: folded faceted content only beyond targeting region.
  float slice=TAU/7.;float fold=abs(mod(a+t*.115+slice*.5,slice)-slice*.5);vec2 mirror=vec2(cos(fold),sin(fold))*r/vec2(sqrt(asp),1.);q=.5+rot(mirror,.39);c=mix(tint(raw,vec3(1.14,.91,.62),.80),tint(world(q),vec3(.92,.56,1.46),1.32),o*.78);
 }else if(id==11){ // Crumbling mosaic: chunky displaced blocks and limited pigments.
  vec2 grid=vec2(41.,28.);vec2 cell=floor(uv*grid),f=fract(uv*grid);float h=softNoise(cell*3.9);vec2 at=(cell+.5)/grid;at+=vec2(.013*(h-.5),.020*sin(h*8.+t*.4))*e*k;c=floor(world(at)*6.+.5)/6.;c=tint(c,vec3(.56,1.38,1.21),.84);c*=1.-.13*(smoothstep(.80,.98,f.x)+smoothstep(.80,.98,f.y))*.5*e;
 }else if(id==12){ // Narrowing passage: anisotropic perspective with cold stone shadows.
  vec2 d=vec2(-p.x*.31*(.5+.5*pow(abs(p.y)*2.,.65)),p.y*.19);q=uv+cap(d,.125)*e*k;c=tint(world(q),vec3(.46,.81,1.42),.72);c*=.98-.32*o*abs(p.x)*2.;
 }else if(id==13){ // Tilted sea: slow roll and snaking floor without whole-screen rotation.
  vec2 d=(rot(p,.28*sin(t*.55+r*4.))-p)+vec2(.055*sin(p.y*13.+t*.57),.028*cos(p.x*10.-t*.64));q=uv+cap(d,.11)*e*k;c=tint(world(q),vec3(.82,1.19,.47),1.14);c*=.99-.14*o;
 }else if(id==14){ // Corroded amber: organic corrosion in the geometry highlights.
  float n=softNoise(uv*13.+vec2(t*.038,-t*.04));float line=contour(uv,px*2.1);c=spectral(y,vec3(.10,.08,.045),vec3(.65,.39,.12),vec3(.99,.85,.53));c*=.83+.24*n;c=mix(c,vec3(.32,.23,.09),line*.38*e);
 }else if(id==15){ // Misregistered spectrum: unstable channel alignment and magenta shadows.
  vec2 d=cap(p*.105+vec2(.012*sin(t*.64),.010*cos(t*.5)),.060)*e*k;c=chromatic(uv,d);c=tint(c,vec3(1.38,.54,1.08),1.48);
 }else if(id==16){ // Drifting vapor: soft color-negative haze pockets, bounded opacity.
  float n=softNoise(uv*5.+vec2(-t*.08,t*.055));float mask=smoothstep(.36,.76,n)*o;vec2 w=vec2(.018*sin(p.y*13.+t*.73),.035*cos(p.x*9.-t*.55))*e*k;
  c=mix(tint(world(uv+w),vec3(.60,1.17,1.28),.57),tint(1.-world(uv-w*.4),vec3(.9,.65,1.22),.60),mask*.65);
 }else if(id==17){ // Crushing corners: bowed lens with hard copper-purple shadows.
  float corner=pow(abs(p.x)*2.*abs(p.y)*2.,.54);q=uv+cap(p*(.24*corner+.06*cos(r*7.+t*.56)),.13)*e*k;c=tint(world(q),vec3(1.36,.71,.65),.74);c*=1.-.46*corner*o;c+=vec3(.033,.016,.06)*corner;
 }else if(id==18){ // Falling projection: stretched spectral after-images along a slow vertical drift.
  vec2 d=vec2(.018*sin(t*.65+p.y*8.),-.073)*e*k;c=tint(mix(world(uv),world(uv+d),.55),vec3(.61,.96,1.44),1.34);c=mix(c,tint(world(uv+d*.65),vec3(1.54,.56,.64),.91),.22*o);c*=.96-.19*o;
 }else{ // Black-water ripples: ink blue and violet with rolling uneven ripple lines.
  float w=sin(r*25.-t*.88+2.5*sin(a*3.+t*.37));q=uv+cap(p*w*.14,.09)*e*k;c=spectral(lum(world(q)),vec3(.035,.035,.15),vec3(.29,.21,.54),vec3(.74,.85,.89));c+=vec3(.025,.055,.10)*pow(.5+.5*w,6.)*o;
 }
 return clamp(c,0.,1.);
}
// Independent short anomalies. Each bounded slot is dark between events; smooth boundaries in both layers.
vec2 event(uint seed,float t,float period,uint salt){
 float slot=floor(t/period),age=t-slot*period;uint s=hashU(seed^salt^uint(max(0.,slot))*0x9e3779b9u);float begin=.19+rnd(s^0x3f31u)*.67;float length=period-1.10-begin-rnd(s^0x812du)*.35;
 float fade=smoothstep(begin,begin+.54,age)*(1.-smoothstep(begin+length-.65,begin+length,age));
 return vec2(float(hashU(s^0xad38u)%7u),rnd(s^0x76f2u)<.76?fade:0.);
}
vec3 anomaly(vec3 c,int m,float weight,vec2 uv,vec2 p,float r,float a,float o,float t,float k,vec2 px){
 if(weight<.0001)return c;float w=weight*k*o;vec2 d=vec2(.024*sin(7.*p.y+t*.7),.018*cos(p.x*11.-t*.55))*o*k;
 if(m==0){float line=contour(uv,px*3.);c=mix(c,vec3(.14,.23,.27),w*line*.34);}
 else if(m==1)c=mix(c,world(uv+d+vec2(.029,0))*vec3(.86,.95,1.02),w*.34);
 else if(m==2)c*=1.-w*.31*smoothstep(.42,.73,softNoise(uv*5.+vec2(t*.051,-t*.047)));
 else if(m==3)c=mix(c,chromatic(uv,cap(p*.055,.031)*k*o),w*.31);
 else if(m==4){float ring=pow(.5+.5*cos(r*27.+a*2.-t*.8),5.);c*=1.-w*.25*ring;}
 else if(m==5)c=mix(c,tint(c,vec3(1.25,.78,.85),.72),w*.43);
 else c=mix(c,world(uv-d)*vec3(.82,.88,.99),w*.36);
 return c;
}
void main(){
 vec2 uv=texCoord;vec4 raw=texture(InSampler,uv);
 float en=clamp(GradeTime.x,0.,1.33),access=clamp(GradeTime.z,0.,1.);
 if(en<.0001||access<.0001||GradeTime.w<.5){fragColor=raw;return;}
 uint seed=uint(clamp(GradeTime.w,1.,8388608.));int id=int(hashU(seed^0x3e92a1abu)%20u);
 float k=(1.-exp(-1.72*en))*access;float t=max(0.,GradeTime.y);
 vec2 dims=vec2(textureSize(InSampler,0)),px=1./max(dims,vec2(1.));vec2 p=uv-.5;float asp=clamp(dims.x/max(1.,dims.y),1.,2.3);vec2 field=p*vec2(sqrt(asp),1.);float r=length(field),a=atan(field.y,field.x+1e-6);
 float e=smoothstep(.08,.50,r),o=smoothstep(.19,.57,r),aim=smoothstep(.04,.22,r);
 vec3 c=mainView(id,uv,p,px,asp,r,a,e,o,t,k);
 // The single fixed main effect never switches. Independent anomalies fade in/out, no abrupt overall exposure changes.
 vec2 x=event(seed,t,4.7,0xf2da8481u),z=event(seed,t,7.3,0xbcaf13e9u);
 c=anomaly(c,int(x.x),x.y,uv,p,r,a,o,t,k,px);c=anomaly(c,int(z.x),z.y*.62,uv,p,r,a,o,t,k,px);
 float power=clamp(Style.y,.80,1.35);vec3 central=tint(raw.rgb,mix(vec3(.86,.91,1.05),Dye.rgb,.18),.82);c=mix(central,c,.15+.85*aim);
 c=mix(raw.rgb,c,clamp(k*(.62+.36*e)*power,0.,.94));
 float oldY=lum(raw.rgb),newY=lum(c),limit=(.15+.19*o)*access;
 // Uniform low-contrast surfaces keep a mostly stationary luminance baseline; moving patterns retain color and local contrast.
 float detail=contour(uv,px*3.);float steady=oldY-(.025+.055*o)*k;
 float guarded=mix(steady,newY,.28+.72*detail);
 c+=vec3(clamp(guarded,oldY-limit,oldY+limit)-newY);
 fragColor=vec4(clamp(c,0.,1.),raw.a);
}
