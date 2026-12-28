package me.copimine.client.finalrift;
import java.util.*;import com.mojang.blaze3d.vertex.PoseStack;import com.mojang.blaze3d.vertex.VertexConsumer;import me.copimine.fabric.finalrift.FractureFrame;import net.fabricmc.api.ClientModInitializer;import net.fabricmc.fabric.api.client.networking.v1.*;import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;import net.minecraft.client.Minecraft;import net.minecraft.client.multiplayer.ClientLevel;import net.minecraft.client.renderer.rendertype.RenderTypes;import net.minecraft.client.renderer.texture.OverlayTexture;import net.minecraft.client.renderer.SubmitNodeCollector;import net.minecraft.resources.Identifier;import net.minecraft.world.phys.Vec3;
public final class FractureClient implements ClientModInitializer{
 static final Identifier WHITE=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png");record Face(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int tint){}record Lease(FractureFrame f,FractureFrame prev,ClientLevel world,long received){}
 static Lease beam;public static volatile int beamFaces,chestFaces;static int lastKind;private static boolean valid(Lease l,double now){var m=Minecraft.getInstance();if(l==null||m==null||m.level!=l.world||m.player==null||!m.player.isAlive()||m.player.isSpectator()||now-l.received< -2||now-l.received>13)return false;var e=l.world.getEntity(l.f.entity());return e instanceof me.copimine.fabric.RiftMobs.Guardian g&&g.isAlive()&&g.phase()==0&&g.cast()==1;}
 public static Vec3 activeHeart(){var m=Minecraft.getInstance();var l=beam;return m!=null&&m.level!=null&&valid(l,m.level.getGameTime())&&l.f.kind()==2?l.f.start():null;}
 static void clear(){beam=null;SectorClient.clear();beamFaces=chestFaces=lastKind=0;}
 static void accept(FractureFrame f){var m=Minecraft.getInstance();if(m.level==null||m.player==null||!m.player.isAlive()||m.player.isSpectator()){clear();return;}if(f.kind()>=3){SectorClient.accept(f);return;}if(f.kind()!=1&&f.kind()!=2)return;
 var prev=beam;if(prev!=null&&prev.world==m.level&&(f.generation()<prev.f.generation()||f.generation()==prev.f.generation()&&f.tick()<prev.f.tick()))return;FractureFrame a=prev!=null&&prev.f.kind()==f.kind()&&prev.f.entity()==f.entity()&&prev.f.generation()==f.generation()&&f.tick()-prev.f.tick()<=6?prev.f:f;beam=new Lease(f,a,m.level,m.level.getGameTime());}
 public void onInitializeClient(){ClientPlayNetworking.registerGlobalReceiver(FractureFrame.ID,(p,ctx)->ctx.client().execute(()->accept(p.f())));ClientPlayConnectionEvents.JOIN.register((h,s,m)->clear());ClientPlayConnectionEvents.DISCONNECT.register((h,m)->clear());LevelRenderEvents.COLLECT_SUBMITS.register(ctx->{var q=ctx.levelState();draw(ctx.submitNodeCollector(),q.cameraRenderState.pos,q.gameTime+q.worldPartialTicks);});}
 static double ease(double u){u=Math.clamp(u,0,1);return u*u*(3-2*u);}static int rgb(int color,double a){return (Math.clamp((int)(255*a),0,255)<<24)|color;}
 static void quad(List<Face> out,Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color){out.add(new Face(a,b,c,d,color));}
 static Vec3 plane(Vec3 c,Vec3 right,Vec3 up,double angle,double radius){return c.add(right.scale(Math.cos(angle)*radius)).add(up.scale(Math.sin(angle)*radius));}
 static void tube(List<Face> out,Vec3 a,Vec3 b,double w0,double w1,int sides,int color,double roll){Vec3 axis=b.subtract(a).normalize();if(axis.lengthSqr()<.9)return;Vec3 cross=axis.cross(Math.abs(axis.y)>.93?new Vec3(1,0,0):new Vec3(0,1,0)).normalize(),up=axis.cross(cross).normalize();for(int k=0;k<sides;k++){double t=roll+Math.PI*2*k/sides,t1=t+Math.PI*2/sides;quad(out,plane(a,cross,up,t,w0),plane(a,cross,up,t1,w0),plane(b,cross,up,t1,w1),plane(b,cross,up,t,w1),color);}}
 static void ring(List<Face> out,Vec3 center,Vec3 right,Vec3 up,double rad,double thick,int segs,double spin,int color){for(int k=0;k<segs;k++){double a=spin+k*Math.PI*2/segs,b=spin+(k+1)*Math.PI*2/segs;tube(out,plane(center,right,up,a,rad),plane(center,right,up,b,rad),thick,thick,3,color,a);}}
 static void rib(List<Face> q,Vec3 core,Vec3 side,Vec3 front,double opening,double y,int sign,int index){var root=core.add(side.scale(sign*.62)).add(front.scale(-.23)).add(0,y+.13,0);var j=root.add(side.scale(sign*(.14+.27*opening))).add(front.scale(.17+.16*opening)).add(0,-.045,0);
 var tip=core.add(side.scale(sign*(.035+.60*opening))).add(front.scale(.30+.25*opening)).add(0,y-.11-.04*opening,0);tube(q,root,j,.09,.076,5,rgb(0x5c3945,1),index);tube(q,j,tip,.084,.024,5,rgb(0xe8c5ac,1),index*.7);tube(q,j.add(0,-.047,0),tip.add(0,-.035,0),.026,.009,3,rgb(0xac2863,.9),index);}
 static void heart(List<Face> q,Vec3 c,Vec3 side,Vec3 front,double scale,double time){var l=c.add(side.scale(-.14*scale)).add(0,.10*scale,0);var r=c.add(side.scale(.14*scale)).add(0,.11*scale,0);for(var n:List.of(l,r)){tube(q,n.add(0,.15*scale,0),n,.047*scale,.19*scale,7,rgb(0xff6285,1),time*.012);tube(q,n,c.add(0,-.27*scale,0),.19*scale,.035*scale,7,rgb(0xed144c,1),time*.012);}tube(q,c.add(front.scale(.14)).add(0,.19*scale,0),c.add(front.scale(.17)).add(0,-.17*scale,0),.044,.019,4,rgb(0xffdbac,1),0);}
 static void draw(SubmitNodeCollector out,Vec3 eye,double now){SectorClient.draw(out,eye,now);var l=beam;var m=Minecraft.getInstance();if(!valid(l,now)){beamFaces=chestFaces=lastKind=0;return;}
 var f=l.f;var entity=l.world.getEntity(f.entity());if(entity==null||!entity.isAlive()){clear();return;}double t=Math.clamp((now-l.received+1)/2,0,1);Vec3 source=l.prev.start().lerp(f.start(),t),target=l.prev.end().lerp(f.end(),t);Vec3 axis=target.subtract(source);double length=axis.length();if(length<.1)return;axis=axis.scale(1/length);
 var side=new Vec3(Math.cos(f.yaw()),0,Math.sin(f.yaw()));var front=new Vec3(-Math.sin(f.yaw()),0,Math.cos(f.yaw()));var q=new ArrayList<Face>(1400);double age=f.age()+Math.clamp(now-l.received,0,4);double opening=f.kind()==1?ease((age-4)/31):1;Vec3 core=source.add(front.scale(.06));
 for(int i=0;i<5;i++)for(int s:new int[]{-1,1})rib(q,core,side,front,ease((opening-.058*i)/(1.-.058*i)),.38-i*.174,s,i);heart(q,core.add(front.scale(.25)),side,front,(.85+.43*opening)*(1+.16*Math.pow(.5+.5*Math.cos(age*.34),12)+.08*Math.pow(.5+.5*Math.cos(age*.34-1.6),16)),age);chestFaces=q.size();
 // Blackened petals open around the living aperture. They fold away from the beam axis.
 for(int i=0;i<9;i++){
  double angle=2*Math.PI*i/9+age*.019;
  var d=side.scale(Math.cos(angle)).add(0,Math.sin(angle),0);
  var root=core.add(d.scale(.34)).subtract(front.scale(.14));
  var joint=core.add(d.scale(.54+.53*opening)).add(front.scale(.11));
  var claw=core.add(d.scale(.26+.96*opening)).add(front.scale(.48+.19*Math.cos(age*.09+i)));
  tube(q,root,joint,.115,.145,5,rgb(0x301c3a,1),angle);
  tube(q,joint,claw,.145,.004,5,rgb(0x853454,1),angle);
  tube(q,joint.add(d.scale(.148)),claw,.034,.002,3,rgb(0xff466c,.8),angle);
 }
 if(f.kind()==2){
  // Three emissive densities, travelling knots, 3 helical strands (incl. bright cyan), nozzle flare rings & target corona.
  var right=axis.cross(Math.abs(axis.y)>.92?side:new Vec3(0,1,0)).normalize();var up=axis.cross(right).normalize();Vec3 nozzle=source.add(axis.scale(.31));double active=ease((age-39)/5.);int steps=Math.max(2,Math.min(32,(int)Math.ceil(length/2.)));
  double pulse=.84+.16*Math.sin(age*.25);
  for(int j=0;j<8;j++){
   double a=j*Math.PI/4-age*.043;
   double flare=active*(.67+.34*pulse+.19*Math.sin(age*.31+3*a));
   Vec3 root=plane(nozzle,right,up,a,.38*active);
   Vec3 joint=plane(nozzle.add(axis.scale(.45)),right,up,a+.19,flare);
   tube(q,root,joint,.064*active,.047*active,4,rgb(0xffc7fa,.82),a);
   tube(q,joint,plane(nozzle.add(axis.scale(1.48)),right,up,a+.45,.76*flare),.047*active,.003,3,rgb(0x83deff,.74),a);
  }
  // Blooming nozzle flare rings at source.
  ring(q,nozzle,right,up,(.44+.16*pulse)*active,.052*active,12,age*.09,rgb(0xc67dff,.78*active));
  ring(q,nozzle.add(axis.scale(.24)),right,up,(.24+.10*pulse)*active,.034*active,10,-age*.14,rgb(0x88efff,.92*active));

  Vec3 prev=nozzle;double lastRadius=.20;for(int j=1;j<=steps;j++){double u=j/(double)steps;Vec3 cur=source.lerp(target,u);double swell=1.02+.32*Math.sin(u*Math.PI)+.025*Math.sin(u*19-age*.24);
   tube(q,prev,cur,lastRadius*active,swell*active,10,rgb(0x7638ce,.32),.13);
   tube(q,prev,cur,lastRadius*.59*active,swell*.59*active,8,rgb(0x8673e9,.62),.22);
   tube(q,prev,cur,lastRadius*.37*active,swell*.37*active,8,rgb(0xffeafd,1),.08);
   // Original 2 helical strands + 3rd thin bright cyan helical strand.
   for(int k=0;k<3;k++){
    double twist=k==2?Math.PI*10:Math.PI*6;
    double speed=k==2?-.18:-.11;
    double phase=k==2?Math.PI*.5:k*Math.PI;
    double rMul=k==2?1.12:(k==0?.90:.95);
    double a0=((j-1.)/steps)*twist+age*speed+phase,a1=u*twist+age*speed+phase;
    Vec3 p=plane(prev,right,up,a0,lastRadius*rMul),b=plane(cur,right,up,a1,swell*(k==2?1.12:.95));
    double w0=k==2?.024:.040,w1=k==2?.020:.035;
    int col=k==0?rgb(0xc285ff,.77):k==1?rgb(0x9fe5ff,.77):rgb(0x7ef2ff,.88);
    tube(q,p,b,w0*active,w1*active,3,col,u);
   }
   prev=cur;lastRadius=swell;
  }
  for(int j=0;j<3;j++){double u=((age*.015+j/3.)%1+1)%1,rad=.80+.22*Math.sin(Math.PI*u);Vec3 p=source.lerp(target,u);ring(q,p,right,up,rad,.053,10,0,rgb(0xab72fa,.6));}
  // Pulsing target impact corona + radial flare spikes.
  double cPulse=.80+.28*Math.sin(age*.31);
  ring(q,target,right,up,(.78+.22*cPulse)*active,.058*active,14,-age*.12,rgb(0xb074ff,.80*active));
  ring(q,target.subtract(axis.scale(.18)),right,up,(.44+.18*cPulse)*active,.040*active,10,age*.19,rgb(0xe8f9ff,.94*active));
  for(int s=0;s<6;s++){
   double ang=s*Math.PI/3+age*.075;
   Vec3 inner=plane(target,right,up,ang,.32*active);
   Vec3 outer=plane(target,right,up,ang,(1.15+.45*cPulse)*active).subtract(axis.scale(.25));
   tube(q,inner,outer,.036*active,.010*active,3,rgb(s%2==0?0x7ef2ff:0xf2d8ff,.86*active),ang);
  }
 }else {double h=ease(age/40);for(int k=0;k<3;k++){double ph=k*2.094+age*.078;Vec3 p=source.add(side.scale(Math.cos(ph)*(.83-.39*h))).add(0,Math.sin(ph)*.68,0).add(front.scale(.3));tube(q,p,source.add(front.scale(.37)),.032,.013,4,rgb(0xd19cf5,.38+.45*h),ph);}}
 beamFaces=q.size()-chestFaces;if(Boolean.getBoolean("copimine.qa.finalBeam")&&lastKind!=f.kind()){System.out.println("FINAL_BEAM_NATIVE_RENDER kind="+f.kind()+" age="+age+" meshFaces="+beamFaces+" rigRibs="+chestFaces+" width="+length);lastKind=f.kind();}
 // The heart, exposed ribs and beam spine write depth FIRST. Only the corona/strands blend.
 double fade=Math.clamp((13.-(now-l.received))/6.,0.,1.);var solid=new ArrayList<Face>();var glow=new ArrayList<Face>();
 for(var x:q){if((x.tint>>>24)==255&&fade>=.999)solid.add(x);else if(fade>0)glow.add(fade>=.999?x:new Face(x.a,x.b,x.c,x.d,((int)((x.tint>>>24)*fade)<<24)|(x.tint&0xffffff)));}
 if(!solid.isEmpty())out.submitCustomGeometry(new PoseStack(),RenderTypes.entitySolid(WHITE),(pose,b)->emitFaces(pose,b,eye,solid));
 if(!glow.isEmpty())out.submitCustomGeometry(new PoseStack(),RenderTypes.entityTranslucentEmissive(WHITE),(pose,b)->emitFaces(pose,b,eye,glow));
 }
 static void emitFaces(PoseStack.Pose pose,VertexConsumer b,Vec3 eye,List<Face> faces){for(var x:faces){var n=x.b.subtract(x.a).cross(x.c.subtract(x.a)).normalize();vert(pose,b,eye,x.a,n,x.tint,0,1);vert(pose,b,eye,x.b,n,x.tint,1,1);vert(pose,b,eye,x.c,n,x.tint,1,0);vert(pose,b,eye,x.d,n,x.tint,0,0);}}
 static void vert(PoseStack.Pose m,VertexConsumer b,Vec3 eye,Vec3 p,Vec3 n,int c,float u,float v){b.addVertex(m,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z)).setColor(c).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0).setNormal(m,(float)n.x,(float)n.y,(float)n.z);}
}
