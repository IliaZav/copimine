package me.copimine.cinematic.r6;

import java.util.Objects;

/**
 * Deterministic, fractional-tick blocking for the CopiMine Phase IV scene.
 * A caller must supply the authority's effective age. Never derive reveal, impact,
 * damage or contact with the floor from this presentation sampler.
 * Coordinates are blocks, y-up; positive local z is the artist's back.
 */
public final class R6PoseRig {
 private R6PoseRig(){}
 public static final int TICKS=840, DESCENT=660, FEET=790, RELEASE=840;
 public record Vec(double x,double y,double z){
  public Vec{if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z))throw new IllegalArgumentException("non-finite point");}
  public Vec add(Vec a){return new Vec(x+a.x,y+a.y,z+a.z);} public Vec sub(Vec a){return new Vec(x-a.x,y-a.y,z-a.z);}
  public Vec mul(double n){return new Vec(x*n,y*n,z*n);} public double dot(Vec a){return x*a.x+y*a.y+z*a.z;}
  public double len(){return Math.sqrt(dot(this));} public Vec cross(Vec b){return new Vec(y*b.z-z*b.y,z*b.x-x*b.z,x*b.y-y*b.x);} public Vec unit(){double d=len();return d<1e-10?new Vec(0,0,0):mul(1/d);} public Vec mix(Vec b,double p){return add(b.sub(this).mul(p));}
 }
 public record Stage(Vec start,Vec land,Vec center,double liftY,double ceilingY,double radius,double innerRoofY){
  public Stage(Vec start,Vec land,Vec center,double liftY,double ceilingY,double radius){this(start,land,center,liftY,ceilingY,radius,ceilingY);}
  public Stage{Objects.requireNonNull(start);Objects.requireNonNull(land);Objects.requireNonNull(center);
   if(!Double.isFinite(liftY)||!Double.isFinite(ceilingY)||!Double.isFinite(radius)||!Double.isFinite(innerRoofY)||innerRoofY<Math.max(start.y,land.y)+6||radius<4||ceilingY<Math.max(start.y,land.y)+3) throw new IllegalArgumentException("scene bounds");}
 }
 public record Shot(Vec eye,Vec look){}
 public enum Strike {
  ROOF(420,new Vec(0,1,0)), WALL(505,new Vec(1,0,0)), CORRIDOR(590,new Vec(-1,0,0));
  public final int impact; public final Vec normal;
  Strike(int i,Vec n){impact=i;normal=n;}
 }
 static double clamp(double t,double a,double b){return Math.max(a,Math.min(t,b));}
 public static double ease(double a,double b,double t){double p=clamp((t-a)/(b-a),0,1);return p*p*p*(10+p*(-15+6*p));}
 static double env(double a,double b,double c,double d,double t){return ease(a,b,t)*(1-ease(c,d,t));}
 static double tick(double t){if(!Double.isFinite(t))throw new IllegalArgumentException("scene age");return clamp(t,0,TICKS);}
 static double h(double lo,double hi,double a,double b,double da,double db,double x){double t=clamp((x-lo)/(hi-lo),0,1),v=t*t,w=v*t;return (2*w-3*v+1)*a+(w-2*v+t)*(hi-lo)*da+(-2*w+3*v)*b+(w-v)*(hi-lo)*db;}
 static Vec axis(Strike s){return s==Strike.ROOF?new Vec(1,0,0):new Vec(0,1,0);}
 /** The ACTUAL end effector shown by strikeRail, not a surrogate hit point. */
 public static Vec strikeTip(Strike s,double sceneAge,Vec center){
  double d=tick(sceneAge)-s.impact, z;
  if(d< -28)z=-11.2;else if(d< -8) z=h(-28,-8,-11.2,-6.1,0,.35,d);
  else if(d< -2) z=h(-8,-2,-6.1,-1.85,.35,1.05,d);else if(d< -1) z=h(-2,-1,-1.85,-.7,1.05,1.4,d);
  else if(d<=0) z=-.7+1.4*(d+1);
  else if(d<5)z=h(0,5,.7,3.8,1.4,0,d);else if(d<10)z=h(5,10,3.8,2.85,0,-.22,d);
  else if(d<35) z=h(10,35,2.85,-10.4,-.22,-.12,d);else z=-10.4-2.0*ease(35,51,d);
  double side=(1-ease(-32,-2,d))*(1.2+.65*Math.sin(.11*d+s.ordinal()))+2.3*ease(10,44,d);
  return center.add(s.normal.mul(z)).add(axis(s).mul(side));
 }
 public static Vec strikeRail(Strike s,double t,double u,Vec ceilingRoot,Vec targetCenter){
  u=clamp(u,0,1);Vec tip=strikeTip(s,t,targetCenter);
  double distance=tip.sub(ceilingRoot).len(), bend=Math.min(6,distance*.25);
  Vec a=ceilingRoot.add(new Vec(.7*bend,-1.35*bend,-.3*bend));Vec b=tip.sub(s.normal.mul(Math.max(2,bend))).add(axis(s).mul(.4*bend));
  return bez(ceilingRoot,a,b,tip,u);
 }
 public static Vec bez(Vec a,Vec b,Vec c,Vec d,double u){double v=1-u;return a.mul(v*v*v).add(b.mul(3*v*v*u)).add(c.mul(3*v*u*u)).add(d.mul(u*u*u));}
 /** Position is at the boss's feet. Geometry is bounded by the signed clip volume.
  * The gate freezes effective age BEFORE DESCENT: holding a later age here isn't an ACK. */
 public static Vec body(Stage s,double sceneAge){
  double t=tick(sceneAge),rise=ease(156,264,t),fall=ease(DESCENT,FEET,t),up=rise*(1-fall);
  Vec mid=s.start.mix(s.center,rise*.92), base=mid.mix(s.land,fall);
  double bottom=s.start.y+(s.land.y-s.start.y)*fall;
  double high=clamp(s.liftY,Math.max(s.start.y,s.land.y),Math.max(Math.max(s.start.y,s.land.y),Math.min(s.ceilingY,s.innerRoofY)-5.80));
  double swing=env(171,234,631,766,t), recoil=env(286,293,302,325,t);
  double x=base.x+swing*(.28*Math.sin((t-170)*.028)+.06*Math.sin((t-176)*.083))+.28*recoil;
  double z=base.z+swing*(.24*Math.sin((t-210)*.025+.4)-.10*Math.cos(t*.052))-.19*recoil;
  double y=bottom+(high-bottom)*up+swing*(.14*Math.sin(t*.042)+.05*Math.cos(t*.065))-.13*recoil;
  return new Vec(x,Math.max(bottom,y),z);
 }
 private static final int[] BIRTH={303,342,350,389};
 private static final double[] L={4.83,5.51,4.23,5.06}, CURL={.5,2.31,4.66,1.47}, SPREAD={.73,.91,1.02,.68}, DROP={.58,.44,-.13,-.25};
 public static int birth(int i){if(i<0||i>3)throw new IllegalArgumentException("back limb");return BIRTH[i];}
 public static double growth(int i,double sceneAge){double t=tick(sceneAge)-birth(i); return .16*ease(0,3.6,t)+.58*ease(2,13+i*1.1,t)+.26*ease(10,35+i,t);}
 /** Centerline of artist mesh. Width is not used to fake growing length; the tissue first coils
  * under the socket then opens from proximal to distal. The root stays exactly on the posed back. */
 public static Vec kagunePoint(int i,double u,double sceneAge,Vec socket,double yawDeg){
  double t=tick(sceneAge),g=growth(i,t);u=clamp(u,0,1);if(u==0||g==0)return socket;
  double s=(i%2==0?1:-1), k=t-birth(i), a=CURL[i], lag=(8+i)*u;
  double deploy=ease(1+lag,29+i+lag,k),osc=Math.sin((t-298)*.065+a-3.1*u);
  double idle=.21*osc+.09*Math.sin(t*.103+2*a-4*u),rebound=env(10+lag,19+lag,22+lag,43+lag,k);
  double ex=u*L[i]*g, xx=s*ex*(.18+u*SPREAD[i]*deploy+.115*Math.sin(5.05*u+a)*u*(1-deploy));
  double yy=ex*(.17+.47*Math.sin(3.13*u)*(1-.32*deploy)+DROP[i]*deploy*u+(.22*idle+.24*rebound)*u);
  double zz=ex*(.75-.28*u*deploy+.25*Math.sin(a+4*u)*u*(1-deploy)+(.38*idle-.34*rebound)*u*u);
  // Same transform as native torso/back, not camera/billboard-relative.
  double y=Math.toRadians(yawDeg);return socket.add(new Vec(xx*Math.cos(y)-zz*Math.sin(y),yy,xx*Math.sin(y)+zz*Math.cos(y)));
 }
 public static double width(int i,double u,double age){double g=growth(i,age);return (.17+.025*(i==1?1:0))*(.12+.88*Math.pow(1-clamp(u,0,1),.70))*(.65+.35*g);}
 /** Degrees per bone; secondaries intentionally lag/oppose the thorax rather than shivering in unison. */
 public static Vec localRotation(String bone,double age){
  double t=tick(age),hang=env(129,206,678,800,t),brace=env(124,147,153,176,t),hit=env(288,293,298,323,t);
  double conv=0; for(int i=0;i<4;i++){double d=t-birth(i);conv+=(i%2==0?1:-1)*env(-2,3,6,25,d);}
  double sh=env(299,314,382,409,t)*(.44*Math.sin(t*.38)+.24*Math.sin(t*.87+.3));double land=env(780,792,799,828,t),weight=env(787,809,824,840,t);
  double a=(bone.startsWith("right")?1:-1);
  return switch(bone){
   case "body" -> new Vec(-7*hang+8*brace-15*hit+4*conv+2*sh+10*land,4*Math.sin(t*.047)*hang+4.4*conv,3*hang+6*hit-5*conv);
   case "head" -> new Vec(8*hang-21*hit-12*conv+8*sh-6*land,5*Math.sin(t*.052-.4)*hang-6*conv,-4*hang+7*conv);
   case "right_hand","left_hand" -> new Vec(10*brace+(-19+2*a)*hang-13*hit-4*a*conv-6*land, a*(4*hang+3*conv), a*(9*brace+(22+2*a)*hang+5*hit+7*conv));
   case "right_hand_low","left_hand_low" -> new Vec(-16*hang+5*a*conv+3*Math.sin(t*.07-.8)*hang,0,a*(5*hang-4*conv+6*land));
   case "right_leg","left_leg" -> new Vec((a==1?13:5)*hang+3*a*conv-12*brace+15*land-4*weight,0,a*(4*hang-3*land));
   case "right_leg_low","left_leg_low" -> new Vec((a==1?-18:-10)*hang+3*a*conv-23*land+3*weight,0,2*a*hang);
   default -> new Vec(0,0,0);
  };
 }
 private static final double[] CAMT={0,65,136,235,291,357,413,480,573,633,716,789,840};
 // Distance, orbit angle relative to the spectator, height above the arena floor, vertical framing fraction.
 private static final double[][] CAM={{12,-.06,5.1,.69},{13,-.10,4.35,.76},{11.5,-.17,4.9,.76},{14.1,-.28,7.8,.83},{11.7,-.36,9.3,.92},{12.4,-.40,9.0,.90},{15.7,-.30,8.15,.88},{19,-.12,8.1,.85},{21.3,.06,8.8,.77},{23.1,.14,9.4,.74},{19.5,.20,7.8,.79},{15.8,.24,5.1,.62},{14.5,.26,4.8,.62}};
 private static double key(double t,int c){int i=0;while(i<CAMT.length-2&&t>CAMT[i+1])i++;
  double m0=slope(i,c),m1=slope(i+1,c);return h(CAMT[i],CAMT[i+1],CAM[i][c],CAM[i+1][c],m0,m1,t);}
 private static double slope(int i,int c){
  if(i==0||i==CAMT.length-1)return 0;double a=(CAM[i][c]-CAM[i-1][c])/(CAMT[i]-CAMT[i-1]),b=(CAM[i+1][c]-CAM[i][c])/(CAMT[i+1]-CAMT[i]);return a*b<=0?0:2*a*b/(a+b);}
 public static Shot camera(Stage s,double age,double sectorRadians){
  double t=tick(age);if(!Double.isFinite(sectorRadians))throw new IllegalArgumentException("camera sector");Vec b=body(s,t);
  double d=Math.min(s.radius*.68,key(t,0)),a=sectorRadians+key(t,1),lift=Math.max(0,b.y-s.land.y);
  Vec eye=new Vec(s.center.x+d*Math.cos(a),clamp(s.land.y+key(t,2),s.land.y+1.6,s.ceilingY-1.6),s.center.z+d*Math.sin(a));
  Vec look=new Vec(b.x,s.land.y+1.9+lift*key(t,3),b.z);
  return new Shot(eye,look);
 }
 /** A second subject is the actual signed cell, not a generic wide-shot offset.
  * Only reframe as much as required: slide backwards on the existing axis, rather
  * than swinging through the boss to a new side. If the eye would leave the
  * still-closed square, fit the pair broadside from its same nearer half. */
 public static Shot camera(Stage s,double age,double sector,Vec[] targets){
  Shot base=camera(s,age,sector);if(targets==null||targets.length!=3)return base;
  double t=tick(age);Vec head=body(s,t).add(new Vec(0,4.35,0));Vec eye=base.eye,look=base.look;
  for(Strike k:Strike.values()){
   Vec hit=targets[k.ordinal()];if(hit==null)continue;double g=env(k.impact-51,k.impact-4,k.impact+5,k.impact+43,t);if(g<=0)continue;
   Vec mid=head.mix(hit,.50),up=new Vec(0,1,0),dir=mid.sub(base.eye).unit(),side=dir.cross(up).unit(),vertical=side.cross(dir).unit();
   double extra=0;
   for(Vec o:new Vec[]{head,hit}){Vec q=o.sub(base.eye);double need=Math.max(2,Math.max(Math.abs(q.dot(side))/.66,Math.abs(q.dot(vertical))/.485));extra=Math.max(extra,need-q.dot(dir));}
   Vec candidate=base.eye.sub(dir.mul(extra+.38));double bound=s.radius*.481-.18;
   double dx=Math.abs(candidate.x-s.center.x),dz=Math.abs(candidate.z-s.center.z);
   double k2=Math.max(Math.max(dx-bound,dz-bound), Math.max(candidate.y-(s.innerRoofY-1.6),s.land.y+1.6-candidate.y));
   if(k2>0){Vec chord=hit.sub(head);Vec broad=new Vec(-chord.z,0,chord.x).unit();
    if(broad.dot(new Vec(Math.cos(sector),0,Math.sin(sector)))<0)broad=broad.mul(-1);
    double d=clamp(Math.max(Math.hypot(chord.x,chord.z)*.81,Math.abs(chord.y)*1.12)+1.2,9,bound);
    Vec rig=mid.add(broad.mul(d));rig=new Vec(clamp(rig.x,s.center.x-bound,s.center.x+bound),clamp(mid.y-8.3,s.land.y+2,s.innerRoofY-2.1),clamp(rig.z,s.center.z-bound,s.center.z+bound));
    candidate=candidate.mix(rig,ease(0,1.3,k2));
   }
   Vec v1=head.sub(candidate),v2=hit.sub(candidate);Vec aim=candidate.add(v1.unit().add(v2.unit()).unit().mul((v1.len()+v2.len())*.5));
   eye=eye.mix(candidate,g);look=look.mix(aim,g);
  }
  return new Shot(eye,look);
 }

}
