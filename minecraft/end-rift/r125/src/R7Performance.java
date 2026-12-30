package me.copimine.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import me.copimine.cinematic.r7.R7PoseRig;
import net.minecraft.world.phys.Vec3;
import static me.copimine.cinematic.r6.R6PoseRig.ease;

/** Performance offsets on the original polygons. No new texture mask, disconnected prop or hitbox. */
final class R7Performance {
 private R7Performance(){}
 static final Vec3 JAW_HINGE=new Vec3(0,-62.12,3.54);
 static final Map<Integer,List<Byte>> MODES=new HashMap<>();
 static record Axes(Vec3 origin,Vec3 x,Vec3 y,Vec3 z){
  Vec3 local(Vec3 w){Vec3 d=w.subtract(origin);return new Vec3(d.dot(x),d.dot(y),d.dot(z));}
  Vec3 world(Vec3 l){return origin.add(x.scale(l.x)).add(y.scale(l.y)).add(z.scale(l.z));}
 }
 record Edit(double jaw,double hips,Axes head,Axes body,Axes left,Axes right){}
 static double jaw(double t){return Math.max(me.copimine.cinematic.r10.R10PoseRig.pose(me.copimine.cinematic.r10.R10PoseRig.DIRECTED,t).jaw(),me.copimine.cinematic.r9.R9PoseRig.jaw(ExactR10.ref(t)));}
 static double hips(double t){return me.copimine.cinematic.r9.R9PoseRig.hips(ExactR10.ref(t));}
 static Vec3 vector(ChameleonGuardianGeometry.Vertex p){return new Vec3(p.x(),p.y(),p.z());}
 static Axes axes(ChameleonGuardianGeometry a,ChameleonGuardianGeometry.GuardianPose p,String b){
  Vec3 z=vector(a.sealAttachment(p,b,0,0,0));
  return new Axes(z,vector(a.sealAttachment(p,b,1,0,0)).subtract(z).normalize(),
    vector(a.sealAttachment(p,b,0,1,0)).subtract(z).normalize(),vector(a.sealAttachment(p,b,0,0,1)).subtract(z).normalize());
 }
 static Edit poses(ChameleonGuardianGeometry g,ChameleonGuardianGeometry.GuardianPose p,double t){double j=jaw(t),h=hips(t);
  return new Edit(Math.toRadians(j),h,j>0?axes(g,p,"head"):null,h>0?axes(g,p,"body"):null,
   h>0?axes(g,p,"group6"):null,h>0?axes(g,p,"group5"):null);
 }
 static byte mode(String bone,int cube){
  // Head cube 0 is the existing lower slab; the tip teeth attached to it move too.
  if(bone.equals("head")&&(cube==0||cube==1||cube==4||cube==5||cube==6||cube==7||cube==8||cube==9||cube==12))return 1;
  if(cube>=1&&cube<=3){if(bone.equals("group6"))return 2;if(bone.equals("group5"))return 3;}
  return 0;
 }
 static Vec3 edit(Edit e,byte mode,Vec3 v){
  if(mode==1&&e.jaw>1e-8){
   Vec3 local=e.head.local(v),d=local.subtract(JAW_HINGE);double moving=1-ease(2.64,4.23,local.z);
   if(moving<=.00001)return v; // The rear plate remains on the original actual skull.
   double a=e.jaw*moving,c=Math.cos(a),s=Math.sin(a);
   return e.head.world(new Vec3(d.x,d.y*c-d.z*s,d.y*s+d.z*c).add(JAW_HINGE));
  }
  if(mode>=2&&e.hips>1e-8){
   Axes hinge=mode==2?e.left:e.right;
   Vec3 local=hinge.local(v);double n=e.hips*ease(27.5,35.9,-local.y);
   if(n<.000001)return v;
   // Import only the top rim of the original thigh into the real closed torso/skirt block.
   // Source order: visual Y is negative. Proximal stem sits 1.94 px inside the waist
   // even at the recoil. UV is original; distal thigh/knee vertices never move.
   Vec3 anchor=e.body.world(new Vec3(local.x*.94,Math.max(-39.52,local.y-1.94),Math.clamp(local.z,-1.34,2.77)));
   return v.lerp(anchor,n);
  }
  return v;
 }
 static Vec3 adjusted(ChameleonGuardianGeometry g,ChameleonGuardianGeometry.GuardianPose p,double t,ChameleonGuardianGeometry.Face face,ChameleonGuardianGeometry.Vertex v){
  return edit(poses(g,p,t),mode(face.boneName(),face.cubeIndex()),vector(v));
 }
 static void emit(ChameleonGuardianGeometry g,ChameleonGuardianGeometry.GuardianPose p,int tier,double t,ChameleonGuardianGeometry.VertexStream out){
  Edit e=poses(g,p,t);if(e.jaw<=1e-8&&e.hips<=1e-8){g.faces(p,tier,out);return;}
  List<Byte> modes=MODES.computeIfAbsent(tier,q->g.faces(ChameleonGuardianGeometry.GuardianPose.identity(),q).stream()
   .map(f->mode(f.boneName(),f.cubeIndex())).toList());
  var verts=new Vec3[4];float[] us=new float[4],vs=new float[4];int[] at={0};
  g.faces(p,tier,(x,y,z,u,v,nx,ny,nz)->{
   int i=at[0]++,q=i&3;
   byte role=modes.get(i/4);
   if(role==0||role==1&&e.jaw<=1e-8||role>1&&e.hips<=1e-8){out.vertex(x,y,z,u,v,nx,ny,nz);return;}
   verts[q]=edit(e,role,new Vec3(x,y,z));us[q]=u;vs[q]=v;
   if(q!=3)return;
   Vec3 nativeNorm=new Vec3(nx,ny,nz);
   Vec3 n=verts[1].subtract(verts[0]).cross(verts[2].subtract(verts[0])).normalize();
   if(n.lengthSqr()<.8)n=nativeNorm;else if(n.dot(nativeNorm)<0)n=n.reverse();
   for(int a=0;a<4;a++){var c=verts[a];out.vertex((float)c.x,(float)c.y,(float)c.z,us[a],vs[a],(float)n.x,(float)n.y,(float)n.z);}
  });
  if(at[0]!=4*modes.size())throw new IllegalStateException("R1 art stream count changed");
 }
}
