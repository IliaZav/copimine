package me.copimine.client;
import com.mojang.blaze3d.vertex.*;
import java.util.*;
import me.copimine.fabric.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.level.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
/** V8 visual, same physical samples and projected footprint as authoritative server. */
public final class SealTentacleStrikeClient implements ClientModInitializer{
 static final Identifier MARK=Identifier.fromNamespaceAndPath("copimine","textures/effect/white.png"),ATLAS=Identifier.fromNamespaceAndPath("copimineclient","textures/entity/end_rift_giant_tentacle_hd.png");
 static SealTentacleStrikeClient instance;private ClientLevel world;private final Lease lease=new Lease();
 @Override public void onInitializeClient(){
   instance=this;SealBodySweepClient.register();
   ClientPlayNetworking.registerGlobalReceiver(SealTentacleStrikeFrame.TYPE,(f,ctx)->{
    var m=ctx.client();var w=m.level;var connection=ctx.player().connection;m.execute(()->{if(m.level==w&&m.getConnection()==connection)receive(f,w);});
   });
   ClientPlayConnectionEvents.DISCONNECT.register((c,m)->m.execute(()->{if(m.getConnection()==null||m.getConnection()==c)clear();}));
   ClientTickEvents.END_CLIENT_TICK.register(m->{if(m.level!=world)clear();});
   LevelRenderEvents.COLLECT_SUBMITS.register(this::collect);
 }
 void receive(SealTentacleStrikeFrame f,ClientLevel w){if(w==null||!f.dimension().equals(w.dimension().identifier().toString()))return;if(w!=world){clear();world=w;}lease.accept(f,w.getGameTime());}
 private void clear(){world=null;lease.reset();}
 static ArtistTentacleRig.Rig rig(SealTentacleStrikeFrame f,double age){
   Vec3[] pts=GiantTentacleMotion.sample(f,age);double old=age<GiantTentacleMotion.RELEASE?Math.clamp(age/GiantTentacleMotion.RELEASE*28,0,28):age<GiantTentacleMotion.RETRACT?28+Math.clamp((age-GiantTentacleMotion.RELEASE)/(GiantTentacleMotion.RETRACT-GiantTentacleMotion.RELEASE),0,1)*8:36+Math.clamp((age-GiantTentacleMotion.RETRACT)/30.,0,1)*18;
   var dummy=new SealTentacleStrikeFrame(1,1,1,1,(byte)0,"minecraft:overworld",0,0,0,0,17);
   var art=ArtistTentacleRig.giant(dummy,old);var bones=new ArrayList<ArtistTentacleRig.Bone>();Vec3 normal=new Vec3(-Math.sin(f.yaw()),0,Math.cos(f.yaw()));
   for(int j=0;j<pts.length;j++){
    Vec3 fw=pts[Math.min(j+1,pts.length-1)].subtract(pts[Math.max(0,j-1)]).normalize();
    normal=normal.subtract(fw.scale(normal.dot(fw))).normalize();if(normal.lengthSqr()<.5)normal=fw.cross(new Vec3(0,1,0)).normalize();
    double a=(double)j/(pts.length-1)*(art.bones().size()-1);int b=Math.min(art.bones().size()-2,(int)a);double d=a-b;
    double twist=art.bones().get(b).twist()*(1-d)+art.bones().get(b+1).twist()*d;
    bones.add(new ArtistTentacleRig.Bone(pts[j],normal,normal.cross(fw).normalize(),GiantTentacleMotion.radius(j),twist));
   }return new ArtistTentacleRig.Rig(List.copyOf(bones),pts[pts.length-1],art.width()*3.05,f.y(),Double.POSITIVE_INFINITY,true);
 }
 private void collect(LevelSubmitContext ctx){
   if(world==null||Minecraft.getInstance().level!=world)return;var state=ctx.levelState();var camera=state.cameraRenderState;if(camera==null||camera.pos==null)return;
   double t=SealVictoryRenderer.localClock(state.gameTime,state.worldPartialTicks);var f=lease.current(t);if(f==null||t<f.startTick())return;
   Vec3 root=new Vec3(f.x(),f.y(),f.z());if(camera.pos.distanceToSqr(root)>16900)return;var pos=BlockPos.containing(root);if(!world.hasChunkAt(pos))return;
   double age=t-f.startTick();PoseStack ps=new PoseStack();int light=Math.max(world.getBrightness(LightLayer.BLOCK,pos),8)<<4|world.getBrightness(LightLayer.SKY,pos)<<20;
   drawRig(ctx.submitNodeCollector(),ps,rig(f,age),camera.pos,light,f.y());
   int color=strikeTint(age);if(color!=0){Vec3[] footprint=GiantTentacleMotion.footprint(f);
    ctx.submitNodeCollector().submitCustomGeometry(ps,RenderTypes.entityTranslucent(MARK),(pose,out)->shadow(pose,out,footprint,f.y()+.019,camera.pos,color));
   }
   if(age>=15&&age<49)debris(ctx,ps,root,age,camera.pos,light,f);
 }
 static int strikeTint(double age){
    if(!Double.isFinite(age)||age<GiantTentacleMotion.WARNING||age>=GiantTentacleMotion.RELEASE+15)return 0;
    double opacity=.37*GiantTentacleMotion.smooth((age-GiantTentacleMotion.WARNING+1)/4.)*(1-GiantTentacleMotion.smooth((age-GiantTentacleMotion.RELEASE)/15.));
    return (int)(opacity*255)<<24|0x160f20;
 }
 static void drawRig(SubmitNodeCollector out,PoseStack ps,ArtistTentacleRig.Rig rig,Vec3 eye,int light,double floor){
   out.submitCustomGeometry(ps,RenderTypes.entityCutout(ATLAS),(pose,consumer)->ArtistTentacleRig.emit(rig,true,(a,b,c,d)->{
     // Clip subterranean faces, rather than clamping them into a visible sheet.
     Vec3 norm=b.p().subtract(a.p()).cross(c.p().subtract(a.p())).normalize();if(norm.lengthSqr()<.4)norm=b.p().subtract(a.p()).cross(d.p().subtract(a.p())).normalize();if(norm.lengthSqr()<.4)return;
     var poly=new ArrayList<ArtistTentacleRig.Corner>();ArtistTentacleRig.Corner last=d;
     for(var cur:List.of(a,b,c,d)){boolean above=cur.p().y>=floor+.015,prior=last.p().y>=floor+.015;if(above!=prior){double k=(floor+.015-last.p().y)/(cur.p().y-last.p().y);poly.add(new ArtistTentacleRig.Corner(last.p().lerp(cur.p(),k),(float)(last.u()+(cur.u()-last.u())*k),(float)(last.v()+(cur.v()-last.v())*k)));}if(above)poly.add(cur);last=cur;}
     if(poly.size()==4){for(var q:poly)vertex(pose,consumer,q.p().subtract(eye),q.u(),q.v(),-1,norm,light);}
     else for(int i=1;i+1<poly.size();i++){for(var q:List.of(poly.getFirst(),poly.get(i),poly.get(i+1),poly.get(i+1)))vertex(pose,consumer,q.p().subtract(eye),q.u(),q.v(),-1,norm,light);}
   }));
 }
 static void shadow(PoseStack.Pose pose,VertexConsumer out,Vec3[] pts,double y,Vec3 eye,int color){
   for(int j=0;j+1<pts.length;j++){
    Vec3 a=new Vec3(pts[j].x,y,pts[j].z),b=new Vec3(pts[j+1].x,y,pts[j+1].z);
    Vec3 n=b.subtract(a).normalize().cross(new Vec3(0,1,0));if(n.lengthSqr()<.5)continue;
    double wa=GiantTentacleMotion.width(j),wb=GiantTentacleMotion.width(j+1);
    plate(pose,out,a.add(n.scale(wa)),b.add(n.scale(wb)),b.add(n.scale(-wb)),a.add(n.scale(-wa)),eye,color,0xF000F0);
   }
   for(int j:new int[]{0,pts.length-1}){Vec3 c=new Vec3(pts[j].x,y+.001,pts[j].z);double radius=GiantTentacleMotion.width(j);for(int k=0;k<20;k++){double a=k*Math.PI/10,b=(k+1)*Math.PI/10;Vec3 q=c.add(radius*Math.cos(a),0,radius*Math.sin(a)),r=c.add(radius*Math.cos(b),0,radius*Math.sin(b));plate(pose,out,c,q,r,r,eye,color,0xF000F0);}}
 }
 private void debris(LevelSubmitContext ctx,PoseStack ps,Vec3 root,double age,Vec3 eye,int light,SealTentacleStrikeFrame f){
    double t0=age*.05-.73;if(t0<0)return;int ix=(int)Math.floor(root.x),iz=(int)Math.floor(root.z);
    // Client-only original block textures. No block writes, item drops, entity or saved-world changes.
    for(int x=ix-3;x<=ix+3;x++)for(int z=iz-3;z<=iz+3;z++){
     double dx=x+.5-root.x,dz=z+.5-root.z,d=Math.hypot(dx,dz),a=Math.atan2(dz,dx),limit=2.8+.38*Math.sin(4*a);if(d>limit)continue;
     var p=BlockPos.containing(x+.5,root.y-.05,z+.5);var bs=world.getBlockState(p);if(bs.isAir())continue;var id=BuiltInRegistries.BLOCK.getKey(bs.getBlock());var texture=Identifier.fromNamespaceAndPath(id.getNamespace(),"textures/block/"+id.getPath()+".png");
     if(Minecraft.getInstance().getResourceManager().getResource(texture).isEmpty())texture=Identifier.fromNamespaceAndPath("minecraft","textures/block/deepslate_tiles.png");
     var rng=new Random((x-ix)*17373811L+(z-iz)*83492791L);double v=2.8+rng.nextDouble()*2.9,vy=5+4.5*rng.nextDouble()+2.1*(1-d/limit),flight=2*vy/24,t=Math.min(t0,flight),h=Math.max(0,vy*t-12*t*t);
     Vec3 center=new Vec3(x+.5+Math.cos(a)*v*t,root.y-.5+h,z+.5+Math.sin(a)*v*t);double roll=t*rng.nextDouble()*3,pitch=t*rng.nextDouble()*2.7;
     if(t0>flight+.5)continue;int alpha=(int)(255*(1-GiantTentacleMotion.smooth((t0-flight)/.5)));
     ctx.submitNodeCollector().submitCustomGeometry(ps,RenderTypes.entityTranslucent(texture),(pose,out)->cube(pose,out,center,roll,pitch,eye,(alpha<<24)|0xffffff,light));
    }
 }
 static void cube(PoseStack.Pose pose,VertexConsumer out,Vec3 center,double roll,double pitch,Vec3 eye,int color,int light){
   Vec3[] q=new Vec3[8];for(int i=0;i<8;i++){double x=((i&1)!=0?1:-1)*.49,y=((i&2)!=0?1:-1)*.49,z=((i&4)!=0?1:-1)*.49;double xx=x*Math.cos(roll)-y*Math.sin(roll),yy=x*Math.sin(roll)+y*Math.cos(roll);q[i]=center.add(xx,yy*Math.cos(pitch)-z*Math.sin(pitch),yy*Math.sin(pitch)+z*Math.cos(pitch));}
   for(int[] f:new int[][]{{0,1,3,2},{4,6,7,5},{0,4,5,1},{2,3,7,6},{0,2,6,4},{1,5,7,3}}){Vec3 a=q[f[0]],b=q[f[1]],c=q[f[2]],d=q[f[3]],n=b.subtract(a).cross(c.subtract(a)).normalize();vertex(pose,out,a.subtract(eye),0,0,color,n,light);vertex(pose,out,b.subtract(eye),1,0,color,n,light);vertex(pose,out,c.subtract(eye),1,1,color,n,light);vertex(pose,out,d.subtract(eye),0,1,color,n,light);}
 }
 static void plate(PoseStack.Pose pose,VertexConsumer out,Vec3 a,Vec3 b,Vec3 c,Vec3 d,Vec3 eye,int color,int light){
   if(b.subtract(a).cross(c.subtract(a)).y<0){Vec3 t=b;b=d;d=t;}Vec3 n=new Vec3(0,1,0);
   vertex(pose,out,a.subtract(eye),0,0,color,n,light);vertex(pose,out,b.subtract(eye),1,0,color,n,light);vertex(pose,out,c.subtract(eye),1,1,color,n,light);vertex(pose,out,d.subtract(eye),0,1,color,n,light);
 }
 static void vertex(PoseStack.Pose pose,VertexConsumer out,Vec3 q,float u,float v,int color,Vec3 n,int light){out.addVertex(pose,(float)q.x,(float)q.y,(float)q.z).setColor(color).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,(float)n.x,(float)n.y,(float)n.z);}
 static final class Lease{
  long generation,castId;SealTentacleStrikeFrame active;boolean stopped;
  void accept(SealTentacleStrikeFrame f,long now){
   if(f.generation()<generation||f.generation()==generation&&f.castId()<castId)return;
   if(f.mode()==SealTentacleStrikeFrame.CLEAR){generation=f.generation();castId=f.castId();active=null;stopped=true;return;}
   if(f.startTick()>now+20||now-f.startTick()>=GiantTentacleMotion.END)return;
   if(f.generation()==generation&&f.castId()==castId&&(active!=null||stopped))return;
   if(Math.abs(f.length()-GiantTentacleMotion.LENGTH)>1e-6)return;
   generation=f.generation();castId=f.castId();active=f;stopped=false;
  }
  SealTentacleStrikeFrame current(double age){if(active!=null&&age-active.startTick()>=GiantTentacleMotion.END){active=null;stopped=true;}return active;}
  void reset(){generation=castId=0;active=null;stopped=false;}
 }
}
