package me.copimine.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.copimine.cinematic.r6.R6PoseRig.*;
import me.copimine.cinematic.r7.R7PoseRig;
import me.copimine.fabric.SealSceneFrame;
import me.copimine.fabric.SealTentacleStrikePose.Joint;
import net.minecraft.world.phys.Vec3;
import static me.copimine.cinematic.r6.R6PoseRig.ease;
import static me.copimine.client.NativeR6Rig.*;

/** Native art adapter: shoulder anchors are in each arm bone, not offsets in world space. */
public final class NativeR7Rig {
 private NativeR7Rig(){}
 public static final int GRIPS=6;
 private static final double[] LIP={-.37,.32,-.64,.58,-.88,.84,.12,.92};
 static ChameleonGuardianGeometry.GuardianPose pose(double t){
  Map<String,ChameleonGuardianGeometry.BoneDelta> map=new HashMap<>();
  for(String bone:BONES){Vec r=R7PoseRig.localRotation(bone,t);
   map.put(bone,new ChameleonGuardianGeometry.BoneDelta(ZERO,new ChameleonGuardianGeometry.Point((float)r.x(),(float)r.y(),(float)r.z()),ONE));}
  var geo=ChameleonGuardianGeometry.load();var neutral=ChameleonGuardianGeometry.GuardianPose.identity();
  var provisional=ChameleonGuardianGeometry.GuardianPose.of(map);
  double planted=1-ease(145,201,t)*(1-ease(755,790,t));
  putTrans(map,"body",jointDelta(geo,neutral,provisional,0,-23,.75f).scale(-planted));
  var carried=ChameleonGuardianGeometry.GuardianPose.of(map);
  for(int n=0;n<FREE.length;n++){float[] r=LINK[n];putTrans(map,FREE[n],jointDelta(geo,neutral,carried,r[0],r[1],r[2]));}
  return ChameleonGuardianGeometry.GuardianPose.of(map);
 }
 static ChameleonGuardianGeometry.GuardianPose directedPose(double age){
  var k=me.copimine.cinematic.r10.R10PoseRig.pose(me.copimine.cinematic.r10.R10PoseRig.DIRECTED,age);
  double r9=ExactR10.ref(age);Map<String,ChameleonGuardianGeometry.BoneDelta> map=new HashMap<>();
  for(String bone:BONES){Vec r=me.copimine.cinematic.r9.R9PoseRig.localRotation(bone,r9);
    double x=r.x(),y=r.y(),z=r.z(),dy=0,dz=0;
    switch(bone){case "body"->{x+=k.bodyPitch();y+=k.bodyYaw();z+=k.bodyRoll();dy=k.bodyDrop();dz=k.bodyFront();}
    case "head"->{x+=k.headPitch();y+=k.headYaw();z+=k.headRoll();}
    case "right_leg","left_leg"->{boolean right=bone.equals("right_leg");double bend=right?k.rightHipBlend():k.leftHipBlend();x-=56*bend;dy=right?k.rightFootY():k.leftFootY();dz=right?k.rightZ():k.leftZ();}
    case "right_leg_low","left_leg_low"->x+=72*(bone.startsWith("right")?k.rightHipBlend():k.leftHipBlend());}
    map.put(bone,new ChameleonGuardianGeometry.BoneDelta(new ChameleonGuardianGeometry.Point(0,(float)dy,(float)dz),new ChameleonGuardianGeometry.Point((float)x,(float)y,(float)z),ONE));}
  var geo=ChameleonGuardianGeometry.load();var neutral=ChameleonGuardianGeometry.GuardianPose.identity();
  var provisional=ChameleonGuardianGeometry.GuardianPose.of(map);double planted=1-ease(175,256,r9)*(1-ease(1076,1174,r9)); Vec3 delta=jointDelta(geo,neutral,provisional,0,-23,.75f);
  var now=map.get("body");Vec3 preserved=new Vec3(0,-k.bodyDrop(),k.bodyFront());putTrans(map,"body",delta.scale(-planted).add(preserved));
  var carried=ChameleonGuardianGeometry.GuardianPose.of(map);
  for(int n=0;n<FREE.length;n++){float[] r=LINK[n];var trans=jointDelta(geo,neutral,carried,r[0],r[1],r[2]);putTrans(map,FREE[n],trans);}
  return ChameleonGuardianGeometry.GuardianPose.of(map);
 }
 static Vec3 artist(Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p,String bone,float x,float y,float z){
  return SealSceneGripRenderer.toWorld(feet,yaw,ChameleonGuardianGeometry.load().sealAttachment(p,bone,x,y,z));
 }
 static String shoulderBone(int side){return side==0?"right_hand":"left_hand";}
 static Vec3 shoulder(int side,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p){
  float sign=side==0?-1:1;
  return artist(feet,yaw,p,shoulderBone(side),sign*7.82f,-61.34f,2.38f);
 }
 static Vec3 fingertip(int side,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p){
  float sign=side==0?-1:1;
  return artist(feet,yaw,p,shoulderBone(side)+"_low",sign*8.15f,-21.5f,.5f);
 }
 static Vec3 look(Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p){
  return artist(feet,yaw,p,"head",0,-68,-5).subtract(artist(feet,yaw,p,"head",0,-68,0)).normalize();
 }
 static Vec3 roof(SealSceneFrame f,int slot,int y){
  double ap=Math.min(9,SealCeilingRift.availableRadius(f.radius(),f.startX(),f.startZ(),f.arenaX(),f.arenaZ()));
  double a=SealSceneMesh.apertureAngle(f.seed()),r=LIP[slot]*ap,s=slot%2==0?1:-1;
  if(slot==6)s=.7;
  return new Vec3(f.startX()+Math.cos(a)*r-Math.sin(a)*s*.47,y-.114,f.startZ()+Math.sin(a)*r+Math.cos(a)*s*.47);
 }
 static Vec3 contact(int slot,Vec3 fn,float yaw,ChameleonGuardianGeometry.GuardianPose p){
  if(slot<2)return shoulder(slot,fn,yaw,p);
  return switch(slot){
   case 2,3->SealLiftGrip.bodyPoint(slot%2,fn,yaw,p,5.25f,-53.65f,3.28f);
   case 4,5->SealLiftGrip.bodyPoint(slot%2,fn,yaw,p,5.0f,-40.2f,1.3f);
   default->throw new IllegalArgumentException("grip");};
 }
 private static final double[] ELBOW={1.48,1.10,2.65,1.91,2.21,1.62}, SWING={.21,.34,.49,.61,.41,.69};
 private static final double[] SWELL={.54,.73,1.26,.94,1.11,1.42}, CATCH={139,146,153,159,165,175};
 private static final double[] WIND={.17,1.62,2.49,4.13,5.21,6.11}, FACE={.30,-.26,.61,-.37,.79,-.67};
 private static double window(double a,double b,double c,double d,double t){return ease(a,b,t)*(1-ease(c,d,t));}
 static List<Joint> support(int slot,SealSceneFrame f,double real,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p,int n,int y){
  double ref=ExactR10.ref(real),t=me.copimine.cinematic.r9.R9PoseRig.artAge(ref);double reach=me.copimine.cinematic.r9.R9PoseRig.gripProgress(slot,ref),s=slot%2==0?-1:1;if(reach<.001)return List.of();
  Vec3 lip=roof(f,slot,y),end=contact(slot,feet,yaw,p),hook;
  if(slot<2)hook=artist(feet,yaw,p,shoulderBone(slot),(float)s*9.38f,-60.5f,3.52f);
  else hook=SealLiftGrip.bodyPoint(slot%2,feet,yaw,p,slot<4?6.28f:5.97f,slot<4?-53.40f:-41.0f,slot<4?4.05f:2.55f);
  Basis b=basis(feet,yaw,p);Vec3 up=b.up(),dorsal=b.back();
  Vec3 sternum=asset(feet,yaw,p,0,-54,0);
  // Side is measured from the actual posed shoulder, not mirrored sign in the wrong convention.
  Vec3 across=b.across().scale(Math.copySign(1,end.subtract(sternum).dot(b.across())));
  double len=Math.max(1,lip.distanceTo(end)),cut=R7PoseRig.CONTACT+(slot<2?0:3+slot-2);
  double taut=window(CATCH[slot],CATCH[slot]+22,772+slot*.6,811+slot,t);
  double snap=window(cut-1.1,cut+1.6,cut+5.4,cut+16+slot*2,t),pull=window(338+slot,348+slot,357+slot,372+slot*2,t);
  double sway=Math.sin(t*(.029+.0041*slot)+WIND[slot]),tail=Math.sin(t*(.047+.0071*slot)+2*WIND[slot]-1.2);
  double bow=ELBOW[slot]+Math.min(3.28,len*.143)*(1-(slot<2?.60:.41)*taut)+SWING[slot]*sway- .57*(slot<2?1:.4)*snap;
  Vec3 a=lip.add(across.scale(bow)).add(dorsal.scale((.64+.24*sway)*FACE[slot])).add(0,-len*(.168+.019*(slot%3)),0);
  Vec3 c=hook.add(across.scale(.59*bow+(slot<2?.57:.13))).add(dorsal.scale(.38+SWELL[slot]*(.29*sway+.18*pull))).add(0,len*(.135+.021*(slot%4)),0);
  Vec3 curl=hook.add(dorsal.scale(slot<2?-.31:.34)).add(0,-.12,0);
  ArrayList<Joint> out=new ArrayList<>(n+1);
  for(int j=0;j<=n;j++){
   double u=j/(double)n*reach;Vec3 q;
   if(u<.87){
    double p0=u/.87,g=Math.pow(Math.sin(Math.PI*p0),1.46);
    q=bezier(lip,a,c,hook,p0).add(dorsal.scale(g*( SWELL[slot]*(.27*sway+.18*tail+.22*pull)+FACE[slot]*(.21+.34*p0))))
      .add(across.scale(g*SWING[slot]*(.68*tail+(slot<2?.48:.35)*snap))).add(up.scale(g*(.06*tail+.10*snap)));
    if(j!=0)q=underVault(q,lip,y,.18);
   }else q=bezier(hook,hook.lerp(curl,.60),curl,end,(u-.87)/.13);
   double r=(slot==0?.42:slot==1?.37:slot==2?.27:slot==3?.29:slot==4?.235:.246)*(1-.79*u);
   out.add(joint(q,r));}
  return List.copyOf(out);
 }
 static Vec3 wound(Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p){return asset(feet,yaw,p,.65f,-53.4f,3.52f);}
 static List<Joint> needle(SealSceneFrame f,double real,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p,int n,int y){
  double t=ExactR10.ref(real);double reach=me.copimine.cinematic.r9.R9PoseRig.needleReach(t);if(reach<=.001)return List.of();
  Vec3 lip=roof(f,6,y),w=wound(feet,yaw,p);var b=basis(feet,yaw,p);double d=me.copimine.cinematic.r9.R9PoseRig.needleDepth(t);
  double yPush=d*(.13+.04*Math.sin(t*.028));
  Vec3 end=w.add(b.back().scale(d)).add(b.up().scale(yPush));
  Vec3 a=lip.add(b.across().scale(1.34+.20*Math.sin(t*.037))).add(0,-2.16,0),c=end.add(b.back().scale(2.7)).add(b.up().scale(.10));
  ArrayList<Joint> out=new ArrayList<>(n+1);
  for(int j=0;j<=n;j++){double u=reach*j/(double)n;Vec3 q=bezier(lip,a,c,end,u);out.add(joint(q,.334*(1-.955*u)));}return List.copyOf(out);
 }
 static List<Joint> kagune(int slot,double t,Vec3 feet,float yaw,ChameleonGuardianGeometry.GuardianPose p,int n,int innerY){
  Vec3 a=root(slot,feet,yaw,p);Basis b=basis(feet,yaw,p);var out=new ArrayList<Joint>(n+1);
  for(int j=0;j<=n;j++){double u=j/(double)n;
   Vec3 q=underVault(b.apply(a,me.copimine.cinematic.r9.R9PoseRig.kagunePoint(slot,u,ExactR10.ref(t))),a,innerY,.58);
   double radius=(slot==1?.207:slot==2?.16:slot==3?.176:.192)*(.12+.88*Math.pow(1-u,.70))*(.65+.35*me.copimine.cinematic.r9.R9PoseRig.growth(slot,ExactR10.ref(t)));
   out.add(joint(q,radius));}
  return List.copyOf(out);
 }
 static List<Joint> strike(Strike s,SealSceneFrame f,double t,Vec c,int n,int innerY){
  double d=t-s.impact,g=ease(-63,-29,d)*(1-ease(13,44,d));if(g<=.001)return List.of();
  Vec r=v(roof(f,7,innerY));ArrayList<Joint> out=new ArrayList<>();
  for(int j=0;j<=n;j++){double u=g*j/(double)n;out.add(joint(mc(me.copimine.cinematic.r6.R6PoseRig.strikeRail(s,t,u,r,c)),(.92+.045*s.ordinal())*(1-.973*Math.pow(u,1.39))));}return List.copyOf(out);
 }
}
