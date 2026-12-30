#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
layout(location=0) in vec2 texCoord;
layout(std140) uniform SamplerInfo { vec2 OutSize; vec2 InSize; };
layout(std140) uniform Wave2VisionConfig { vec4 Amount; };
layout(location=0) out vec4 fragColor;
vec2 bounded(vec2 q){return clamp(q,.5/InSize,vec2(1.)-.5/InSize);}
void main(){vec2 aspect=vec2(OutSize.x/max(1.,OutSize.y),1.);vec2 p=(texCoord-.5)*aspect;float r=length(p),power=clamp(Amount.x,0.,.9),phase=clamp(Amount.y,0.,1.);float local=exp(-r*r*5.2);float twist=power*.78*local*sin(phase*3.14159265);float c=cos(twist),s=sin(twist);vec2 rotated=mat2(c,-s,s,c)*p;float lens=1.+power*.58*exp(-r*r*6.5);vec2 uv=rotated*lens/aspect+.5;vec2 split=normalize(p+vec2(.0001))*power*.0085*local/aspect;vec3 color=vec3(texture(InSampler,bounded(uv+split)).r,texture(InSampler,bounded(uv)).g,texture(InSampler,bounded(uv-split)).b);float halo=power*.34*exp(-pow((r-.17)/.055,2.))*smoothstep(.08,.42,phase)*(1.-smoothstep(.48,.60,phase));float burst=smoothstep(.42,.51,phase)*(1.-smoothstep(.56,.95,phase));float core=power*burst*.62*exp(-r*r*4.2);float waveR=max(0.,(phase-.45)*2.1);float shock=power*burst*.40*exp(-pow((r-waveR)/.095,2.));vec3 bloom=vec3(.78,.36,1.)*halo+vec3(.96,.68,1.)*core+vec3(.64,.20,1.)*shock;fragColor=vec4(clamp(color+bloom,0.,1.),1.);}
