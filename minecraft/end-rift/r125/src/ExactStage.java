package me.copimine.fabric;
import me.copimine.cinematic.r6.R6PoseRig.*;import me.copimine.cinematic.r10.R10PoseRig;import net.minecraft.world.phys.Vec3;
public final class ExactStage {
 public static Stage stage(SealSceneFrame f){return new Stage(new Vec(f.startX(),f.startY(),f.startZ()),new Vec(f.landX(),f.landY(),f.landZ()),new Vec(f.arenaX(),f.arenaY(),f.arenaZ()),f.liftY(),f.ceilingY(),f.radius(),Math.round(f.ceilingY()));}
 public static Vec3 body(SealSceneFrame f,double age){Vec q=R10PoseRig.body(stage(f),ScenePace.elapsed(age));return new Vec3(q.x(),q.y(),q.z());}
 public static Vec3 atTick(SealSceneFrame f,double tick){
  Vec q=R10PoseRig.body(stage(f),tick);
  return new Vec3(q.x(),q.y(),q.z());
 }
}
