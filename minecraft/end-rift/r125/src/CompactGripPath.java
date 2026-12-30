package me.copimine.client;
import java.util.*;import net.minecraft.world.phys.Vec3;import me.copimine.fabric.SealTentacleStrikePose.Joint;
/** Endpoints stay on the authored back socket and actual target; cubic follows the outward tangent of each authored limb first. */
final class CompactGripPath{
 static double ease(double u){u=Math.clamp(u,0.,1.);return u*u*(3-2*u);}
 static Vec3 p(Joint j){return new Vec3(j.x(),j.y(),j.z());}
 static List<Joint> reach(List<Joint> rest,int slot,Vec3 target,double lift,double tick,boolean held){return directed(rest,slot,target,lift,tick,held,-1,0,null,null,null);}
 static List<Joint> swing(List<Joint> rest,int slot,Vec3 target,double lift,double tick,boolean held,me.copimine.fabric.event.ArenaFrame.Grip grip,net.minecraft.world.entity.Entity victim,double age,me.copimine.fabric.event.ArenaFrame frame){
   if(frame.radius()!=41)return reach(rest,slot,target,lift,tick,held);
   return directed(rest,slot,target,lift,tick,held,grip.stage(),age,grip.anchor(),victim==null?null:victim.position(),victim==null?null:victim.getDeltaMovement());
 }
 /** Same authored socket and contact target; flex mid-body in the reserved, actually followed direction. */
 static List<Joint> directed(List<Joint> rest,int slot,Vec3 target,double lift,double tick,boolean held,int stage,double age,Vec3 anchor,Vec3 victimPos,Vec3 victimVelocity){if(rest.size()<3||lift<=0)return rest;Vec3 root=p(rest.getFirst()),tgt=target.subtract(root);double length=tgt.length();if(length<.1)return rest;
 Vec3 out=p(rest.get(2)).subtract(root).multiply(1,0,1).normalize();if(out.lengthSqr()<.1)return rest;
 double r=Math.min(length,18);double side=slot%2==0?-1:1;Vec3 fwd=new Vec3(out.z*side,0,-out.x*side).normalize();boolean high=slot<2;
 Vec3 a=root.add(out.scale(Math.min(5,r*.45))).add(0,high?2.45:.60,0).add(fwd.scale(high?.35:-.65));
 Vec3 b=root.add(tgt.scale(.61)).add(out.scale(Math.min(3.2,r*.24))).add(fwd.scale(high?1.5:-1.35)).add(0,high?Math.min(4.4,1+r*.22):Math.min(1.7,.45+r*.08),0);
 if(anchor!=null&&(held&&age>=22||stage==4)){
   Vec3 toward=anchor.subtract(root).multiply(1,0,1).normalize();if(victimPos!=null&&held){var delta=anchor.add(toward.scale(.85)).subtract(victimPos).multiply(1,0,1);if(delta.horizontalDistanceSqr()>.035)toward=delta.normalize();}
   if(stage==4&&victimVelocity!=null&&victimVelocity.horizontalDistanceSqr()>.025)toward=victimVelocity.multiply(1,0,1).normalize();
   if(toward.horizontalDistanceSqr()>.1){
     if(held){double w=age<31?ease((age-22)/9.):1-Math.pow(Math.clamp((age-31)/9.,0.,1.),2);b=b.add(toward.scale(-4.3*w)).add(0,2.0*w,0);}
     else if(stage==4){double w=ease(age/4.)*(1-ease((age-5)/10.));b=b.add(toward.scale(4.0*w)).add(0,1.15*w,0);}
   }
 }
 double k=Math.clamp(lift,0.,1.);k=k*k*(3-2*k);var outList=new ArrayList<Joint>();outList.add(rest.getFirst());
 for(int i=1;i<rest.size();i++){double t=(double)i/(rest.size()-1),u=1-t;Vec3 v=root.scale(u*u*u).add(a.scale(3*u*u*t)).add(b.scale(3*u*t*t)).add(target.scale(t*t*t));
 if(held&&t>.68){double ph=(t-.68)/.32;double envelope=Math.sin(Math.PI*ph);v=v.add(out.scale(.44*envelope*Math.cos(2*Math.PI*ph))).add(fwd.scale(.44*envelope*Math.sin(2*Math.PI*ph)));}
 var j=rest.get(i);v=p(j).lerp(v,k);outList.add(new Joint(v.x,v.y,v.z,j.radius()));}return outList;}
}
