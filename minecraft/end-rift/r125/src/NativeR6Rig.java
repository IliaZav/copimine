package me.copimine.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.copimine.cinematic.r6.R6PoseRig;
import me.copimine.cinematic.r6.R6PoseRig.*;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import net.minecraft.world.phys.Vec3;
import static me.copimine.cinematic.r6.R6PoseRig.*;

/** R1 bridge. All body/back contacts are transformed by the artist's original Bedrock hierarchy. */
public final class NativeR6Rig {
 private NativeR6Rig(){}
 static final String[] BONES={"body","head","right_hand","right_hand_low","left_hand","left_hand_low","right_leg","right_leg_low","left_leg","left_leg_low"};
 static final String[] FREE={"head","right_hand","left_hand","right_leg","left_leg"};
 // These five artist roots have NO parent. Preserve their original bind offsets by
 // making the articulated thorax their virtual translation parent (not an extra animation rotation).
 static final float[][] LINK={{0,-61,.75f},{-7.5f,-62.5f,.75f},{7.5f,-62.5f,.75f},{-3,-23,.75f},{3,-23,.75f}};
 static final Vec O=new Vec(0,0,0);
 static final ChameleonGuardianGeometry.Point ZERO=new ChameleonGuardianGeometry.Point(0,0,0),ONE=new ChameleonGuardianGeometry.Point(1,1,1);
 static Vec v(Vec3 p){return new Vec(p.x,p.y,p.z);} static Vec3 mc(Vec p){return new Vec3(p.x(),p.y(),p.z());}
 public static Stage stage(SealSceneFrame f,int innerRoofY){return new Stage(new Vec(f.startX(),f.startY(),f.startZ()),new Vec(f.landX(),f.landY(),f.landZ()), new Vec(f.arenaX(),f.arenaY(),f.arenaZ()),f.liftY(),f.ceilingY(),f.radius(),innerRoofY);}
 static ChameleonGuardianGeometry.GuardianPose pose(double t){
  Map<String,ChameleonGuardianGeometry.BoneDelta> map=new HashMap<>();
  for(String bone:BONES){Vec r=localRotation(bone,t);
   map.put(bone,new ChameleonGuardianGeometry.BoneDelta(ZERO,new ChameleonGuardianGeometry.Point((float)r.x(),(float)r.y(),(float)r.z()),ONE));}
  var geo=ChameleonGuardianGeometry.load();var neutral=ChameleonGuardianGeometry.GuardianPose.identity();
  var provisional=ChameleonGuardianGeometry.GuardianPose.of(map);
  double planted=1-ease(154,203,t)*(1-ease(747,788,t));
  var d=jointDelta(geo,neutral,provisional,0,-23,.75f);
  putTrans(map,"body",d.scale(-planted));var carried=ChameleonGuardianGeometry.GuardianPose.of(map);
  for(int n=0;n<FREE.length;n++){float[] r=LINK[n];putTrans(map,FREE[n],jointDelta(geo,neutral,carried,r[0],r[1],r[2]));}
  return ChameleonGuardianGeometry.GuardianPose.of(map);
 }
 static Vec3 jointDelta(ChameleonGuardianGeometry g,ChameleonGuardianGeometry.GuardianPose a,ChameleonGuardianGeometry.GuardianPose b,float x,float y,float z){
  var p=g.sealAttachment(a,"body",x,y,z);var q=g.sealAttachment(b,"body",x,y,z);return new Vec3(q.x()-p.x(),q.y()-p.y(),q.z()-p.z());
 }
 static void putTrans(Map<String,ChameleonGuardianGeometry.BoneDelta> map,String key,Vec3 target){
  var prev=map.get(key);var p=new ChameleonGuardianGeometry.Point((float)-target.x,(float)-target.y,(float)target.z);
  map.put(key,new ChameleonGuardianGeometry.BoneDelta(p,prev.rotation(),prev.scale()));
 }
 // Author-frame world basis. A yaw alone does not carry the lifted/recoiling torso!
 record Basis(Vec3 across,Vec3 up,Vec3 back){
  Vec3 apply(Vec3 o,Vec p){return o.add(across.scale(p.x())).add(up.scale(p.y())).add(back.scale(p.z()));}
 }
 static Basis basis(Vec3 f,float y,ChameleonGuardianGeometry.GuardianPose p){
  Vec3 o=asset(f,y,p,0,-49,0);
  return new Basis(asset(f,y,p,-1,-49,0).subtract(o).normalize(),asset(f,y,p,0,-50,0).subtract(o).normalize(),asset(f,y,p,0,-49,1).subtract(o).normalize());
 }
 static Vec3 asset(Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p,float x,float y,float z){
  return SealSceneGripRenderer.toWorld(feet,yaw,ChameleonGuardianGeometry.load().sealAttachment(p,"body",x,y,z));
 }
 static Vec3 root(int slot,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p){
  // Embed less than one artist pixel into the existing socket to avoid a lit, floating seam.
  return SealAscensionLimbs.root(slot,feet,yaw,p).subtract(basis(feet,yaw,p).back().scale(.055));
 }
 static List<Joint> kagune(int slot,double t,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p,int n,int innerRoofY){
  Vec3 a=root(slot,feet,yaw,p);Basis b=basis(feet,yaw,p);
  ArrayList<Joint> out=new ArrayList<>(n+1);
  for(int j=0;j<=n;j++){double u=j/(double)n;Vec3 q=b.apply(a,kagunePoint(slot,u,t,O,0));
   q=underVault(q,a,innerRoofY,.58);out.add(joint(q,width(slot,u,t)));}return List.copyOf(out);
 }
 static Vec3 underVault(Vec3 p,Vec3 base,int roof,double skin){
  double cap=roof-skin,k=.52,start=cap-k;if(p.y<=start||p.distanceToSqr(base)<1e-14)return p;
  double y=start+k*(1-Math.exp(-(p.y-start)/k)),overflow=p.y-y;
  Vec3 v=new Vec3(p.x-base.x,0,p.z-base.z).normalize();
  return new Vec3(p.x+v.x*overflow,y,p.z+v.z*overflow);
 }
 static Joint joint(Vec3 v,double r){return new Joint(v.x,v.y,v.z,r);}
 static Vec3 roof(SealSceneFrame f,int slot,int innerRoofY){
  double ap=SealCeilingRift.availableRadius(f.radius(),f.startX(),f.startZ(),f.arenaX(),f.arenaZ());
  Vec3 m=new Vec3(f.startX(),innerRoofY-.105,f.startZ());
  double a=SealSceneMesh.apertureAngle(f.seed()),s=slot%2==0?-1:1;
  double along=(slot<2?.36:slot<4?.70:slot==4?.14:.86)*s*Math.min(9,ap);
  Vec3 near=m.add(Math.cos(a)*along-Math.sin(a)*s*.53,0,Math.sin(a)*along+Math.cos(a)*s*.53);
  Vec3 tip=SealCeilingRift.fractureAnchor(m,f.seed(),ap,near);return new Vec3(tip.x,innerRoofY-.11,tip.z);
 }
 static Vec3 bezier(Vec3 a,Vec3 b,Vec3 c,Vec3 d,double u){return mc(bez(v(a),v(b),v(c),v(d),u));}
 static Vec3 contact(int slot,Vec3 f,float y,ChameleonGuardianGeometry.GuardianPose p){
  return slot<2?SealLiftGrip.contact(slot,f,y,p):SealLiftGrip.bodyPoint(slot%2,f,y,p,5.35f,-54.5f,3.45f);
 }
 static List<Joint> support(int slot,SealSceneFrame f,double t,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose pose,int n,int innerRoofY){
  double reach=ease(83+slot*7,136+slot*6,t)*(1-ease(795+slot*2,831+slot*2,t)),s=slot%2==0?-1:1;
  if(reach<.001)return List.of();
  Vec3 r=roof(f,slot,innerRoofY), g=contact(slot,feet,yaw,pose), hook=SealLiftGrip.bodyPoint(slot%2,feet,yaw,pose,slot<2?6.7f:6.25f,slot<2?-48.9f:-55.1f,slot<2?2.45f:4.15f);
  Basis axes=basis(feet,yaw,pose);double len=Math.max(1,g.subtract(r).length());
  double taut=ease(142,203,t)*(1-ease(774,808,t)),bow=Math.min(3.4,len*.28)*(1-.47*taut);
  Vec3 a=r.add(axes.across.scale(-s*bow)).add(axes.back.scale((slot<2?1:-1)*.52)).add(0,-len*.24,0);
  Vec3 b=hook.add(axes.across.scale(-s*bow*.54)).add(0,len*.16,0);
  Vec3 wrap=hook.add(axes.back.scale((slot<2?-1:1)*.42)).add(0,-.17,0);
  ArrayList<Joint> out=new ArrayList<>(n+1);
  for(int j=0;j<=n;j++){double u=j/(double)n*reach;Vec3 q=u<.85?bezier(r,a,b,hook,u/.85):bezier(hook,hook.lerp(wrap,.59),wrap,g,(u-.85)/.15);
   out.add(joint(q,(slot<2?.37:.27)*(1-.80*u)));}return List.copyOf(out);
 }
 static List<Joint> impaler(SealSceneFrame f,double t,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p,int n,int innerRoofY){
  if(t<=251||t>=380)return List.of();
  Vec3 r=roof(f,4,innerRoofY),skin=asset(feet,yaw,p,1,-51.8f,3.4f);Basis ax=basis(feet,yaw,p);
  double depth=3.0*(1-ease(269,293,t))-.7*ease(291,295,t);
  Vec3 tip=skin.add(ax.back.scale(depth)).add(ax.up.scale(.24*depth));
  Vec3 a=r.add(ax.across.scale(-1.6)).add(0,-1.2,0),b=tip.add(ax.back.scale(2.9)).add(0,.82,0);
  double grow=ease(251,276,t)*(1-ease(318,380,t));
  ArrayList<Joint> out=new ArrayList<>();
  for(int j=0;j<=n;j++){double u=grow*j/(double)n;out.add(joint(bezier(r,a,b,tip,u),.30*(1-.955*u)));}return List.copyOf(out);
 }
 static List<Joint> strike(Strike s,SealSceneFrame f,double t,Vec c,int n,int innerRoofY){
  double d=t-s.impact,g=ease(-63,-29,d)*(1-ease(13,44,d));if(g<=.001)return List.of();
  Vec r=v(roof(f,5,innerRoofY));ArrayList<Joint> out=new ArrayList<>();
  for(int j=0;j<=n;j++){double u=g*j/(double)n;out.add(joint(mc(strikeRail(s,t,u,r,c)),(.88+.043*s.ordinal())*(1-.974*Math.pow(u,1.42))));}return List.copyOf(out);
 }
}
