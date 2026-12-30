package me.copimine.client;
import java.util.*;import me.copimine.fabric.*;import me.copimine.cinematic.r9.R9PoseRig;import me.copimine.cinematic.r10.R10PoseRig;import me.copimine.cinematic.r6.R6PoseRig.*;import net.minecraft.world.phys.Vec3;import net.minecraft.client.Minecraft;import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;import net.minecraft.world.level.LightLayer;import net.minecraft.core.BlockPos;import com.mojang.blaze3d.vertex.PoseStack;import me.copimine.fabric.SealTentacleStrikePose.Joint;import net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer;
public final class ExactR10 {
 static double ref(double t){return R10PoseRig.sourceTime(R10PoseRig.DIRECTED,t);} static double art(double t){return R9PoseRig.artAge(ref(t));}
 static Vec3 mc(Vec q){return new Vec3(q.x(),q.y(),q.z());}
 static SealSceneFrame frame;static net.minecraft.client.multiplayer.ClientLevel world;
 static long startTick;
 static void received(SealSceneFrame f){var c=Minecraft.getInstance();if(c==null||c.level==null){frame=null;world=null;return;}if(f==null||f.mode()!=0){frame=null;world=null;return;}long estimate=f.tick()-(long)Math.ceil(ScenePace.elapsed(f.age()));
 if(frame==null||world!=c.level||frame.generation()!=f.generation()||frame.sceneId()!=f.sceneId())startTick=estimate;
 else startTick=Math.min(startTick,estimate);
 frame=f;world=c.level;}
 static void clear(){frame=null;world=null;}
 static boolean live(){return frame!=null&&Minecraft.getInstance()!=null&&Minecraft.getInstance().level==world&&world!=null&&world.getGameTime()-frame.tick()<50&&world.getEntity(frame.bossId()) instanceof RiftMobs.Guardian;}
 static SealSceneGripRenderer.Presentation sample(SealSceneFrame f,double age){if(frame==f&&world!=null)age=ScenePace.key(ScenePace.elapsed(age)+f.tick()-startTick-ScenePace.elapsed(f.age()));double t=ScenePace.elapsed(age);return new SealSceneGripRenderer.Presentation(age,ExactStage.body(f,age),mc(R10PoseRig.body(ExactStage.stage(f),532)),NativeR7Rig.directedPose(t),f.integrity());}
 static SealSceneGripRenderer.Presentation capture(RiftMobs.Guardian g,float partial){if(!live()||g.getId()!=frame.bossId()||g.level()!=world)return null;return sample(frame,clockAge(frame,partial));}
 static double clockAge(SealSceneFrame f,float partial){return ScenePace.key(SealVictoryRenderer.localClock(world.getGameTime(),partial)-startTick);}
 static int atlas(SealSceneGripRenderer.Presentation p){return ScenePace.elapsed(p.age())<725?2:Math.clamp(3+p.integrity(),3,5);}
 static SealSceneCameraPath.Shot sampleShot(SealSceneFrame f,double age,double sector,float yaw){double t=ScenePace.elapsed(age);if(live()&&frame.sceneId()==f.sceneId())t+=f.tick()-startTick-ScenePace.elapsed(f.age());var v=R10PoseRig.camera(ExactStage.stage(f),R10PoseRig.DIRECTED,t,sector,null,yaw);return new SealSceneCameraPath.Shot(mc(v.eye()),mc(v.look()));}
 static SealSceneCameraPath.Shot camera(SealSceneFrame f,double age,double sector){var m=Minecraft.getInstance();var e=m==null||m.level==null?null:m.level.getEntity(f.bossId());return sampleShot(f,age,sector,e==null?0:e.getYRot());}
 record Limb(ArtistTentacleRig.Rig rig,int slot){}
 static List<Limb> limbs(SealSceneFrame f,double time,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose pose){var res=new ArrayList<Limb>();int roof=(int)Math.round(f.ceilingY());for(int i=0;i<11;i++){List<Joint> r;if(i<6)r=NativeR7Rig.support(i,f,time,feet,yaw,pose,36,roof);else if(i==6)r=NativeR7Rig.needle(f,time,feet,yaw,pose,30,roof);else {int slot=i-7;if(R9PoseRig.growth(slot,ref(time))<.001)continue;r=NativeR7Rig.kagune(slot,time,feet,yaw,pose,30,roof);}
 if(r.size()<2)continue;var a=r.getFirst();var z=r.getLast();if(Math.abs(a.x()-z.x())+Math.abs(a.y()-z.y())+Math.abs(a.z()-z.z())<.015)continue;if(i>6){res.add(new Limb(SealAscensionLimbs.artist(i-7,r,Math.toRadians(90-yaw),time,Double.NaN,1,R9PoseRig.growth(i-7,ref(time))),i));}else{var m=ArtistTentacleRig.bodySweep(r,Math.atan2(z.z()-a.z(),z.x()-a.x()),i%2==0?1:-1,-1-art(time));res.add(new Limb(new ArtistTentacleRig.Rig(m.bones(),m.socket(),i<2?.50:i<6?.34:.53,Double.NEGATIVE_INFINITY,Double.POSITIVE_INFINITY,false),i));}}
 return res;}
 static void draw(LevelSubmitContext ctx){if(!live())return;var f=frame;var state=ctx.levelState();var cam=state.cameraRenderState;if(cam==null||cam.pos==null)return;var boss=(RiftMobs.Guardian)world.getEntity(f.bossId());double partial=state.worldPartialTicks;double age=clockAge(f,(float)partial);double time=ScenePace.elapsed(age);float yaw=GuardianVisualBinding.yaw(boss,(float)partial);var p=new SealSceneGripRenderer.Presentation(age,ExactStage.body(f,age),mc(R10PoseRig.body(ExactStage.stage(f),532)),NativeR7Rig.directedPose(time),f.integrity());int ry=(int)Math.round(f.ceilingY());var ps=new PoseStack();var out=ctx.submitNodeCollector();var light=0xe000e0;
 for(var arm:limbs(f,time,p.feet(),yaw,p.pose()))LastSealLimbRender.draw(arm.rig(),true,cam.pos,light,ps,out);
 R6SceneFx.draw(out,cam.pos,f,ry,art(time),p.feet(),p.pose(),yaw);}
 static CustomGeometryRenderer skin(CustomGeometryRenderer original,ChameleonGuardianGeometry.GuardianPose p,int tier,int overlay,int light,SealSceneGripRenderer.Presentation prs){if(prs==null||!live())return original;double t=ScenePace.elapsed(prs.age());var geo=ChameleonGuardianGeometry.load();return (mat,vc)->R7Performance.emit(geo,p,tier,t,(x,y,z,u,v,nx,ny,nz)->vc.addVertex(mat,x/16,y/16+EndRiftBossWorldScalePolicy.modelOriginCorrectionY(),z/16).setColor((int)(255*ArchivalMaterial.weight(t,ny,nx,nz,y))<<24|0xffffff).setUv(u/128,v/128).setOverlay(overlay).setLight(light).setNormal(mat,nx,ny,nz));}
}

