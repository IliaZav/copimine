package me.copimine.client;
import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import me.copimine.fabric.SealSceneFrame;
import me.copimine.cinematic.r7.R7PoseRig;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import static me.copimine.cinematic.r6.R6PoseRig.*;
import static me.copimine.client.NativeR6Rig.*;
/** Bounded, deterministic geometry. No particles or lights persist in the world. */
final class R6SceneFx {
 static final Identifier NEUTRAL=Identifier.fromNamespaceAndPath("copimine_r6_rig","textures/neutral.png");
 static final Vec3 UP=new Vec3(0,1,0),DOWN=new Vec3(0,-1,0);
 record F(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color){}
 static double unit(long seed,int i){long z=seed+0x9E3779B97F4A7C15L*(1L+i);z=(z^(z>>>30))*0xBF58476D1CE4E5B9L; z=(z^(z>>>27))*0x94D049BB133111EBL;return ((z^(z>>>31))>>>11)*0x1.0p-53;}
 static int col(int r,int g,int b,double a){return (int)Math.clamp(a,0,255)<<24|r<<16|g<<8|b;}
 static double env(double a,double b,double c,double d,double t){return ease(a,b,t)*(1-ease(c,d,t));}
 static Vec3 rim(Vec3 m,Vec3 x,Vec3 z,double theta,double gain,double t,long seed){
  double c=Math.cos(theta),s=Math.sin(theta),grain=Math.sin(c*13+(seed&7))*.12+Math.sin(c*31+2)*.07;
  return m.add(x.scale(c*(2+8.2*gain))).add(z.scale((Math.copySign(Math.pow(Math.abs(s),1.40),s)*(1.14+.25*Math.cos(3*c+t*.015)+.17*Math.sin(10*c+1.4))*gain+grain*gain)));
 }
 static void ribbon(List<F> out,Vec3 a,Vec3 b,double w0,double w1,Vec3 eye,int color){
  Vec3 n=b.subtract(a).cross(eye.subtract(a)).normalize();if(n.lengthSqr()<.5)return;
  out.add(new F(a.subtract(n.scale(w0)),a.add(n.scale(w0)),b.add(n.scale(w1)),b.subtract(n.scale(w1)),color));
 }
 static double forkProgress(double t){return ease(R7PoseRig.CRACK,68,t);}
 static double closeProgress(double t){return ease(R7PoseRig.MERGE,85,t);}
 static double mouthProgress(double t){return ease(R7PoseRig.OPEN,R7PoseRig.RIFT_FULL,t);}
 static void lineOnRoof(List<F> out,Vec3 p,Vec3 q,double w,int color){
  Vec3 dx=q.subtract(p);if(dx.lengthSqr()<1e-8||w<=0)return;Vec3 a=new Vec3(dx.z,0,-dx.x).normalize().scale(w);
  out.add(new F(p.subtract(a),p.add(a),q.add(a),q.subtract(a),color));
 }
 private static Vec3 fork(Vec3 m,Vec3 x,Vec3 z,double a,double b,double converge,long seed,int k){
  double across=b*(1-.83*converge)+.08*Math.sin(a*1.6+k)*Math.min(1,Math.abs(b));
  return m.add(x.scale(a*(1-.19*converge))).add(z.scale(across+.18*Math.sin(a*.71+(seed&7))));
 }
 static int fissures(List<F> out,double t,long seed,Vec3 m,Vec3 x,Vec3 z,double hScale){
  double spread=forkProgress(t),close=closeProgress(t),left=1-ease(88,113,t)*.86;if(spread<=.0001)return 0;
  int initial=out.size();m=m.add(0,-.017,0);
  for(int side:new int[]{-1,1}){
   Vec3 p=fork(m,x,z,0,0,close,seed,0);
   for(int i=1;i<=16;i++){double a=i*(8.8/16.0)*side*spread,b=(unit(seed,700+side*17+i)-.5)*.49;
    Vec3 q=fork(m,x,z,a,b,close,seed,0);
    lineOnRoof(out,p,q,(.062+.019*(1-i/16.))*hScale,col(10,4,22,248*left));
    lineOnRoof(out,p.add(0,-.016,0),q.add(0,-.016,0),(.024+.012*(1-close))*hScale,col(182,136,232,(185+45*close)*left));p=q;
   }
   for(int i=0;i<5;i++){double g=ease(37+4*i,64+i,t),local=close;
    if(g<.003)continue;double a=side*(1.15+i*1.41),hand=(i%2==0?1:-1)*side;
    Vec3 prev=fork(m,x,z,a,0,local,seed,i);
    for(int k=1;k<=4;k++){double u=k/4.;
     double ax=a+hand*.67*u*g+(unit(seed,560+side*23+i*17+k)-.5)*.47*g;
     double zb=hand*g*u*(.85+.22*i+.4*unit(seed,660+i))*((k&1)==0?.93:1.12);
     Vec3 q=fork(m,x,z,ax,zb,local,seed,i);
     double w=(.052-.017*u)*g*hScale;
     lineOnRoof(out,prev,q,w,col(14,6,25,244*left));
     if(k<4)lineOnRoof(out,prev.add(0,-.015,0),q.add(0,-.015,0),w*.42,col(168,124,218,168*left*g));
     prev=q;
    }
   }
  }
  return out.size()-initial;
 }
 static void ceiling(List<F> out,SealSceneFrame f,int roof,double t,Vec3 eye,Vec3 feet){
  double a=SealSceneMesh.apertureAngle(f.seed());Vec3 x=new Vec3(Math.cos(a),0,Math.sin(a)),z=new Vec3(-x.z,0,x.x);
  // This is on the signed UNDERSIDE, never digs a block or anticipates the real roof contact at 420.
  Vec3 m=new Vec3(f.startX(),roof-.078,f.startZ());
  double hScale=Math.clamp((roof-f.landY())/28.0,1.0,1.9);
  if(t<118)fissures(out,t,f.seed(),m,x,z,hScale);
  double gain=mouthProgress(t),end=1-ease(800,836,t)*.65;if(gain<.001)return;
  AuthoredFault.emit(out,f,roof,t,eye);
  double beam=env(112,177,641,746,t);
  if(beam>.001){
   Vec3 high=m.add(x.scale(-.6)).add(0,-.14,0),low=feet.add(0,2.4,0).add(x.scale(.45));
   ribbon(out,high,low,1.08,.24,eye,col(102,48,192,42*beam));
   ribbon(out,high.add(z.scale(.2)),low.add(z.scale(.17)),.29,.10,eye,col(170,108,233,54*beam));
   for(int i=0;i<3;i++){Vec3 a0=m.add(x.scale((i-1)*1.04)).add(z.scale(.35*Math.sin(t*.012+i))),a1=feet.add(0,3.55,0).add(x.scale((i-1)*.92));
    ribbon(out,a0,a1,.072+.019*i,.015,eye,col(169,94,224,43*beam));}
  }
 }
 static void wounds(List<F> out,SealSceneFrame f,double t,Vec3 eye,Vec3 feet,ChameleonGuardianGeometry.GuardianPose p,float yaw){
  long seed=f.seed();Vec3 w=NativeR7Rig.wound(feet,yaw,p);Basis b=basis(feet,yaw,p);
  // Primary contact accent is deliberately NOT randomly delayed. Short, warm,
  // spatially pinned on the puncture; the separate cool spray/drips follow.
  double strike=t-R7PoseRig.CONTACT;
  if(strike>=0&&strike<10){
   double fade=1-ease(2,10,strike);
   for(int i=0;i<24;i++){
    double a=6.28318530718*(i/24.+.066*unit(seed,800+i));
    double r=(.18+.125*strike)*(.48+.52*unit(seed,855+i));
    Vec3 d=b.across().scale(Math.cos(a)*r).add(b.up().scale(Math.sin(a)*r*.77))
     .add(b.back().scale(.14+.053*strike*(1+.22*Math.sin(a))));
    Vec3 v=w.add(d);
    double width=(.036+.047*unit(seed,922+i))*fade;
    ribbon(out,v,v.add(d.normalize().scale(.10+.068*strike)),width,width*.15,eye,
     i%6==0?col(243,68,135,239*fade):col(219,34,72,232*fade));
   }
  }
  for(int i=0;i<38;i++){double dt=t-(R7PoseRig.CONTACT+unit(seed,200+i)*3.2);if(dt<0||dt>20)continue;
   double a=unit(seed,300+i)*Math.PI*2,s=.045+.115*unit(seed,400+i);
   Vec3 dir=b.across().scale(s*Math.cos(a)).add(b.back().scale(.12+s*Math.sin(a))).add(b.up().scale(.035+.088*unit(seed,500+i)));
   Vec3 q=w.add(dir.scale(dt)).add(0,-.0048*dt*dt,0);
   int color=i%3==0?col(168,72,211,213*(1-dt/21)):col(154,35,74,237*(1-dt/21));
   ribbon(out,q,q.add(dir.scale(1.38)).add(0,-.012*dt,0),.046,.009,eye,color);}
  for(int i=0;i<32;i++){double at=299+i*2.52+unit(seed,640+i)*.73,dt=t-at;if(dt<0||dt>46)continue;
   double y=w.y-.017*dt*dt;if(y<=f.landY()+.05)continue;Vec3 q=new Vec3(w.x+.12*Math.sin(i),y,w.z+.09*Math.cos(i));
   ribbon(out,q,q.add(0,Math.min(.46,.13+.017*dt),0),.018,.032,eye,col(i%6==0?146:113,i%6==0?47:28,i%6==0?185:69,222));}
  for(int slot=0;slot<4;slot++){double dt=t-R7PoseRig.birth(slot);if(dt<0||dt>12)continue;Vec3 o=root(slot,feet,yaw,p);
   for(int k=0;k<4;k++){double a=unit(seed+slot,k)*Math.PI*2;Vec3 v=b.back().scale(.055+.021*k).add(b.across().scale(.06*Math.cos(a))).add(b.up().scale(.06*Math.sin(a)));
    Vec3 q=o.add(v.scale(dt)).add(0,-.002*dt*dt,0);
    ribbon(out,q,q.add(v.scale(1.7)),.024,.007,eye,col(156,51,127,178*(1-dt/13)));}}
 }
 static void pulse(List<F> out,SealSceneFrame f,int roof,double t,Vec3 feet){
  if(true||t<790||t>821)return;double dt=t-790,g=1-ease(8,31,dt);long seed=f.seed();
  for(int lane=0;lane<2;lane++){double u=Math.max(0,dt-3*lane)/31, r=.34+Math.min(f.radius()*.35,14)*(1-Math.pow(1-Math.min(1,u),2.1));
   for(int i=0;i<52;i++){if((i+lane*11)%17==0)continue;double a=i*Math.PI*2/52,b=(i+1)*Math.PI*2/52;
    double y=f.landY()+.09+.035*Math.sin(i*.77+dt*.11),w=(.26-.14*u)*(1-.3*lane);
    Vec3 o=new Vec3(feet.x,y,feet.z),x=new Vec3(Math.cos(a),0,Math.sin(a)),z=new Vec3(Math.cos(b),0,Math.sin(b));
    out.add(new F(o.add(x.scale(r)),o.add(z.scale(r)),o.add(z.scale(r+w)),o.add(x.scale(r+w)),col(lane==0?191:119,lane==0?112:57,234,(lane==0?184:102)*g)));}}
 }
 static List<F> faces(Vec3 eye,SealSceneFrame f,int roof,double t,Vec3 feet,ChameleonGuardianGeometry.GuardianPose p,float yaw){ArrayList<F> out=new ArrayList<>(200);ceiling(out,f,roof,t,eye,feet);wounds(out,f,t,eye,feet,p,yaw);pulse(out,f,roof,t,feet);return out;}
 static int draw(SubmitNodeCollector out,Vec3 eye,SealSceneFrame f,int roof,double t,Vec3 feet,ChameleonGuardianGeometry.GuardianPose p,float yaw){
  var fs=faces(eye,f,roof,t,feet,p,yaw);if(fs.isEmpty())return 0;
  out.submitCustomGeometry(new PoseStack(),RenderTypes.entityTranslucentEmissive(NEUTRAL),(mat,sink)->{
   for(F q:fs){Vec3 n=q.b.subtract(q.a).cross(q.c.subtract(q.a)).normalize();if(n.dot(eye.subtract(q.a))<0){vert(mat,sink,q.d,eye,q.color,n.reverse());vert(mat,sink,q.c,eye,q.color,n.reverse());vert(mat,sink,q.b,eye,q.color,n.reverse());vert(mat,sink,q.a,eye,q.color,n.reverse());}
    else{vert(mat,sink,q.a,eye,q.color,n);vert(mat,sink,q.b,eye,q.color,n);vert(mat,sink,q.c,eye,q.color,n);vert(mat,sink,q.d,eye,q.color,n);}}});return fs.size();
 }
 static void vert(PoseStack.Pose p,VertexConsumer sink,Vec3 q,Vec3 e,int c,Vec3 n){sink.addVertex(p,(float)(q.x-e.x),(float)(q.y-e.y),(float)(q.z-e.z)).setColor(c).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(p,(float)n.x,(float)n.y,(float)n.z);}
}
