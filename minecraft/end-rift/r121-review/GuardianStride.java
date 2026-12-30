package me.copimine.client;
import java.util.*;import net.minecraft.world.phys.Vec3;import me.copimine.fabric.RiftMobs;
import static me.copimine.client.ChameleonGuardianGeometry.*;
/** Client presentation only: lock support-foot world coordinates to the actual interpolated step distance. */
final class GuardianStride{
 static final Map<Integer,Track> tracks=new HashMap<>();static final Map<NativeRenderers.FormState,Frame> frames=new WeakHashMap<>();static final Map<NativeRenderers.FormState,Double> gaze=new WeakHashMap<>();static Object level;
 record Foot(Vec3 world,double lift){}
 record Frame(Foot left,Foot right,double blend,float scale,double yaw,Vec3 center,boolean leftSupport){}
 static class Track{
  Vec3 prev,dir,plant,swingStart,swing,base;boolean swingLanded;double age,travel,weight,rest,pitch,displayYaw=Double.NaN;boolean leftSupport=true,wasMoving;float scale=1;
  static Vec3 horizontal(Vec3 v){return new Vec3(v.x,0,v.z);} static Vec3 forward(double yaw){return new Vec3(-Math.sin(yaw),0,Math.cos(yaw));}
  static Vec3 right(double yaw){return new Vec3(Math.cos(yaw),0,Math.sin(yaw));}
  static Vec3 nominal(Vec3 c,double yaw,float scale,boolean left){return c.add(right(yaw).scale((left?1:-1)*3*scale/16.));}
  static double wrap(double v){return Math.IEEEremainder(v,Math.PI*2);}
  double renderYaw(Vec3 p,double tm,double actual,boolean walk,boolean enabled,float castAge){
   if(prev==null||!enabled||!Double.isFinite(displayYaw)||tm<age||tm-age>6||horizontal(p.subtract(prev)).length()>.95*scale*Math.max(1.,Math.min(3.,tm-age))){displayYaw=actual;return actual;}
   var delta=horizontal(p.subtract(prev));double dt=Math.max(.0,tm-age),d=delta.length(),target=actual;
   if(walk&&d>.0015){
    double heading=Math.atan2(-delta.x,delta.z);double dif=wrap(heading-actual);
    // A genuine retreat can remain facing the enemy. Avoid ninety-degree crab walking.
    if(Math.abs(dif)<Math.toRadians(145))target=heading;
   }
   if(!walk&&castAge>=2.){displayYaw=actual;return actual;}
   double max=Math.toRadians(walk?26:62)*dt;displayYaw+=Math.clamp(wrap(target-displayYaw),-max,max);
   return displayYaw;
  }
  void reset(Vec3 p,double tm,double yaw,float s){prev=p;age=tm;scale=s;travel=weight=0;rest=0;leftSupport=true;wasMoving=false;swingLanded=false;dir=forward(yaw);plant=nominal(p,yaw,s,true);swingStart=swing=nominal(p,yaw,s,false);}
  Frame advance(Vec3 p,double tm,double yaw,float s,boolean enabled){
   if(prev==null||!enabled||Math.abs(scale-s)>.06||tm-age>6||tm<age||horizontal(p.subtract(prev)).length()>.95*s*Math.max(1.,Math.min(3.,tm-age))||Math.abs(p.y-prev.y)>.8*s){reset(p,tm,yaw,s);return null;}
   double dt=Math.max(.0,tm-age);var delta=horizontal(p.subtract(prev));double d=delta.length();prev=p;age=tm;
   if(dt==0&&d<1.e-6&&weight==0)return null;
   double stride=.76*s;boolean moving=d>.0015;
   if(moving){var heading=delta.scale(1.0/d);if(!wasMoving||dir.dot(heading)<.25){dir=heading;travel=0;swingLanded=false;plant=nominal(p,yaw,s,leftSupport).add(dir.scale(stride*.22));swingStart=swing=nominal(p,yaw,s,!leftSupport).subtract(dir.scale(stride*.28));}else dir=dir.lerp(heading,Math.min(1.,.32+.25*d/stride)).normalize();
    wasMoving=true;rest=0;weight=Math.min(1.,weight+dt*.32);travel+=d;
    if(travel>=stride){double excess=travel-stride;var boundary=p.subtract(dir.scale(excess));if(!swingLanded)swing=nominal(boundary,yaw,s,!leftSupport).add(dir.scale(stride*.46));swingStart=plant;plant=swing;leftSupport=!leftSupport;travel=excess;swingLanded=false;}
    double u=Math.clamp(travel/stride,0.,1.);double step=Math.clamp((u-.12)/.76,0.,1.);double e=step*step*(3-2*step);
    Vec3 goal=nominal(p,yaw,s,!leftSupport).add(dir.scale((1.46-u)*stride));
    if(!swingLanded){swing=swingStart.lerp(goal,e);if(step>=1.)swingLanded=true;}
   }else if(dt>0){rest+=dt;if(rest>2.0){weight=Math.max(0,weight-dt*.24);wasMoving=weight>0;}}
   if(weight<=.001)return null;double u=Math.clamp(travel/stride,0.,1.);double step=Math.clamp((u-.12)/.76,0.,1.);double lift=.115*s*Math.pow(Math.sin(Math.PI*step),1.4);
   Foot fixed=new Foot(new Vec3(plant.x,p.y,plant.z),0),stepping=new Foot(new Vec3(swing.x,p.y,swing.z),lift);
   return new Frame(leftSupport?fixed:stepping,leftSupport?stepping:fixed,weight,s,yaw,p,leftSupport);
  }
 }
 static void sample(RiftMobs.Guardian g,NativeRenderers.FormState s,float partial){
  if(level!=g.level()){tracks.clear();frames.clear();gaze.clear();level=g.level();}
  if(tracks.size()>64)tracks.clear();
  boolean enabled=g.role()==8&&s.victory==null&&s.lastSeal==null&&s.cast!=16&&(g.onGround()||Math.abs(g.getDeltaMovement().y)<.08)&&!g.isPassenger();
  var tr=tracks.computeIfAbsent(g.getId(),k->new Track());var pos=new Vec3(s.x,s.y,s.z);boolean walk=s.cast==0||s.castAge>=s.duration;
  double actual=Math.toRadians(s.bodyRot),visual=tr.renderYaw(pos,s.ageInTicks,actual,walk,enabled,s.castAge);
  var f=tr.advance(pos,s.ageInTicks,visual,s.phase==3?Math.max(.4f,s.scale):1f,enabled);
  if(enabled){s.bodyRot=(float)Math.toDegrees(visual);}
  if(f==null||!walk&&tr.rest>.6){frames.remove(s);gaze.remove(s);return;}frames.put(s,f);gaze.put(s,walk?Math.clamp(Math.toDegrees(Track.wrap(actual-visual)),-62.,62.):0.0);s.walkAnimationSpeed=Math.max(s.walkAnimationSpeed,(float)(f.blend()*.36));
 }
 static Vec3 local(Frame f,Foot ft){Vec3 d=ft.world.subtract(f.center);double c=Math.cos(f.yaw),v=Math.sin(f.yaw);return new Vec3((c*d.x+v*d.z)*16/f.scale,-16*(ft.lift/f.scale-.0182938),(v*d.x-c*d.z)*16/f.scale);}
 static Vec3 foot(ChameleonGuardianGeometry geo,GuardianPose p,boolean left){var v=geo.sealAttachment(p,left?"left_leg_low":"right_leg_low",left?3f:-3f,0f,0f);return new Vec3(v.x(),v.y(),v.z());}
 static Vec3 attachment(ChameleonGuardianGeometry geo,GuardianPose p,String bone,float x,float y,float z){var v=geo.sealAttachment(p,bone,x,y,z);return new Vec3(v.x(),v.y(),v.z());}
 static Vec3 hip(ChameleonGuardianGeometry geo,GuardianPose p,boolean left,boolean body){return attachment(geo,p,body?"body":left?"left_leg":"right_leg",left?3f:-3f,-36f,.75f);}
 static BoneDelta shift(BoneDelta d,double x,double y,double z){var t=d.translation();return new BoneDelta(new Point((float)(t.x()+x),(float)(t.y()+y),(float)(t.z()+z)),d.rotation(),d.scale());}
 static double[] solve(double[][] j,double[] error){int m=error.length,n=j[0].length;double[][] a=new double[n][n+1];for(int c=0;c<n;c++){for(int k=0;k<n;k++){for(int r=0;r<m;r++)a[c][k]+=j[r][c]*j[r][k];if(c==k)a[c][k]+=.002;}for(int r=0;r<m;r++)a[c][n]+=j[r][c]*error[r];}
  for(int i=0;i<n;i++){int p=i;for(int k=i+1;k<n;k++)if(Math.abs(a[k][i])>Math.abs(a[p][i]))p=k;double[] row=a[i];a[i]=a[p];a[p]=row;if(Math.abs(a[i][i])<1.e-9)return new double[n];double d=a[i][i];for(int k=i;k<=n;k++)a[i][k]/=d;for(int r=0;r<n;r++)if(r!=i){d=a[r][i];for(int k=i;k<=n;k++)a[r][k]-=d*a[i][k];}}
  double[] out=new double[n];for(int i=0;i<n;i++)out[i]=a[i][n];return out;
 }
 /** Two true edges of the original 2x2 sole. Flat ground means both differences are zero. */
 static double[] solePlane(ChameleonGuardianGeometry geo,GuardianPose p,boolean left){
  String key=left?"left_leg_low":"right_leg_low";float x=left?3f:-3f;var side=attachment(geo,p,key,x+1,0,0).subtract(attachment(geo,p,key,x-1,0,0));var depth=attachment(geo,p,key,x,0,1).subtract(attachment(geo,p,key,x,0,-1));return new double[]{side.y,depth.y};
 }
 static double signedKnee(ChameleonGuardianGeometry geo,GuardianPose p,boolean left){
  var h=hip(geo,p,left,true);var sole=foot(geo,p,left);
  var k=attachment(geo,p,left?"left_leg_low":"right_leg_low",left?3f:-3f,-23.5f,1.75f);
  double t=Math.clamp((k.y-h.y)/Math.max(.001,sole.y-h.y),0.,1.);return k.z-h.lerp(sole,t).z;
 }
 static double[] evaluate(ChameleonGuardianGeometry geo,HashMap<String,BoneDelta> map,String key,BoneDelta d,BoneDelta lower,Vec3 socket,boolean left,double[] a){
  var r=d.rotation();var lr=lower.rotation();var ls=lower.scale();
  var root=new BoneDelta(d.translation(),new Point((float)(r.x()+a[0]),r.y(),(float)(r.z()+a[1])),d.scale());
  map.put(key,root);map.put(key+"_low",new BoneDelta(lower.translation(),new Point((float)(lr.x()+a[2]),lr.y(),(float)(lr.z()+a[3])),new Point(ls.x(),(float)(ls.y()+a[4]*.01),ls.z())));
  Vec3 h=hip(geo,GuardianPose.of(map),left,false),offset=socket.subtract(h);
  map.put(key,shift(root,-offset.x,-offset.y,offset.z));
  var solved=GuardianPose.of(map);Vec3 foot=foot(geo,solved,left);var plane=solePlane(geo,solved,left);return new double[]{foot.x,foot.y,foot.z,plane[0]*6.,plane[1]*6.,Math.max(0.,signedKnee(geo,solved,left)+.18)*7.};
 }
 static double loss(double[] x,double[] y){double v=0;for(int i=0;i<x.length;i++){double d=x[i]-y[i];v+=d*d;}return v;}
 static GuardianPose leg(GuardianPose p,Frame f,boolean left){
  var geo=ChameleonGuardianGeometry.load();String key=left?"left_leg":"right_leg";var d=p.deltaFor(key);var low=p.deltaFor(key+"_low");var original=foot(geo,p,left);
  Foot foot=left?f.left:f.right;var target=original.lerp(local(f,foot),f.blend);
  Vec3 socket=hip(geo,p,left,false).lerp(hip(geo,p,left,true),f.blend);
  var map=new HashMap<String,BoneDelta>(p.deltas());double[] a={0,0,(left==f.leftSupport?-.7*(low.rotation().x()+7.5):2.0)*f.blend,0,0};
  var plane=solePlane(geo,p,left);
  // Keep the entire original sole parallel to the floor through support/double-support;
  // allow only a little authored pitch during a lifted step.
  double lifted=Math.clamp(foot.lift()/(.115*f.scale),0,1),tilt=(1-f.blend)+f.blend*.23*lifted;
  // A real knee may flex forwards, never beyond its straight bind direction.
  // When the supporting foot is behind the pelvis, permit a small natural toe-off
  // instead of demanding a mathematically flat shin with a backwards knee.
  double behind=Math.max(0.,target.z-socket.z),toe=lifted<.001?Math.clamp((behind-2.0)/8.0,0.,1.):0.;
  double pitch=Math.toRadians(12.)*toe*f.blend;double supportPlane=-2.*Math.sin(pitch);
  double[] goal={target.x,target.y-Math.abs(supportPlane)*.5,target.z,plane[0]*6.*tilt,(plane[1]*tilt+supportPlane)*6.,0};
  // Start close to the physical configuration: the short upper thigh aims at the
  // requested horizontal position and the long lower leg counter-rotates to level its sole.
  double dx=target.x-socket.x,dz=target.z-socket.z;
  double px=Math.toDegrees(Math.asin(Math.clamp(dz/13.,-.72,.72)))+7.5,rz=Math.toDegrees(Math.asin(Math.clamp(dx/13.,-.72,.72)));
  double[] seed={Math.clamp(px,-41,41)-d.rotation().x(),Math.clamp(rz,-26,26)-d.rotation().z(),Math.clamp(-(px-7.5+15),-15,45)-low.rotation().x(),Math.clamp(-rz,-13,13)-low.rotation().z(),0};
  var best=fit(geo,map,key,d,low,socket,left,goal,seed);
  if(best[5]>.07){var alt=fit(geo,map,key,d,low,socket,left,goal,a);if(alt[5]<best[5])best=alt;}
  evaluate(geo,map,key,d,low,socket,left,best);return GuardianPose.of(map);
 }
 static double[] fit(ChameleonGuardianGeometry geo,HashMap<String,BoneDelta> map,String key,BoneDelta d,BoneDelta low,Vec3 socket,boolean left,double[] goal,double[] initial){
  double[] a=initial.clone();a[0]=Math.clamp(a[0],-43-d.rotation().x(),43-d.rotation().x());a[1]=Math.clamp(a[1],-29-d.rotation().z(),29-d.rotation().z());a[2]=Math.clamp(a[2],-15-low.rotation().x(),46-low.rotation().x());a[3]=Math.clamp(a[3],-15-low.rotation().z(),15-low.rotation().z());double[] best=a.clone();double bestCost=Double.POSITIVE_INFINITY;
  for(int i=0;i<10;i++){
   double[] now=evaluate(geo,map,key,d,low,socket,left,a);double cost=loss(now,goal);
   if(cost<bestCost){bestCost=cost;best=a.clone();}if(cost<.0025)break;
   double[][] jac=new double[6][5];double[] err=new double[6];for(int m=0;m<6;m++)err[m]=goal[m]-now[m];
   for(int k=0;k<5;k++){a[k]+=1.;var v=evaluate(geo,map,key,d,low,socket,left,a);a[k]-=1.;for(int m=0;m<6;m++)jac[m][k]=v[m]-now[m];}
   var move=solve(jac,err);
   a[0]=Math.clamp(a[0]+Math.clamp(move[0],-14,14),-43-d.rotation().x(),43-d.rotation().x());
   a[1]=Math.clamp(a[1]+Math.clamp(move[1],-12,12),-29-d.rotation().z(),29-d.rotation().z());
   a[2]=Math.clamp(a[2]+Math.clamp(move[2],-15,15),-15-low.rotation().x(),46-low.rotation().x());
   a[3]=Math.clamp(a[3]+Math.clamp(move[3],-14,14),-15-low.rotation().z(),15-low.rotation().z());
   // Small temporary shin extension/contraction (up to 4%); keep original mesh and hip/knee anchor.
   a[4]=Math.clamp(a[4]+Math.clamp(move[4],-2,2),-4,4);
  }
  var finalCost=loss(evaluate(geo,map,key,d,low,socket,left,a),goal);if(finalCost<bestCost){bestCost=finalCost;best=a;}
  var answer=Arrays.copyOf(best,6);answer[5]=bestCost;return answer;
 }
 static GuardianPose applyPose(Frame f,GuardianPose p){return applyPose(f,p,true,0);}
 static GuardianPose applyPose(Frame f,GuardianPose p,boolean walk,double headYaw){if(f==null||f.blend()<.001)return p;
  var map=new HashMap<String,BoneDelta>(p.deltas());
  if(walk){var body=p.deltaFor("body");var r=body.rotation();float w=(float)f.blend;
   map.put("body",new BoneDelta(body.translation(),new Point(r.x()*(1-.82f*w)+2f*.82f*w,r.y(),r.z()*(1-.65f*w)),body.scale()));
   var h=p.deltaFor("head");var hr=h.rotation();map.put("head",new BoneDelta(h.translation(),new Point(hr.x(),(float)(hr.y()+headYaw*w),hr.z()),h.scale()));
   p=PhaseOneMotion.anchor(p,map);map=new HashMap<>(p.deltas());
  }
  if(walk){
   var geo=ChameleonGuardianGeometry.load();Vec3 h=hip(geo,p,true,true).add(hip(geo,p,false,true)).scale(.5);
   // The old hunched clip shifted the pelvis six pixels ahead of the actual entity root.
   // Return the upright pelvis over the feet; shift upper bones together so all sockets stay joined.
   double settle=-2.7*f.blend,tx=h.x*f.blend,tz=(.75-h.z)*f.blend;
   for(String key:new String[]{"body","head","left_hand","right_hand"})map.put(key,shift(p.deltaFor(key),tx,settle,tz));
  }
  var base=GuardianPose.of(map);return leg(leg(base,f,true),f,false);
 }
 static GuardianPose apply(NativeRenderers.FormState s,GuardianPose pose){return applyPose(frames.get(s),pose,s.cast==0||s.castAge>=s.duration,gaze.getOrDefault(s,0.0));}
}
