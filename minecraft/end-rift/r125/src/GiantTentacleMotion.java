package me.copimine.fabric;
import net.minecraft.world.phys.*;
/** User-approved V8 34.08-block heavy body; identical geometry on both peers. */
public final class GiantTentacleMotion{
 public static final int JOINTS=25, RELEASE=64, WARNING=24, DAMAGE_END=108, RETRACT=124, END=156;
 public static final double LINK=1.42,LENGTH=24*LINK,DT=1./120.;
 private static final Vec3 ORIGIN=Vec3.ZERO,ATTACK=new Vec3(1,0,0),SIDE=new Vec3(0,0,1);
 private static final int STEPS=360;
 private static final Vec3[][] FALL=bake();
 private GiantTentacleMotion(){}
 public static double smooth(double t){t=Math.clamp(t,0.,1.);return t*t*(3-2*t);}
 public static double radius(int j){double u=(double)j/(JOINTS-1);return .43+3.00*Math.pow(1-u,.82)+.30*Math.sin(Math.PI*u);}
 private static double invMass(int j){return j==0?0:1./Math.max(.16,radius(j)*radius(j));}
 static Vec3[] windup(double t){
  double rise=smooth((t-.56)/1.82),wind=smooth((t-2.38)/.70);Vec3[] pts=new Vec3[JOINTS];pts[0]=ORIGIN.add(0,-35*(1-rise),0);
  for(int j=1;j<JOINTS;j++){
   double u=(j-.5)/(JOINTS-1),above=smooth((pts[j-1].y+.45)/6.0);
   double pitch=(.16+.42*Math.sin(u*2.7+1.1*(1-rise))*(1-rise)-(.23+.44*Math.sin(u*Math.PI))*wind+.52*u*u)*above;
   double side=((1-rise)*.09*Math.sin(5.5*u+t*3)+.045*Math.sin(u*7.0+wind*2))*above;
   pts[j]=pts[j-1].add(ATTACK.scale(Math.sin(pitch)).add(0,Math.cos(pitch),0).add(SIDE.scale(side)).normalize().scale(LINK));
  }return pts;
 }
 static void constrain(Vec3[] c,int a,int b,double length,double strength){
   Vec3 diff=c[b].subtract(c[a]);double len=diff.length();if(len<1e-5)return;
   double wa=invMass(a),wb=invMass(b);Vec3 corr=diff.scale((len-length)*strength/len/(wa+wb));
   if(a!=0)c[a]=c[a].add(corr.scale(wa));c[b]=c[b].subtract(corr.scale(wb));
 }
 static Vec3[][] bake(){
  Vec3[][] out=new Vec3[STEPS+1][];Vec3[] c=windup(RELEASE*.05),prev=c.clone();
  for(int j=1;j<JOINTS;j++){double u=(double)j/(JOINTS-1);prev[j]=c[j].subtract(ATTACK.scale((35+40*u)*u).add(0,-4*u,0).scale(DT));}
  c[0]=prev[0]=ORIGIN;out[0]=c.clone();
  for(int step=0;step<STEPS;step++){
   for(int j=1;j<JOINTS;j++){Vec3 old=c[j],v=c[j].subtract(prev[j]).scale(step<120?.995:.984);c[j]=c[j].add(v).add(0,-53*DT*DT,0);prev[j]=old;}
   double elapsed=step*DT,soft=smooth((elapsed-.55)/.76),lock=smooth((elapsed-1.0)/.4),friction=.38+.61*smooth((elapsed-.9)/.48);
   for(int it=0;it<12;it++){
    c[0]=ORIGIN;
    for(int j=0;j<JOINTS-1;j++)constrain(c,j,j+1,LINK,1);
    for(int j=0;j<JOINTS-2;j++)constrain(c,j,j+2,LINK*1.985,.63-.29*soft+.14*lock);
    for(int j=0;j<JOINTS-3;j++)constrain(c,j,j+3,LINK*2.976,.43-.27*soft+.12*lock);
    for(int j=0;j<JOINTS-4;j++)constrain(c,j,j+4,LINK*3.94,.20-.16*soft+.10*lock);
    for(int j=JOINTS-2;j>=0;j--)constrain(c,j,j+1,LINK,1);
    for(int j=1;j<JOINTS;j++){double floor=radius(j)*.81;var p=c[j];if(p.y<floor){c[j]=new Vec3(p.x,floor,p.z);prev[j]=new Vec3(p.x*friction+prev[j].x*(1-friction),floor,p.z*friction+prev[j].z*(1-friction));}}
   }out[step+1]=c.clone();
  }return out;
 }
 public static Vec3[] local(double age){
    if(age<RELEASE)return windup(Math.max(0,age)*.05);
    double n=Math.clamp((age-RELEASE)*6.,0.,STEPS),sink=35*smooth((age-RETRACT)/31.);
    int i=(int)n;Vec3[] a=FALL[i],b=FALL[Math.min(STEPS,i+1)],out=new Vec3[JOINTS];
    for(int j=0;j<JOINTS;j++){double delay=10.0*(1.-j/(double)(JOINTS-1));double retract=smooth((age-RETRACT-delay)/(END-RETRACT-delay));out[j]=a[j].lerp(b[j],n-i).add(0,-35*retract,0);}
    return out;
 }
 public static Vec3[] sample(SealTentacleStrikeFrame f,double age){
    Vec3[] v=local(age);double co=Math.cos(f.yaw()),si=Math.sin(f.yaw());
    for(int i=0;i<v.length;i++){Vec3 q=v[i];v[i]=new Vec3(f.x()+q.x*co-q.z*si,f.y()+q.y,f.z()+q.x*si+q.z*co);}
    return v;
 }
 public static Vec3[] footprint(SealTentacleStrikeFrame f){return sample(f,RETRACT);}
 public static double width(int j){return radius(j)*.83;}
 /** Actual tapered swept body approximation. The outer visible artist hull is never wider than radius. */
 private static double axis(double q,double lo,double hi){return q<lo?lo-q:q>hi?q-hi:0;}
 static double d2(Vec3 q,AABB box,boolean flat){double x=axis(q.x,box.minX,box.maxX),z=axis(q.z,box.minZ,box.maxZ),y=flat?0:axis(q.y,box.minY,box.maxY);return x*x+y*y+z*z;}
 static double f(Vec3 a,Vec3 b,double w0,double w1,AABB box,boolean flat,double t){double w=w0+(w1-w0)*t;return d2(a.lerp(b,t),box,flat)-w*w;}
 public static boolean intersects(Vec3[] v,AABB box,boolean flat){
   for(int j=0;j+1<v.length;j++){
    Vec3 a=v[j],b=v[j+1];double w0=width(j),w1=width(j+1),pad=Math.max(w0,w1);
    if(Math.max(a.x,b.x)+pad<box.minX||Math.min(a.x,b.x)-pad>box.maxX||Math.max(a.z,b.z)+pad<box.minZ||Math.min(a.z,b.z)-pad>box.maxZ||(!flat&&(Math.max(a.y,b.y)+pad<box.minY||Math.min(a.y,b.y)-pad>box.maxY)))continue;
    double lo=0,hi=1;
    for(int k=0;k<14;k++){double x=(2*lo+hi)/3,y=(lo+2*hi)/3;if(f(a,b,w0,w1,box,flat,x)<f(a,b,w0,w1,box,flat,y))hi=y;else lo=x;}
    if(Math.min(Math.min(f(a,b,w0,w1,box,flat,0),f(a,b,w0,w1,box,flat,1)),f(a,b,w0,w1,box,flat,(lo+hi)*.5))<=0)return true;
   }return false;
 }
 public static boolean hit(SealTentacleStrikeFrame frame,double age,AABB box){
    if(age<RELEASE||age>DAMAGE_END||!intersects(footprint(frame),box,true))return false;
    for(double dt=-1.;dt<=.001;dt+=.25){Vec3[] v=sample(frame,Math.max(RELEASE,age+dt));for(int j=0;j+1<v.length;j++){double low=Math.min(v[j].y-frame.y()-width(j),v[j+1].y-frame.y()-width(j+1));if(low>.6)continue;Vec3 a=v[j],b=v[j+1];double lo=0,hi=1;for(int k=0;k<14;k++){double x=(2*lo+hi)/3,y=(lo+2*hi)/3;if(f(a,b,width(j),width(j+1),box,true,x)<f(a,b,width(j),width(j+1),box,true,y))hi=y;else lo=x;}if(Math.min(Math.min(f(a,b,width(j),width(j+1),box,true,0),f(a,b,width(j),width(j+1),box,true,1)),f(a,b,width(j),width(j+1),box,true,(lo+hi)*.5))<=0&&box.minY<=frame.y()+2.2)return true;}}
    return false;
 }
}

