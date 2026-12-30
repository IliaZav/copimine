package me.copimine.client;
import java.util.*;
import me.copimine.fabric.*;import me.copimine.fabric.finalrift.GuardPose;
import net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer;import net.minecraft.world.phys.Vec3;
import static me.copimine.client.ChameleonGuardianGeometry.*;
/** Same consumption transform in entity render, feeding rig and frame exporter: fragments remain textured and travel to the tip that takes them. */
final class Devour {
 static final int COMPLETE=178;
 static final double[] TIMES={27,48,72,93,119,145};
 static final Point Z=new Point(0,0,0),O=new Point(1,1,1);
 static double e(double a,double b,double t){return SealSceneTimeline.ease((t-a)/(b-a));}
 static double bump(double t,double c,double w){double x=(t-c)/w;return Math.exp(-x*x);}
 static int course(String b){if(b.contains("right_hand"))return 0;if(b.contains("left_hand"))return 1;if(b.equals("group5")||b.equals("group")||b.equals("group3")||b.contains("right_leg"))return 2;if(b.startsWith("group")||b.contains("left_leg"))return 3;if(b.equals("head"))return 5;return 4;}
 static int slot(int k){return new int[]{0,1,2,3,1,0}[k];}
 static double age(SealVictoryRenderer.Body b){return -b.mantle()-1;}
 static SealVictoryRenderer.Body body(SealVictoryFrame f,double t,double floor){double lift=e(31,83,t)*(1-e(144,178,t)),struggle=lift*(1-e(119,165,t)),fold=e(116,166,t),jerk=0,twist=0;
 for(int k=0;k<TIMES.length;k++){double hit=bump(t,TIMES[k]+2.5,3.8)-.25*bump(t,TIMES[k]+11,7);jerk+=hit;twist+=(k%2==0?1:-1)*hit;}
 var pose=GuardianMotion.sealLayer((float)(t*.72),1,(float)(.65*jerk),.42f);var m=new HashMap<>(pose.deltas());double right=e(14,22,t)*(1-e(56,83,t)),left=e(34,42,t)*(1-e(64,96,t));
 add(m,"body",9*jerk+13*fold,-11*twist-9*fold,-8*twist);add(m,"head",-29*jerk+13*fold,-12*twist+4*Math.sin(.28*t)*struggle,-7*twist);
 add(m,"right_hand",-26*right+13*jerk,6*right,43*right-7*twist);add(m,"left_hand",-19*left+16*jerk,-8*left,-45*left-5*twist);
 add(m,"right_hand_low",-16*right,2*right,0);add(m,"left_hand_low",-18*left,-3*left,0);
 add(m,"right_leg",-13*lift+7*struggle*Math.sin(.24*t),0,11*lift);add(m,"left_leg",18*lift-8*struggle*Math.sin(.21*t),0,-4*lift);
 Vec3 forward=SealVictoryTimeline.forward(f);Vec3 side=new Vec3(forward.z,0,-forward.x);Vec3 base=SealVictoryTimeline.feet(f);Vec3 feet=base.add(0,1.9*lift+.23*jerk+.18*struggle*Math.sin(.18*t),0).add(side.scale(.43*twist)).add(forward.scale(-.7*lift+.32*jerk));
 float yaw=(float)(f.yaw()-14*lift+9*twist+3*struggle*Math.sin(.17*t));return new SealVictoryRenderer.Body(feet,yaw,(float)(-3*lift+8*jerk+7*fold),GuardianPose.of(m),-1-t);}
 static void add(Map<String,BoneDelta> map,String name,double x,double y,double z){var a=map.get(name);Point r=a==null?Z:a.rotation();map.put(name,new BoneDelta(a==null?Z:a.translation(),new Point((float)(r.x()+x),(float)(r.y()+y),(float)(r.z()+z)),a==null?O:a.scale()));}
 static Vec3 world(SealVictoryRenderer.Body b,Vec3 v){var w=GuardPose.scaled(b.feet(),SealSceneGripRenderer.toWorld(b.feet(),b.yaw(),new Vertex((float)v.x,(float)v.y,(float)v.z,0,0)),GuardPose.MASS);Vec3 up=w.subtract(b.feet()),axis=new Vec3(Math.cos(Math.toRadians(b.yaw())),0,Math.sin(Math.toRadians(b.yaw())));double a=Math.toRadians(-b.pitch());return b.feet().add(up.scale(Math.cos(a))).add(axis.cross(up).scale(Math.sin(a))).add(axis.scale(axis.dot(up)*(1-Math.cos(a))));}
 static Vec3 pos(Vertex v){return new Vec3(v.x(),v.y(),v.z());}
 static final class Sample{
  final List<Face> faces;final Vec3[] target=new Vec3[6];final Vec3 core;final Map<String,Vec3> cubes=new HashMap<>();final double t;
  Sample(GuardianPose p,int tier,double time){faces=ChameleonGuardianGeometry.load().faces(p,tier);t=time;Map<String,Integer> counts=new HashMap<>();int[] count=new int[6];Arrays.fill(target,Vec3.ZERO);for(var a:faces){int k=course(a.boneName());for(var v:a.vertices()){target[k]=target[k].add(pos(v));count[k]++;}String key=a.boneName()+":"+a.cubeIndex();Vec3 c=Vec3.ZERO;for(var v:a.vertices())c=c.add(pos(v));cubes.merge(key,c.scale(1.0/a.vertices().size()),Vec3::add);counts.merge(key,1,Integer::sum);}cubes.replaceAll((k,v)->v.scale(1./counts.get(k)));for(int i=0;i<6;i++)target[i]=target[i].scale(1./Math.max(1,count[i]));core=target[4];}
  Vec3 feed(int k,double u){
   double side=slot(k)%2==0?-1:1;
   double arc=Math.sin(Math.PI*u);
   return target[k].lerp(core,u).add(side*(11+2*(k%3))*arc,-5*arc,-9*arc);
  }
  double advance(Face f){int k=course(f.boneName());return e(7,29,t-TIMES[k]-(f.cubeIndex()%4)*.60);}
  // Detached pieces keep their original UVs and cross-section until they actually enter the receiving fold.
  // Terrain, entity health and hitboxes are never modified by skinning.
  double swallow(Face f){return advance(f)>=.997?1:0;}
  Vec3 vertex(Face f,Vertex v){double u=advance(f);if(u<=0)return pos(v);int k=course(f.boneName());Vec3 q=cubes.get(f.boneName()+":"+f.cubeIndex());double sg=slot(k)%2==0?-1:1;
    Vec3 center=feed(k,u).add(q.subtract(target[k]).scale(1-e(.26,.97,u)));
    Vec3 d=pos(v).subtract(q);double a=sg*u*.95,c=Math.cos(a),s=Math.sin(a);
    // Physical compression only inside the maw, not a dissolve of the standing Guardian.
    double shut=1-.90*e(.68,.995,u);return center.add((d.x*c-d.y*s)*shut,(d.x*s+d.y*c)*shut,d.z*(1-.56*e(.74,.99,u)));}
 }
 static CustomGeometryRenderer select(CustomGeometryRenderer original,GuardianPose p,int tier,int overlay,int light,SealVictoryRenderer.Body b){if(b==null)return original;double t=age(b);if(t<TIMES[0]+1)return original;Sample s=new Sample(p,tier,t);return (matrix,vc)->{for(var f:s.faces){if(s.swallow(f)>=.999)continue;var n=f.normal();for(var v:f.vertices()){Vec3 w=s.vertex(f,v);vc.addVertex(matrix,(float)(w.x/16),(float)(w.y/16)+EndRiftBossWorldScalePolicy.modelOriginCorrectionY(),(float)(w.z/16)).setColor(-1).setUv(v.u()/128,v.v()/128).setOverlay(overlay).setLight(light).setNormal(matrix,n.x(),n.y(),n.z());}}};}
}